package parsing

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.io.File

class SchemaLoaderSpec extends AnyFlatSpec with Matchers {

  private val root = new File("data/schemas/CARFXML_v1.5.xsd")

  "fromFile" should "compile the CARF root schema (and follow xs:imports)" in {
    val schema = SchemaLoader.fromFile(root)
    schema should not be null
  }

  it should "reject a missing file via require()" in {
    val ex = intercept[IllegalArgumentException] {
      SchemaLoader.fromFile(new File("data/schemas/does-not-exist.xsd"))
    }
    ex.getMessage should include("Schema file not found")
  }

  "fromFiles" should "compile a sequence of XSDs" in {
    val schema = SchemaLoader.fromFiles(Seq(
      new File("data/schemas/isocarftypes_v1.1.xsd"),
      new File("data/schemas/oecdcarftypes_v5.0.xsd"),
      root,
    ))
    schema should not be null
  }

  it should "reject the batch when any file is missing" in {
    intercept[IllegalArgumentException] {
      SchemaLoader.fromFiles(Seq(root, new File("data/schemas/missing.xsd")))
    }
  }
}
