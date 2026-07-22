package models

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class ParseErrorSpec extends AnyFlatSpec with Matchers {

  "SchemaViolation.render" should "include line and column" in {
    ParseError.SchemaViolation(7, 42, "bad thing").render shouldBe "Line 7 col 42: bad thing"
  }

  "FatalXmlError.render" should "flag itself as fatal" in {
    ParseError.FatalXmlError(1, 1, "unclosed tag").render shouldBe "Fatal at line 1 col 1: unclosed tag"
  }

  "BadDate.render" should "quote the field and value" in {
    ParseError.BadDate("ReportingPeriod", "nope").render shouldBe
      "Field 'ReportingPeriod' had invalid date value 'nope'"
  }

  "BadDateTime.render" should "quote the field and value" in {
    ParseError.BadDateTime("Timestamp", "").render shouldBe
      "Field 'Timestamp' had invalid dateTime value ''"
  }

  "IoFailure.render" should "prefix the message" in {
    ParseError.IoFailure("socket closed").render shouldBe "IO failure: socket closed"
  }
}
