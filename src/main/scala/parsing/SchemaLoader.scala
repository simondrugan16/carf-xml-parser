package parsing

import javax.xml.XMLConstants
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.{Schema, SchemaFactory}
import java.io.File

/**
 * Compiles an XSD once so a long-running process can reuse it for every
 * parse without re-reading the schema files from disk each time.
 *
 * The JDK's SchemaFactory automatically follows `<xs:import>` /
 * `<xs:include>` references relative to the root schema's location, so
 * multi-file schema bundles (e.g. an OECD schema that pulls in common
 * types) work as-is — just drop the whole bundle under data/schemas/
 * and point at the root file.
 */
object SchemaLoader {

  /** Load a compiled schema from a single root XSD file. */
  def fromFile(rootXsd: File): Schema = {
    require(rootXsd.exists(), s"Schema file not found: ${rootXsd.getAbsolutePath}")
    factory().newSchema(new StreamSource(rootXsd))
  }

  /** Load a compiled schema from several XSDs (order matters). */
  def fromFiles(roots: Seq[File]): Schema = {
    roots.foreach(f => require(f.exists(), s"Schema file not found: ${f.getAbsolutePath}"))
    factory().newSchema(roots.map(f => new StreamSource(f): javax.xml.transform.Source).toArray)
  }

  private def factory(): SchemaFactory = {
    val f = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
    // Block external DTD/schema references during schema loading itself.
    f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
    // Allow "file" so relative imports within data/schemas/ still resolve.
    f.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file")
    f
  }
}
