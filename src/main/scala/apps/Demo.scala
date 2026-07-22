package apps

import cats.data.Validated
import models._
import parsing.CarfParser

import java.io.File

/**
 * Runs the parser against the two example CARF files and shows the
 * result type — including how ValidatedNec surfaces multiple errors
 * at once when a message fails schema validation.
 */
object Demo {

  def main(args: Array[String]): Unit = {
    val parser = CarfParser.default()

    banner("Parsing a VALID CARF file")
    render(parser.parse(new File("data/valid-carf.xml")))

    banner("Parsing an INVALID CARF file (bad date + missing MessageRefId + bad enum)")
    render(parser.parse(new File("data/invalid-carf.xml")))
  }

  private def banner(title: String): Unit = {
    println()
    println("=" * 60)
    println(title)
    println("=" * 60)
  }

  private def render(result: cats.data.ValidatedNec[ParseError, ParsedCarfMessage]): Unit =
    result match {
      case Validated.Valid(msg) =>
        println("Parse succeeded.")
        println()
        println("MessageSpec:")
        println(s"  Sending entity IN:   ${msg.spec.sendingEntityIN.getOrElse("(none)")}")
        println(s"  Transmitting -> Receiving: ${msg.spec.transmittingCountry} -> ${msg.spec.receivingCountry}")
        println(s"  Message type:        ${msg.spec.messageType}")
        println(s"  Message ref id:      ${msg.spec.messageRefId}")
        println(s"  Message type indic:  ${msg.spec.messageTypeIndic}")
        println(s"  Reporting period:    ${msg.spec.reportingPeriod}")
        println(s"  Timestamp:           ${msg.spec.timestamp}")
        println()
        println("File classification:")
        val c = msg.classification
        println(s"  Test data:                     ${c.isTestData}")
        println(s"  Has OtherNexus on any RCASP:   ${c.hasOtherNexus}")
        println(s"  Has any CryptoUsers:           ${c.hasCryptoUsers}")
        println(s"  RCASP DocTypeIndics:           ${c.rcaspDocTypeIndics.mkString("[", ", ", "]")}")
        println(s"  All CryptoUsers = corrections: ${c.allCryptoUsersAreCorrections}")
        println(s"  All CryptoUsers = deletions:   ${c.allCryptoUsersAreDeletions}")
        println()
        println(s"CARFBody entries (${msg.bodies.size}):")
        msg.bodies.take(5).foreach { b =>
          println(s"  - RCASP '${b.rcaspName}' [${b.rcaspDocRefId}] — ${b.cryptoUsersCount} users, ${b.transactionsCount} transactions")
        }
        if (msg.bodies.size > 5) println(s"  ...and ${msg.bodies.size - 5} more")

      case Validated.Invalid(errors) =>
        println(s"Parse failed with ${errors.length} error(s):")
        errors.iterator.foreach(e => println(s"  - ${e.render}"))
    }
}
