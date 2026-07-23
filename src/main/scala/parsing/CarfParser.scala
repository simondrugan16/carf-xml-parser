package parsing

import cats.data.{NonEmptyChain, Validated, ValidatedNec}
import cats.syntax.all._
import models._
import org.xml.sax.{ErrorHandler, InputSource, SAXException, SAXParseException}

import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
import javax.xml.validation.Schema
import java.io.{File, IOException, InputStream}
import scala.collection.mutable.ListBuffer
import scala.util.control.NonFatal

/**
 * Parses and validates CARF (Crypto-Asset Reporting Framework) XML.
 *
 * In ONE streaming pass this class:
 *   1. Reads the XML as a stream (never loads it fully into memory).
 *   2. Validates each element against the compiled CARF XSD bundle.
 *   3. Accumulates schema errors (up to `maxErrors`, then truncates).
 *   4. Extracts a compact `ParsedCarfMessage` summary via [[CarfMessageHandler]].
 *
 * The schema is compiled once (see [[SchemaLoader]]) and reused across
 * every parse — critical for a long-running service that validates
 * many files, since XSD compilation of the full CARF bundle (with the
 * ISO country + currency enumerations) is non-trivial.
 *
 * Returns a `ValidatedNec[ParseError, ParsedCarfMessage]` so callers
 * can see EVERY problem in one go (Validated accumulates), pattern
 * match on the ADT rather than parsing strings, and combine results
 * across many files with cats syntax.
 *
 * @param maxErrors soft cap on the number of `SchemaViolation` errors
 *                  retained per file. A hostile 250 MB document could
 *                  otherwise generate millions of validation errors
 *                  and exhaust the heap. When exceeded, one final
 *                  "truncated" entry is appended and later violations
 *                  are dropped. Fatal errors are not affected.
 */
final class CarfParser(compiledSchema: Schema, val maxErrors: Int = CarfParser.DefaultMaxErrors) {

  require(maxErrors > 0, "maxErrors must be > 0")

  /** Parse from any InputStream — file, HTTP response body, in-memory bytes. */
  def parse(source: InputStream): ValidatedNec[ParseError, ParsedCarfMessage] = {
    val factory = SAXParserFactory.newInstance()
    factory.setNamespaceAware(true)
    factory.setSchema(compiledSchema)

    // Security hardening: block XML External Entity (XXE) attacks.
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false)
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    factory.setXIncludeAware(false)

    val handler = new CarfMessageHandler
    val errors  = ListBuffer.empty[ParseError]
    var truncated = false

    val reader = factory.newSAXParser().getXMLReader
    reader.setContentHandler(handler)

    reader.setErrorHandler(new ErrorHandler {
      def warning(e: SAXParseException): Unit = ()
      def error(e: SAXParseException): Unit = {
        if (errors.size < maxErrors) {
          errors += ParseError.SchemaViolation(e.getLineNumber, e.getColumnNumber, e.getMessage)
        } else if (!truncated) {
          truncated = true
          errors += ParseError.SchemaViolation(
            e.getLineNumber, e.getColumnNumber,
            s"Truncated: more than $maxErrors schema errors in this file; further errors dropped.",
          )
        }
      }
      def fatalError(e: SAXParseException): Unit = {
        errors += ParseError.FatalXmlError(e.getLineNumber, e.getColumnNumber, e.getMessage)
        throw e
      }
    })

    try {
      reader.parse(new InputSource(source))
      val schemaErrors: ValidatedNec[ParseError, Unit] =
        NonEmptyChain.fromSeq(errors.toList) match {
          case Some(nec) => Validated.invalid(nec)
          case None      => ().validNec
        }
      schemaErrors *> handler.buildResult
    } catch {
      case _: SAXException =>
        val chain = NonEmptyChain
          .fromSeq(errors.toList)
          .getOrElse(NonEmptyChain.one(ParseError.FatalXmlError(0, 0, "Unknown SAX failure")))
        Validated.invalid(chain)
      case e: IOException =>
        ParseError.IoFailure(Option(e.getMessage).getOrElse(e.getClass.getSimpleName)).invalidNec
      case e: StackOverflowError =>
        // Recoverable: unwind, this file is toast, move on.
        ParseError.IoFailure(s"stack overflow: ${Option(e.getMessage).getOrElse("(possibly deeply nested XML)")}").invalidNec
      case NonFatal(e) =>
        // Anything else Xerces threw unexpectedly — don't take down the
        // batch just because one file misbehaved. NonFatal excludes
        // OutOfMemoryError, InterruptedException, ThreadDeath, etc.
        ParseError.IoFailure(s"${e.getClass.getSimpleName}: ${Option(e.getMessage).getOrElse("(no message)")}").invalidNec
    }
  }

  /** Convenience: parse straight from a file on disk. */
  def parse(file: File): ValidatedNec[ParseError, ParsedCarfMessage] = {
    // Open the file inside the ValidatedNec envelope so a missing /
    // unreadable file becomes an IoFailure instead of a thrown
    // FileNotFoundException — callers already expect an Invalid on
    // any file-level problem.
    val opened: Either[ParseError, InputStream] =
      try Right(new java.io.BufferedInputStream(new java.io.FileInputStream(file)))
      catch {
        case e: IOException =>
          Left(ParseError.IoFailure(Option(e.getMessage).getOrElse(e.getClass.getSimpleName)))
      }
    opened match {
      case Left(err) => err.invalidNec
      case Right(in) =>
        try parse(in) finally in.close()
    }
  }
}

object CarfParser {

  /** Default root schema location for this project. */
  val DefaultSchemaPath: String = "data/schemas/CARFXML_v1.5.xsd"

  /** Default cap on retained schema errors per file. */
  val DefaultMaxErrors: Int = 200

  /** Build a parser from a root XSD file. Imports are followed automatically. */
  def fromSchemaFile(xsd: File, maxErrors: Int = DefaultMaxErrors): CarfParser =
    new CarfParser(SchemaLoader.fromFile(xsd), maxErrors)

  /** Build a parser from the default CARF schema location. */
  def default(maxErrors: Int = DefaultMaxErrors): CarfParser =
    fromSchemaFile(new File(DefaultSchemaPath), maxErrors)

  /** Build a parser from a pre-compiled schema (share across threads). */
  def fromSchema(schema: Schema, maxErrors: Int = DefaultMaxErrors): CarfParser =
    new CarfParser(schema, maxErrors)
}
