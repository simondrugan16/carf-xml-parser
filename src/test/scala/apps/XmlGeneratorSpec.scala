package apps

import cats.data.Validated
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import parsing.CarfParser

import java.io.File
import java.nio.file.Files

class XmlGeneratorSpec extends AnyFlatSpec with Matchers {

  private val parser = CarfParser.default()

  private def tempDir(): File = {
    val d = Files.createTempDirectory("xmlgen").toFile
    d.deleteOnExit()
    d
  }

  "generate" should "produce a schema-valid CARF file of at least the target size" in {
    val dir  = tempDir()
    val file = new File(dir, "carf-small.xml")
    XmlGenerator.generate(file, targetBytes = 8L * 1024)
    file.length() should be >= 8L * 1024

    parser.parse(file) shouldBe a[Validated.Valid[_]]
  }

  it should "cross the periodic-flush threshold when many users are needed" in {
    val dir  = tempDir()
    val file = new File(dir, "carf-flush.xml")
    // Each user is roughly ~1.2 KB, so ~300 KB target requires 200+
    // users and exercises the `counter % 200 == 0` flush branch.
    XmlGenerator.generate(file, targetBytes = 300L * 1024)
    file.length() should be >= 300L * 1024
    parser.parse(file) shouldBe a[Validated.Valid[_]]
  }

  "main" should "run in batch mode with an explicit sizes list" in {
    val dir = tempDir()
    XmlGenerator.main(Array("sizes=8kb,16kb", s"outDir=${dir.getAbsolutePath}"))
    val files = dir.listFiles().toList
    files.map(_.getName).sorted shouldBe List("carf-16kb.xml", "carf-8kb.xml")
    files.foreach(_.length() should be > 0L)
  }

  it should "run in single-file mode via positional args" in {
    val dir = tempDir()
    val out = new File(dir, "one.xml")
    XmlGenerator.main(Array("4kb", out.getAbsolutePath))
    out.exists() shouldBe true
    parser.parse(out) shouldBe a[Validated.Valid[_]]
  }

  it should "accept size suffixes kb / mb / gb (via successful batch)" in {
    val dir = tempDir()
    // 0.001mb ~= 1049 bytes; 1kb = 1024 bytes; 0.00001gb ~= 10737 bytes.
    XmlGenerator.main(Array("sizes=1kb,0.001mb,0.00001gb", s"outDir=${dir.getAbsolutePath}"))
    dir.listFiles().length shouldBe 3
  }

  it should "fail on a malformed key=value argument" in {
    val ex = intercept[RuntimeException] {
      XmlGenerator.main(Array("bogus"))
    }
    ex.getMessage should include("key=value")
  }
}
