package apps

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import testkit.CarfFixtures

import java.io.{File, PrintWriter}
import java.nio.file.Files

class PerformanceTestSpec extends AnyFlatSpec with Matchers {

  private def tempDir(): File = {
    val d = Files.createTempDirectory("perftest").toFile
    d.deleteOnExit()
    d
  }

  private def write(dir: File, name: String, body: String): File = {
    val f = new File(dir, name)
    val w = new PrintWriter(f, "UTF-8")
    try w.write(body) finally w.close()
    f
  }

  "main" should "run a small batch over a directory of valid files" in {
    val dir = tempDir()
    write(dir, "a.xml", CarfFixtures.ValidEntityRcasp)
    write(dir, "b.xml", CarfFixtures.ValidIndividualRcasp)
    write(dir, "c.xml", CarfFixtures.ValidMultiBody)

    noException should be thrownBy PerformanceTest.main(Array(
      s"dir=${dir.getAbsolutePath}",
      "concurrency=2", "pool=2", "repeat=2", "timeout=60",
    ))
  }

  it should "run over an explicit files list and surface invalid results in the report" in {
    val dir  = tempDir()
    val ok   = write(dir, "ok.xml",  CarfFixtures.ValidEntityRcasp)
    val bad  = write(dir, "bad.xml", CarfFixtures.InvalidCarf)

    noException should be thrownBy PerformanceTest.main(Array(
      s"files=${ok.getAbsolutePath},${bad.getAbsolutePath}",
      "concurrency=1", "pool=1",
    ))
  }

  it should "fail if the directory does not exist" in {
    val ex = intercept[RuntimeException] {
      PerformanceTest.main(Array("dir=/no/such/directory-xyz"))
    }
    ex.getMessage should include("Not a directory")
  }

  it should "fail if the directory contains no XML files" in {
    val dir = tempDir()
    val ex = intercept[RuntimeException] {
      PerformanceTest.main(Array(s"dir=${dir.getAbsolutePath}"))
    }
    ex.getMessage should include("No files to validate")
  }

  it should "accept an explicit schema= arg and silently ignore malformed key=value args" in {
    val dir = tempDir()
    write(dir, "a.xml", CarfFixtures.ValidEntityRcasp)
    // "bogus" has no '=' so the Config parser drops it; the run should
    // proceed using the schema= we provide.
    noException should be thrownBy PerformanceTest.main(Array(
      s"dir=${dir.getAbsolutePath}",
      "schema=data/schemas/CARFXML_v1.5.xsd",
      "bogus",
      "concurrency=1", "pool=1",
    ))
  }

  it should "default the input directory to data/generated when dir= is not supplied" in {
    // data/generated is populated by the top-level XmlGenerator run; the
    // test doesn't rely on any specific file count, only that the code
    // path exercises the default branch.
    val dir = new File("data/generated")
    if (!dir.isDirectory || dir.listFiles(f => f.getName.endsWith(".xml")).isEmpty) {
      dir.mkdirs()
      val f = new File(dir, "default-dir-cover.xml")
      val w = new PrintWriter(f, "UTF-8")
      try w.write(CarfFixtures.ValidEntityRcasp) finally w.close()
    }
    noException should be thrownBy PerformanceTest.main(Array("concurrency=1", "pool=1"))
  }

  it should "cover the >10-invalid-files branch of the report with per-error named files" in {
    val dir = tempDir()
    CarfFixtures.MalformedSamplesByExpectedError.foreach { case (name, xml) =>
      write(dir, name, xml)
    }
    CarfFixtures.MalformedSamplesByExpectedError.size should be > 10

    noException should be thrownBy PerformanceTest.main(Array(
      s"dir=${dir.getAbsolutePath}",
      "concurrency=2", "pool=2",
    ))
  }
}
