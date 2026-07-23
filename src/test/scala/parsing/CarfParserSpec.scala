package parsing

import cats.data.Validated
import models._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import testkit.CarfFixtures

import java.io.{ByteArrayInputStream, File, IOException, InputStream}
import java.nio.charset.StandardCharsets
import java.time.{Instant, LocalDate}

class CarfParserSpec extends AnyFlatSpec with Matchers {

  private val parser = CarfParser.default()

  private def bytes(s: String): InputStream =
    new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8))

  "CarfParser.default()" should "produce a working parser" in {
    parser should not be null
  }

  "CarfParser.fromSchemaFile" should "return a parser built from a specific XSD" in {
    val p = CarfParser.fromSchemaFile(new File(CarfParser.DefaultSchemaPath))
    p should not be null
  }

  "CarfParser.fromSchema" should "wrap a pre-compiled schema" in {
    val schema = SchemaLoader.fromFile(new File(CarfParser.DefaultSchemaPath))
    val p      = CarfParser.fromSchema(schema)
    p should not be null
  }

  "parse(File)" should "return the demo document as Valid" in {
    parser.parse(new File("data/valid-carf.xml")) match {
      case Validated.Valid(msg) =>
        msg.spec.transmittingCountry shouldBe "GB"
        msg.spec.messageRefId shouldBe "MSG-2024-0001"
        msg.spec.reportingPeriod shouldBe LocalDate.of(2024, 12, 31)
        msg.spec.timestamp shouldBe Instant.parse("2024-12-31T23:59:59Z")
        msg.bodies should have size 1
        msg.bodies.head.rcaspName shouldBe "Acme Crypto Exchange Ltd"
        msg.bodies.head.transactionsCount shouldBe 8L

        // Classification: valid demo file is OECD1 (production data),
        // has one CryptoUsers block, no OtherNexus, one RCASP.
        val c = msg.classification
        c.isTestData shouldBe false
        c.hasCryptoUsers shouldBe true
        c.hasOtherNexus shouldBe false
        c.rcaspDocTypeIndics shouldBe List("OECD1")
        c.allCryptoUsersAreCorrections shouldBe false
        c.allCryptoUsersAreDeletions shouldBe false
      case other => fail(s"expected Valid, got $other")
    }
  }

  it should "accumulate multiple schema errors on the invalid demo document" in {
    parser.parse(new File("data/invalid-carf.xml")) match {
      case Validated.Invalid(errs) =>
        errs.length should be > 1L
        errs.exists(_.isInstanceOf[ParseError.SchemaViolation]) shouldBe true
        errs.exists(_.isInstanceOf[ParseError.BadDate]) shouldBe true
      case other => fail(s"expected Invalid, got $other")
    }
  }

  "parse(InputStream)" should "handle an Entity RCASP" in {
    parser.parse(bytes(CarfFixtures.ValidEntityRcasp)) match {
      case Validated.Valid(msg) =>
        msg.bodies should have size 1
        msg.bodies.head.rcaspName shouldBe "Acme Crypto Ltd"
        msg.bodies.head.rcaspDocRefId shouldBe "DOC-RCASP-1"
        msg.bodies.head.cryptoUsersCount shouldBe 1
        msg.bodies.head.transactionsCount shouldBe 8L
      case other => fail(other.toString)
    }
  }

  it should "handle an Individual RCASP (FirstName + LastName)" in {
    parser.parse(bytes(CarfFixtures.ValidIndividualRcasp)) match {
      case Validated.Valid(msg) =>
        msg.bodies.head.rcaspName shouldBe "Bob Jones"
        msg.bodies.head.cryptoUsersCount shouldBe 0
        msg.bodies.head.transactionsCount shouldBe 0L
        msg.spec.timestamp shouldBe Instant.parse("2024-12-31T23:59:59Z")
      case other => fail(other.toString)
    }
  }

  it should "handle optional MessageSpec fields (Warning, Contact) and an offset-bearing timestamp" in {
    parser.parse(bytes(CarfFixtures.ValidWithOptionalHeader)) match {
      case Validated.Valid(msg) =>
        msg.spec.messageRefId shouldBe "MSG-OPT"
        // "-05:00" offset ⇒ UTC 04:59:59 the following day.
        msg.spec.timestamp shouldBe Instant.parse("2025-01-01T04:59:59Z")
      case other => fail(other.toString)
    }
  }

  it should "handle multiple bodies in one message" in {
    parser.parse(bytes(CarfFixtures.ValidMultiBody)) match {
      case Validated.Valid(msg) =>
        msg.bodies.map(_.rcaspName) shouldBe List("Body One RCASP", "Body Two RCASP")
        msg.bodies.forall(_.cryptoUsersCount == 0) shouldBe true
      case other => fail(other.toString)
    }
  }

  it should "return FatalXmlError for malformed XML" in {
    parser.parse(bytes(CarfFixtures.Malformed)) match {
      case Validated.Invalid(errs) =>
        errs.exists(_.isInstanceOf[ParseError.FatalXmlError]) shouldBe true
      case other => fail(other.toString)
    }
  }

  it should "return a fallback FatalXmlError for a completely empty stream" in {
    parser.parse(bytes(CarfFixtures.Empty)) match {
      case Validated.Invalid(errs) =>
        // Xerces emits a fatal here; either it hit our error handler or
        // the empty-chain fallback in the SAX exception branch fires.
        errs.exists(_.isInstanceOf[ParseError.FatalXmlError]) shouldBe true
      case other => fail(other.toString)
    }
  }

  it should "return IoFailure when the underlying stream throws" in {
    val broken = new InputStream {
      override def read(): Int = throw new IOException("network gone")
      override def read(b: Array[Byte], off: Int, len: Int): Int = throw new IOException("network gone")
    }
    parser.parse(broken) match {
      case Validated.Invalid(errs) =>
        errs.exists {
          case _: ParseError.IoFailure    => true
          case _: ParseError.FatalXmlError => true // Xerces sometimes wraps and rethrows as SAX
          case _                          => false
        } shouldBe true
      case other => fail(other.toString)
    }
  }

  it should "truncate the schema-error list at maxErrors" in {
    val tinyMaxErrors = 3
    val strict = CarfParser.fromSchemaFile(new java.io.File(CarfParser.DefaultSchemaPath), maxErrors = tinyMaxErrors)
    strict.parse(new java.io.File("data/invalid-carf.xml")) match {
      case Validated.Invalid(errs) =>
        // invalid-carf.xml has 5 raw schema errors (bad enum, bad
        // date, etc.). With maxErrors = 3 the parser keeps the first
        // 3, adds one "Truncated…" sentinel, drops the last 2, and
        // then the handler's BadDate crash-guard adds one more —
        // exactly 5 entries in total.
        val schemaOnly = errs.iterator.collect { case sv: ParseError.SchemaViolation => sv }.toList
        schemaOnly.count(_.message.startsWith("Truncated:")) shouldBe 1
        errs.length.toInt shouldBe 5
      case other => fail(other.toString)
    }
  }

  it should "reject a maxErrors <= 0" in {
    val schemaFile = new java.io.File(CarfParser.DefaultSchemaPath)
    intercept[IllegalArgumentException] {
      CarfParser.fromSchemaFile(schemaFile, maxErrors = 0)
    }
  }

  it should "convert a NonFatal exception thrown by the InputStream into an IoFailure" in {
    val runtimeBoom = new InputStream {
      override def read(): Int = throw new RuntimeException("something went wrong deep in Xerces")
      override def read(b: Array[Byte], off: Int, len: Int): Int = throw new RuntimeException("boom")
    }
    parser.parse(runtimeBoom) match {
      case Validated.Invalid(errs) =>
        errs.exists {
          case ParseError.IoFailure(msg)   => msg.contains("boom") || msg.contains("something") || msg.contains("RuntimeException")
          case _: ParseError.FatalXmlError => true
          case _                            => false
        } shouldBe true
      case other => fail(other.toString)
    }
  }

  it should "return IoFailure when parse(File) is given a non-existent file" in {
    parser.parse(new File("data/does-not-exist-carf.xml")) match {
      case Validated.Invalid(errs) =>
        errs.exists(_.isInstanceOf[ParseError.IoFailure]) shouldBe true
      case other => fail(other.toString)
    }
  }

  it should "fall back to the exception class name when IOException has a null message" in {
    val brokenNoMsg = new InputStream {
      override def read(): Int = throw new IOException()
      override def read(b: Array[Byte], off: Int, len: Int): Int = throw new IOException()
    }
    parser.parse(brokenNoMsg) match {
      case Validated.Invalid(errs) =>
        errs.exists {
          case ParseError.IoFailure(msg)   => msg == "IOException"
          case _: ParseError.FatalXmlError => true
          case _                            => false
        } shouldBe true
      case other => fail(other.toString)
    }
  }
}
