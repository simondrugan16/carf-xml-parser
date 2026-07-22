package parsing

import cats.data.Validated
import models._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * Handler-level tests focus on the crash-guard branches in `buildResult`
 * that are hard to reach through a schema-valid parse. Everything else
 * that goes through the handler is exercised by CarfParserSpec.
 */
class CarfMessageHandlerSpec extends AnyFlatSpec with Matchers {

  "buildResult on a fresh handler" should "surface both BadDate and BadDateTime" in {
    val h = new CarfMessageHandler
    h.buildResult match {
      case Validated.Invalid(errs) =>
        errs.exists {
          case ParseError.BadDate("ReportingPeriod", "") => true
          case _                                          => false
        } shouldBe true
        errs.exists {
          case ParseError.BadDateTime("Timestamp", "") => true
          case _                                        => false
        } shouldBe true
      case other => fail(other.toString)
    }
  }
}
