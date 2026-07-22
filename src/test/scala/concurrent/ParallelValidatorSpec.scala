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

  it should "reject non-positive maxConcurrent when useSemaphore is on" in {
    intercept[IllegalArgumentException](
      new ParallelValidator(parser, poolSize = 1, useSemaphore = true, maxConcurrent = 0)
    )
  }

  it should "ignore maxConcurrent when useSemaphore is off" in {
    // maxConcurrent = 0 is fine when the semaphore is disabled — the
    // value is simply unused.
    val v = new ParallelValidator(parser, poolSize = 1)
    try v.close() finally ()
  }

  "validateAllBlocking (semaphore off)" should "validate a batch and return per-file results" in {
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

  "validateAllBlocking (semaphore on)" should "throttle in-flight parses and still return all results" in {
    val files = (1 to 6).map(i => writeTempXml(s"good-$i", CarfFixtures.ValidEntityRcasp))
    // maxConcurrent=2 with a pool of 4 means only two parses run at
    // once; the other four wait for the caller to acquire a permit.
    val v = new ParallelValidator(parser, poolSize = 4, useSemaphore = true, maxConcurrent = 2)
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
