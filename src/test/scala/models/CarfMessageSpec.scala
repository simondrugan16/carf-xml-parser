package models

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.time.{Instant, LocalDate}

class CarfMessageSpec extends AnyFlatSpec with Matchers {

  "MessageSpec" should "carry every top-level MessageSpec field" in {
    val spec = MessageSpec(
      sendingEntityIN     = Some("SENDER-001"),
      transmittingCountry = "GB",
      receivingCountry    = "US",
      messageType         = "CARF",
      messageRefId        = "MSG-1",
      messageTypeIndic    = "CARF701",
      reportingPeriod     = LocalDate.of(2024, 12, 31),
      timestamp           = Instant.parse("2024-12-31T23:59:59Z"),
    )
    spec.sendingEntityIN shouldBe Some("SENDER-001")
    spec.transmittingCountry shouldBe "GB"
    spec.receivingCountry shouldBe "US"
    spec.messageType shouldBe "CARF"
    spec.messageRefId shouldBe "MSG-1"
    spec.messageTypeIndic shouldBe "CARF701"
    spec.reportingPeriod shouldBe LocalDate.of(2024, 12, 31)
    spec.timestamp shouldBe Instant.parse("2024-12-31T23:59:59Z")
  }

  "CarfBody" should "carry the summary fields" in {
    val body = CarfBody(
      rcaspDocRefId     = "DOC-1",
      rcaspName         = "Acme",
      cryptoUsersCount  = 3,
      transactionsCount = 42L,
    )
    body.rcaspDocRefId shouldBe "DOC-1"
    body.rcaspName shouldBe "Acme"
    body.cryptoUsersCount shouldBe 3
    body.transactionsCount shouldBe 42L
  }

  "ParsedCarfMessage" should "hold the spec, list of bodies, and classification" in {
    val spec = MessageSpec(None, "GB", "US", "CARF", "M", "CARF701",
      LocalDate.of(2024, 1, 1), Instant.parse("2024-01-01T00:00:00Z"))
    val bodies = List(CarfBody("d1", "one", 1, 1L), CarfBody("d2", "two", 2, 2L))
    val classification = FileClassification(
      isTestData                   = false,
      hasOtherNexus                = false,
      hasCryptoUsers               = true,
      rcaspDocTypeIndics           = List("OECD1"),
      allCryptoUsersAreCorrections = false,
      allCryptoUsersAreDeletions   = false,
    )
    val msg = ParsedCarfMessage(spec, bodies, classification)
    msg.spec shouldBe spec
    msg.bodies shouldBe bodies
    msg.classification shouldBe classification
  }
}
