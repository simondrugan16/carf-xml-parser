package models

/**
 * All the ways a Transfer file can fail to parse.
 *
 * Modelled as a sealed ADT so callers can pattern-match on the specific
 * kind of failure (schema violation, malformed date, IO problem) rather
 * than parsing a string message.
 */
sealed trait ParseError {
  def render: String
}

object ParseError {

  /** Recoverable schema violation reported by the XSD validator. */
  final case class SchemaViolation(line: Int, column: Int, message: String) extends ParseError {
    def render: String = s"Line $line col $column: $message"
  }

  /** Fatal parse error — usually malformed XML, not a schema issue. */
  final case class FatalXmlError(line: Int, column: Int, message: String) extends ParseError {
    def render: String = s"Fatal at line $line col $column: $message"
  }

  /**
   * A date field could not be parsed. This is a **crash guard**, not
   * extra validation: the XSD's `xs:date` check already accepts /
   * rejects the value. We surface a BadDate only so that a schema
   * violation upstream doesn't turn into an unhandled
   * `DateTimeParseException` when we later call `LocalDate.parse`
   * inside the handler. Callers that trust the schema can ignore it.
   */
  final case class BadDate(field: String, value: String) extends ParseError {
    def render: String = s"Field '$field' had invalid date value '$value'"
  }

  /** Same story as [[BadDate]] but for `xs:dateTime` fields. */
  final case class BadDateTime(field: String, value: String) extends ParseError {
    def render: String = s"Field '$field' had invalid dateTime value '$value'"
  }

  /** Underlying stream failed (network dropped, disk error, etc.). */
  final case class IoFailure(message: String) extends ParseError {
    def render: String = s"IO failure: $message"
  }
}
