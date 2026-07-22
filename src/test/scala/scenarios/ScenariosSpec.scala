package scenarios

import cats.data.Validated
import models._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import parsing.CarfParser

import java.io.File
import java.nio.file.Files

/**
 * Drives the parser against every file in `data/scenarios/` and
 * confirms it behaves the way the file's top-of-file comment says
 * it should. Each scenario file is named after the situation it
 * demonstrates so a browser of the repo can see at a glance what's
 * being exercised.
 *
 * A separate `large generated file` test proves classification stays
 * correct — and fast — on a big input. Default is 10 MB; run with
 * `-Dscenario.large.mb=250` if you want to burn a few seconds
 * verifying the 250 MB target end-to-end.
 */
class ScenariosSpec extends AnyFlatSpec with Matchers {

  private val parser = CarfParser.default()
  private val dir    = new File("data/scenarios")

  private def parse(name: String) =
    parser.parse(new File(dir, name))

  private def classify(name: String): FileClassification =
    parse(name) match {
      case Validated.Valid(msg) => msg.classification
      case Validated.Invalid(errs) =>
        fail(s"$name was expected to be schema-valid but failed with:\n  " +
          errs.iterator.map(_.render).mkString("\n  "))
    }

  // -- classification scenarios -----------------------------------------

  "production-typical.xml" should "look like a normal OECD1 submission" in {
    val c = classify("production-typical.xml")
    c.isTestData shouldBe false
    c.hasOtherNexus shouldBe false
    c.hasCryptoUsers shouldBe true
    c.rcaspDocTypeIndics shouldBe List("OECD1")
    c.allCryptoUsersAreCorrections shouldBe false
    c.allCryptoUsersAreDeletions shouldBe false
  }

  "test-data-oecd10-rcasp.xml" should "be flagged as test data via the RCASP DocSpec" in {
    val c = classify("test-data-oecd10-rcasp.xml")
    c.isTestData shouldBe true
    c.hasCryptoUsers shouldBe false
    c.rcaspDocTypeIndics shouldBe List("OECD10")
  }

  "test-data-oecd11-user.xml" should "be flagged as test data via a CryptoUsers DocSpec" in {
    val c = classify("test-data-oecd11-user.xml")
    c.isTestData shouldBe true
    c.hasCryptoUsers shouldBe true
    c.rcaspDocTypeIndics shouldBe List("OECD1")
  }

  "has-other-nexus.xml" should "set hasOtherNexus to true" in {
    val c = classify("has-other-nexus.xml")
    c.hasOtherNexus shouldBe true
  }

  "no-crypto-users.xml" should "have hasCryptoUsers false and NEVER 'all users are …' true" in {
    val c = classify("no-crypto-users.xml")
    c.hasCryptoUsers shouldBe false
    c.allCryptoUsersAreCorrections shouldBe false
    c.allCryptoUsersAreDeletions shouldBe false
  }

  "all-users-corrections.xml" should "have allCryptoUsersAreCorrections = true" in {
    val c = classify("all-users-corrections.xml")
    c.hasCryptoUsers shouldBe true
    c.allCryptoUsersAreCorrections shouldBe true
    c.allCryptoUsersAreDeletions shouldBe false
  }

  "all-users-deletions.xml" should "have allCryptoUsersAreDeletions = true" in {
    val c = classify("all-users-deletions.xml")
    c.hasCryptoUsers shouldBe true
    c.allCryptoUsersAreCorrections shouldBe false
    c.allCryptoUsersAreDeletions shouldBe true
  }

  "users-mixed-doctypes.xml" should "have neither 'all users' flag set" in {
    val c = classify("users-mixed-doctypes.xml")
    c.hasCryptoUsers shouldBe true
    c.allCryptoUsersAreCorrections shouldBe false
    c.allCryptoUsersAreDeletions shouldBe false
  }

  "multi-body-different-doctypes.xml" should "expose one DocTypeIndic per body, in order" in {
    val c = classify("multi-body-different-doctypes.xml")
    c.rcaspDocTypeIndics shouldBe List("OECD1", "OECD2")
  }

  // -- error / truncation scenario --------------------------------------

  "too-many-schema-errors.xml" should "truncate the error list at maxErrors" in {
    parse("too-many-schema-errors.xml") match {
      case Validated.Invalid(errs) =>
        val schemaErrors = errs.iterator.collect { case sv: ParseError.SchemaViolation => sv }.toList
        // Default maxErrors is 200. Truncation appends a single sentinel
        // "Truncated: ..." SchemaViolation, so we should see 201 total.
        // Anything beyond is a bug or a Xerces cascade — either way,
        // the cap MUST hold.
        schemaErrors.size should be <= 201
        schemaErrors.exists(_.message.startsWith("Truncated:")) shouldBe true

        info(s"Captured ${schemaErrors.size} schema errors (cap = ${CarfParser.DefaultMaxErrors} + 1 sentinel)")
      case other =>
        fail(s"expected Invalid, got $other")
    }
  }

  // -- performance smoke on a large input -------------------------------

  "a large generated file" should "still populate classification correctly and stay fast" in {
    val mb = sys.props.get("scenario.large.mb").flatMap(_.toIntOption).getOrElse(10)
    val tmp = Files.createTempDirectory("scenario-large").toFile
    tmp.deleteOnExit()
    val target = new File(tmp, s"carf-$mb-mb.xml")

    apps.XmlGenerator.generate(target, targetBytes = mb.toLong * 1024L * 1024L)

    val startedNs = System.nanoTime()
    val result    = parser.parse(target)
    val elapsedMs = (System.nanoTime() - startedNs) / 1e6
    val actualMb  = target.length().toDouble / (1024 * 1024)
    val mbPerSec  = actualMb / (elapsedMs / 1000.0)

    result match {
      case Validated.Valid(msg) =>
        // Classification must fire on huge inputs too. XmlGenerator emits
        // OECD1 for both RCASP and every CryptoUser, so:
        msg.classification.isTestData shouldBe false
        msg.classification.hasOtherNexus shouldBe false
        msg.classification.hasCryptoUsers shouldBe true
        msg.classification.rcaspDocTypeIndics shouldBe List("OECD1")

        // Cheap sanity guard: at least 5 MB/s. On the demo machine the
        // parser sustains ~40 MB/s; this leaves plenty of headroom for
        // slower CI hardware while still flagging any accidental
        // regression that adds a non-trivial per-element cost.
        info(f"Parsed $actualMb%.1f MB in $elapsedMs%.0f ms — $mbPerSec%.1f MB/s")
        mbPerSec should be > 5.0

      case Validated.Invalid(errs) =>
        fail(s"large generated file should parse cleanly: ${errs.iterator.take(3).map(_.render).mkString("; ")}")
    }
  }
}
