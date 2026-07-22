package parsing

import cats.data.Validated
import models._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import testkit.CarfFixtures

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

class FileClassificationSpec extends AnyFlatSpec with Matchers {

  private val parser = CarfParser.default()

  private def classifyOf(xml: String): FileClassification = {
    val bytes = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))
    parser.parse(bytes) match {
      case Validated.Valid(msg) => msg.classification
      case other                => fail(s"expected Valid, got $other")
    }
  }

  "isTestData" should "be true when any DocTypeIndic is OECD10/11/12/13" in {
    classifyOf(CarfFixtures.ClassifyTestData).isTestData shouldBe true
  }

  it should "be false on a production-only file" in {
    classifyOf(CarfFixtures.ValidEntityRcasp).isTestData shouldBe false
  }

  "hasOtherNexus" should "flip to true when RCASP has an OtherNexus" in {
    classifyOf(CarfFixtures.ClassifyWithOtherNexus).hasOtherNexus shouldBe true
  }

  it should "be false when no RCASP has an OtherNexus" in {
    classifyOf(CarfFixtures.ValidEntityRcasp).hasOtherNexus shouldBe false
  }

  "hasCryptoUsers" should "be true when any CryptoUsers block exists" in {
    classifyOf(CarfFixtures.ValidEntityRcasp).hasCryptoUsers shouldBe true
  }

  it should "be false when the message has only RCASP blocks and no users" in {
    classifyOf(CarfFixtures.ClassifyMultiBodyDocTypes).hasCryptoUsers shouldBe false
  }

  "rcaspDocTypeIndics" should "collect one DocTypeIndic per body, in order" in {
    classifyOf(CarfFixtures.ClassifyMultiBodyDocTypes).rcaspDocTypeIndics shouldBe
      List("OECD1", "OECD2")
  }

  "allCryptoUsersAreCorrections" should "be true when every user DocTypeIndic is OECD2" in {
    val c = classifyOf(CarfFixtures.ClassifyAllCorrections)
    c.allCryptoUsersAreCorrections shouldBe true
    c.allCryptoUsersAreDeletions shouldBe false
  }

  it should "be false when user DocTypeIndics are mixed" in {
    val c = classifyOf(CarfFixtures.ClassifyMixedUserDocTypes)
    c.allCryptoUsersAreCorrections shouldBe false
    c.allCryptoUsersAreDeletions shouldBe false
  }

  it should "be false when the file has no CryptoUsers at all" in {
    // Vacuous-true would mislead the "confirm your submission" UX.
    val c = classifyOf(CarfFixtures.ClassifyMultiBodyDocTypes)
    c.hasCryptoUsers shouldBe false
    c.allCryptoUsersAreCorrections shouldBe false
    c.allCryptoUsersAreDeletions shouldBe false
  }

  "allCryptoUsersAreDeletions" should "be true when every user DocTypeIndic is OECD3" in {
    val c = classifyOf(CarfFixtures.ClassifyAllDeletions)
    c.allCryptoUsersAreDeletions shouldBe true
    c.allCryptoUsersAreCorrections shouldBe false
  }
}
