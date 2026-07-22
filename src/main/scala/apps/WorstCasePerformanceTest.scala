package apps

import cats.data.Validated
import parsing.CarfParser

import java.io.File

/**
 * Parses the largest realistic CARF file our design has to cope with:
 * a message where every single `<CryptoUsers>` block is a deletion
 * (`DocSpec.DocTypeIndic = OECD3`). That's the shape that puts the
 * most weight on `FileClassification`, because the handler has to
 * track every user's DocTypeIndic in an ArrayBuffer to decide whether
 * `allCryptoUsersAreDeletions` should be true.
 *
 * The 250 MB default is our target ceiling. Override via the first CLI
 * arg: `sbt "runMain apps.WorstCasePerformanceTest 100"`.
 *
 * The generated file is cached under `data/generated/` so re-running
 * this app doesn't pay the ~10 s generation cost every time. Delete
 * the file if you want to regenerate.
 */
object WorstCasePerformanceTest {

  def main(args: Array[String]): Unit = {
    val mb        = args.headOption.flatMap(_.toIntOption).getOrElse(250)
    val outFile   = new File(s"data/generated/carf-worst-case-${mb}mb-all-deletions.xml")
    val bytes     = mb.toLong * 1024L * 1024L

    if (!outFile.exists() || outFile.length() < bytes) {
      println(s"Generating ${mb} MB all-deletions CARF file at ${outFile.getPath} ...")
      Option(outFile.getParentFile).foreach(_.mkdirs())
      XmlGenerator.generate(outFile, bytes, XmlGenerator.Profile.AllDeletions)
    } else {
      println(s"Reusing existing ${outFile.getPath} (${outFile.length() / (1024 * 1024)} MB).")
    }

    val parser  = CarfParser.default()
    val runtime = Runtime.getRuntime

    System.gc()
    val memBefore = runtime.totalMemory() - runtime.freeMemory()

    val startNs = System.nanoTime()
    val result  = parser.parse(outFile)
    val elapsedMs = (System.nanoTime() - startNs) / 1e6

    val memAfter  = runtime.totalMemory() - runtime.freeMemory()
    val actualMb  = outFile.length().toDouble / (1024 * 1024)
    val mbPerSec  = actualMb / (elapsedMs / 1000.0)

    println()
    println("Worst-case parse (all deletions)")
    println(f"  File:            $actualMb%.1f MB")
    println(f"  Wall clock:      $elapsedMs%.0f ms")
    println(f"  Throughput:      $mbPerSec%.1f MB/s")
    println(f"  Heap used:       ${memBefore.toDouble / (1024 * 1024)}%.1f MB -> ${memAfter.toDouble / (1024 * 1024)}%.1f MB")

    result match {
      case Validated.Valid(msg) =>
        val users = msg.bodies.map(_.cryptoUsersCount).sum
        println()
        println(s"  CryptoUsers parsed:              $users")
        println(s"  allCryptoUsersAreDeletions:      ${msg.classification.allCryptoUsersAreDeletions}")
        println(s"  allCryptoUsersAreCorrections:    ${msg.classification.allCryptoUsersAreCorrections}")
        println(s"  MessageTypeIndic:                ${msg.spec.messageTypeIndic}")

        // Cheap sanity check — parsing must produce the flags we claim.
        require(msg.classification.allCryptoUsersAreDeletions,
          "Expected allCryptoUsersAreDeletions = true on an all-deletions file")

      case Validated.Invalid(errs) =>
        println()
        println("Parse FAILED — first errors:")
        errs.iterator.take(5).foreach(e => println(s"  - ${e.render}"))
        sys.exit(1)
    }
  }
}
