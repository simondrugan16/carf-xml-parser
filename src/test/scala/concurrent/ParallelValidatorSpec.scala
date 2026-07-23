package concurrent

import cats.data.Validated
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import parsing.CarfParser
import testkit.CarfFixtures

import java.io.{File, PrintWriter}
import java.nio.file.Files
import scala.concurrent.duration._

class ParallelValidatorSpec extends AnyFlatSpec with Matchers {

  private val parser = CarfParser.default()

  private def writeTempXml(name: String, body: String): File = {
    val tmp = Files.createTempFile(name, ".xml").toFile
    tmp.deleteOnExit()
    val w = new PrintWriter(tmp, "UTF-8")
    try w.write(body) finally w.close()
    tmp
  }

  "The constructor" should "reject non-positive poolSize" in {
    intercept[IllegalArgumentException](new ParallelValidator(parser, 0))
  }

  "validateAllBlocking" should "validate a mixed batch and return per-file results" in {
    val good = writeTempXml("good", CarfFixtures.ValidEntityRcasp)
    val bad  = writeTempXml("bad",  CarfFixtures.InvalidCarf)

    val v = new ParallelValidator(parser, poolSize = 2)
    try {
      val results = v.validateAllBlocking(Seq(good, bad, good), 30.seconds)
      results should have size 3
      results.head.result shouldBe a[Validated.Valid[_]]
      results(1).result shouldBe a[Validated.Invalid[_]]
      results(2).result shouldBe a[Validated.Valid[_]]
      results.foreach(_.durationNanos should be > 0L)
    } finally v.close()
  }

  it should "process batches larger than the pool without dropping results" in {
    // 6 files with a pool of 2 exercises the "caller loop paces itself
    // against the internal semaphore" path — the extra files can't be
    // in flight until earlier ones release a permit.
    val files = (1 to 6).map(i => writeTempXml(s"good-$i", CarfFixtures.ValidEntityRcasp))
    val v     = new ParallelValidator(parser, poolSize = 2)
    try {
      val results = v.validateAllBlocking(files, 30.seconds)
      results should have size 6
      results.foreach(_.result shouldBe a[Validated.Valid[_]])
    } finally v.close()
  }

  "close()" should "be idempotent (safe to call after use)" in {
    val v = new ParallelValidator(parser, poolSize = 1)
    v.close()
    noException should be thrownBy v.close()
  }
}
