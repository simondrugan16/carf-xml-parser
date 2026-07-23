package parsing

import cats.data.ValidatedNec
import cats.syntax.all._
import models._
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

import java.time.{Instant, LocalDate, LocalDateTime, OffsetDateTime, ZoneOffset}
import java.time.format.DateTimeParseException
import scala.util.Try

/**
 * SAX handler for CARF (Crypto-Asset Reporting Framework) XML.
 *
 * Why a path stack? Several element names (`Name`, `DocRefId`,
 * `NumberofTransactions`, `DocTypeIndic`, ...) appear in more than
 * one place in the CARF schema and mean different things depending
 * on where they occur. Instead of a flurry of boolean flags we keep
 * a stack of ancestor element names and check the current path when
 * we care about disambiguation.
 *
 * What we capture as we stream, per body:
 *   - RCASP name (from Individual first+last name, or Entity name)
 *   - RCASP DocRefId
 *   - number of CryptoUsers in the body
 *   - running sum of NumberofTransactions across all users
 *
 * And file-wide, for `FileClassification`:
 *   - whether any DocTypeIndic anywhere is one of the OECD10–13
 *     test-data values
 *   - whether any RCASP has an `<OtherNexus>` element
 *   - whether any `<CryptoUsers>` block exists
 *   - the list of RCASP.DocSpec.DocTypeIndic values (one per body)
 *   - the list of CryptoUsers.DocSpec.DocTypeIndic values (used to
 *     compute the two `allCryptoUsersAre…` flags)
 *
 * All accumulators are private `var`s scoped to this handler
 * instance, mutated only from SAX callbacks (single-threaded per
 * parse). The handler exposes an immutable `ValidatedNec` through
 * [[buildResult]], so nothing outside the handler sees mutation.
 *
 * Memory stays flat regardless of file size — the important property
 * when a single message can be up to 250 MB. The
 * `cryptoUserDocTypeIndics` buffer grows with the number of users,
 * but its contents are transient (discarded after `buildResult`).
 *
 * Namespace note: we match on `localName` only. Local names are
 * unique enough across the CARF namespaces we care about, so the
 * `uri` argument is ignored. Namespace-aware SAX is still on so
 * prefixes in the input are correctly resolved.
 */
final class CarfMessageHandler extends DefaultHandler {

  private val text = new StringBuilder

  /** Stack of ancestor local names — head is the deepest currently-open element. */
  private var path: List[String] = Nil

  // MessageSpec accumulators
  private var sendingEntityIN: Option[String] = None
  private var transmittingCountry             = ""
  private var receivingCountry                = ""
  private var messageType                     = ""
  private var messageRefId                    = ""
  private var messageTypeIndic                = ""
  private var reportingPeriod                 = ""
  private var timestamp                       = ""

  // Per-body accumulator. `null` when we're not inside a body.
  private var current: BodyBuilder = null
  private val bodies               = scala.collection.mutable.ArrayBuffer.empty[CarfBody]

  // File-level classification accumulators. Populated as we stream.
  private var sawTestDataDocType                    = false
  private var sawOtherNexus                         = false
  private var sawCryptoUsers                        = false
  private val rcaspDocTypeIndics                    = scala.collection.mutable.ArrayBuffer.empty[String]
  private val cryptoUserDocTypeIndics               = scala.collection.mutable.ArrayBuffer.empty[String]

  override def startElement(uri: String, localName: String, qName: String, attrs: Attributes): Unit = {
    text.clear()
    // Push first so `parentIs` reflects the newly-open element's ancestors.
    path = localName :: path
    localName match {
      case "CARFBody" =>
        current = new BodyBuilder
      case "CryptoUsers" =>
        if (current != null) current.cryptoUsersCount += 1
        sawCryptoUsers = true
      case "OtherNexus" if parentIs("RCASP") =>
        sawOtherNexus = true
      case _ =>
    }
  }

  override def characters(ch: Array[Char], start: Int, length: Int): Unit =
    text.appendAll(ch, start, length)

  override def endElement(uri: String, localName: String, qName: String): Unit = {
    val value = text.toString.trim

    // --- DocTypeIndic classification (fires anywhere) -----------------
    if (localName == "DocTypeIndic") {
      if (CarfMessageHandler.TestDataDocTypes.contains(value)) sawTestDataDocType = true
      if (pathStartsWith("DocTypeIndic", "DocSpec", "RCASP")) rcaspDocTypeIndics += value
      else if (pathStartsWith("DocTypeIndic", "DocSpec", "CryptoUsers")) cryptoUserDocTypeIndics += value
    }

    // --- MessageSpec children -----------------------------------------
    if (parentIs("MessageSpec")) localName match {
      case "SendingEntityIN"     => sendingEntityIN = Some(value)
      case "TransmittingCountry" => transmittingCountry = value
      case "ReceivingCountry"    => receivingCountry = value
      case "MessageType"         => messageType = value
      case "MessageRefId"        => messageRefId = value
      case "MessageTypeIndic"    => messageTypeIndic = value
      case "ReportingPeriod"     => reportingPeriod = value
      case "Timestamp"           => timestamp = value
      case _                     =>
    }

    if (current != null) {

      // NumberofTransactions appears inside every crypto transaction
      // branch AND inside RRPT — we don't care which; just sum.
      if (localName == "NumberofTransactions") {
        value.toLongOption.foreach(n => current.transactionsCount += n)
      }

      // RCASP identity — Individual first + last name.
      // Path when FirstName ends: FirstName / Name / Individual / RCASP_ID / RCASP / CARFBody / ...
      if (localName == "FirstName" && pathStartsWith("FirstName", "Name", "Individual", "RCASP_ID", "RCASP")) {
        current.rcaspFirstName = value
      }
      if (localName == "LastName" && pathStartsWith("LastName", "Name", "Individual", "RCASP_ID", "RCASP")) {
        current.rcaspLastName = value
      }

      // RCASP identity — Entity name (simpleContent).
      // Path when Name ends: Name / Entity / RCASP_ID / RCASP / CARFBody / ...
      if (localName == "Name" && pathStartsWith("Name", "Entity", "RCASP_ID", "RCASP")) {
        if (current.rcaspEntityName.isEmpty) current.rcaspEntityName = value
      }

      // RCASP DocRefId — path: DocRefId / DocSpec / RCASP / CARFBody / ...
      if (localName == "DocRefId" && pathStartsWith("DocRefId", "DocSpec", "RCASP")) {
        current.rcaspDocRefId = value
      }

      // Finish this body.
      if (localName == "CARFBody") {
        val name =
          if (current.rcaspEntityName.nonEmpty) current.rcaspEntityName
          else s"${current.rcaspFirstName} ${current.rcaspLastName}".trim

        bodies += CarfBody(
          rcaspDocRefId     = current.rcaspDocRefId,
          rcaspName         = name,
          cryptoUsersCount  = current.cryptoUsersCount,
          transactionsCount = current.transactionsCount,
        )
        current = null
      }
    }

    path = path.tail
  }

  /**
   * Combine the accumulated data into a ParsedCarfMessage, or a chain
   * of ParseErrors if the date/dateTime crash guards trip. The XSD
   * validator has already fired schema-level errors independently.
   */
  def buildResult: ValidatedNec[ParseError, ParsedCarfMessage] = {
    val validatedDate: ValidatedNec[ParseError, LocalDate] =
      try LocalDate.parse(reportingPeriod).validNec
      catch {
        case _: DateTimeParseException =>
          ParseError.BadDate("ReportingPeriod", reportingPeriod).invalidNec
      }

    val validatedTimestamp: ValidatedNec[ParseError, Instant] =
      parseXsdDateTime(timestamp) match {
        case Some(instant) => instant.validNec
        case None          => ParseError.BadDateTime("Timestamp", timestamp).invalidNec
      }

    val users = cryptoUserDocTypeIndics
    val classification = FileClassification(
      isTestData                   = sawTestDataDocType,
      hasOtherNexus                = sawOtherNexus,
      hasCryptoUsers               = sawCryptoUsers,
      rcaspDocTypeIndics           = rcaspDocTypeIndics.toList,
      // "All users are corrections/deletions" is false when there are
      // no users to speak of — see FileClassification's docstring.
      allCryptoUsersAreCorrections = users.nonEmpty && users.forall(_ == "OECD2"),
      allCryptoUsersAreDeletions   = users.nonEmpty && users.forall(_ == "OECD3"),
    )

    (validatedDate, validatedTimestamp).mapN { (date, ts) =>
      ParsedCarfMessage(
        spec = MessageSpec(
          sendingEntityIN     = sendingEntityIN,
          transmittingCountry = transmittingCountry,
          receivingCountry    = receivingCountry,
          messageType         = messageType,
          messageRefId        = messageRefId,
          messageTypeIndic    = messageTypeIndic,
          reportingPeriod     = date,
          timestamp           = ts,
        ),
        bodies         = bodies.toList,
        classification = classification,
      )
    }
  }

  // --- helpers -----------------------------------------------------------

  private def parentIs(name: String): Boolean = path.tail match {
    case parent :: _ => parent == name
    case _           => false
  }

  /** True when `path` starts with `names` in that order (head first). */
  private def pathStartsWith(names: String*): Boolean = {
    val it = path.iterator
    names.forall(n => it.hasNext && it.next() == n)
  }

  /**
   * `xsd:dateTime` is more permissive than `Instant.parse`. It accepts
   *  - a bare `2024-12-31T23:59:59`      (no zone)
   *  - a UTC form `2024-12-31T23:59:59Z`
   *  - an explicit offset `…±HH:MM`
   *
   * We try each of the three ISO forms in turn. Anything that matches
   * none of them (empty string, garbage) returns `None` and the caller
   * surfaces a [[ParseError.BadDateTime]].
   */
  private def parseXsdDateTime(ts: String): Option[Instant] =
    if (ts.isEmpty) None
    else
      Try(Instant.parse(ts))                                            // ends in "Z"
        .orElse(Try(OffsetDateTime.parse(ts).toInstant))                // ±HH:MM offset
        .orElse(Try(LocalDateTime.parse(ts).toInstant(ZoneOffset.UTC))) // no zone → treat as UTC
        .toOption

  private final class BodyBuilder {
    var rcaspFirstName    = ""
    var rcaspLastName     = ""
    var rcaspEntityName   = ""
    var rcaspDocRefId     = ""
    var cryptoUsersCount  = 0
    var transactionsCount = 0L
  }
}

object CarfMessageHandler {
  /** DocTypeIndic values that mark a message as test data per the CARF STF schema. */
  val TestDataDocTypes: Set[String] = Set("OECD10", "OECD11", "OECD12", "OECD13")
}
