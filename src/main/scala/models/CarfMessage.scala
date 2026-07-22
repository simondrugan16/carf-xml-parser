package models

import java.time.{Instant, LocalDate}

/**
 * Case classes we end up with after parsing a CARF (Crypto-Asset
 * Reporting Framework) XML message.
 *
 * We don't model every leaf in the OECD schema — the point here is to
 * demonstrate streaming schema validation, not exhaustive marshalling.
 * The fields we do keep are the ones a downstream system typically
 * needs to route the message and summarise its contents.
 */

/** Top-level of a CARF file. */
final case class ParsedCarfMessage(
  spec: MessageSpec,
  bodies: List[CarfBody],
  classification: FileClassification,
)

/**
 * File-level flags callers can show to a submitter so they can confirm
 * they are uploading the correct kind of document. All of these are
 * pure observations of what's inside — no judgement on whether the
 * file is "good" or "bad".
 *
 *  - `isTestData` — any `DocTypeIndic` anywhere in the message is one
 *    of the CARF test values (OECD10 / OECD11 / OECD12 / OECD13).
 *  - `hasOtherNexus` — at least one `RCASP` carries an `<OtherNexus>`
 *    element (the XSD makes it optional).
 *  - `hasCryptoUsers` — at least one `<CryptoUsers>` block is present
 *    (CARFBody's users are optional).
 *  - `rcaspDocTypeIndics` — the `DocTypeIndic` from each RCASP's
 *    DocSpec, in the order the bodies appear. One entry per CARFBody.
 *  - `allCryptoUsersAreCorrections` — every CryptoUsers.DocSpec.DocTypeIndic
 *    is `OECD2`. **False when there are no CryptoUsers**, because
 *    "all users are corrections" only reads sensibly to a submitter
 *    if there are users at all.
 *  - `allCryptoUsersAreDeletions` — every CryptoUsers.DocSpec.DocTypeIndic
 *    is `OECD3`. Same empty-list rule as above.
 */
final case class FileClassification(
  isTestData: Boolean,
  hasOtherNexus: Boolean,
  hasCryptoUsers: Boolean,
  rcaspDocTypeIndics: List[String],
  allCryptoUsersAreCorrections: Boolean,
  allCryptoUsersAreDeletions: Boolean,
)

/** Contents of `<MessageSpec>`. */
final case class MessageSpec(
  sendingEntityIN: Option[String],
  transmittingCountry: String,
  receivingCountry: String,
  messageType: String,      // must be "CARF" per the schema
  messageRefId: String,
  messageTypeIndic: String, // one of CARF701 / CARF702 / CARF703
  reportingPeriod: LocalDate,
  timestamp: Instant,
)

/**
 * Per `<CARFBody>` summary. Aggregated on the way through so we don't
 * hold every `<RelevantTransactions>` in memory for a 250 MB file.
 */
final case class CarfBody(
  rcaspDocRefId: String,
  rcaspName: String,
  cryptoUsersCount: Int,
  transactionsCount: Long,
)
