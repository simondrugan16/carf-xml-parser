package apps

import cats.data.Validated
import concurrent.ParallelValidator
import parsing.CarfParser

import java.io.File
import scala.concurrent.duration._

/**
 * Schema-validates a batch of XML files in parallel and prints a
 * summary: wall-clock, throughput (files/sec, MB/sec), per-file
 * timings, and a bit of GC/memory info.
 *
 * Usage:
 *   sbt "runMain apps.PerformanceTest"
 *     -> validates every *.xml under data/generated/ with default
 *        concurrency
 *
 *   sbt "runMain apps.PerformanceTest dir=data/generated concurrency=8 pool=8"
 *
 *   sbt "runMain apps.PerformanceTest files=a.xml,b.xml,c.xml concurrency=4"
 *
 *   sbt "runMain apps.PerformanceTest dir=data/generated repeat=3"
 *     -> validate each file `repeat` times (for warmed-up timings)
 */
object PerformanceTest {

  def main(args: Array[String]): Unit = {
    val cfg = Config.parse(args)

    val files = cfg.files match {
      case Some(list) => list
      case None =>
        val dir = cfg.dir.getOrElse(new File("data/generated"))
        if (!dir.isDirectory)
          sys.error(s"Not a directory: ${dir.getAbsolutePath}. Run XmlGenerator first or pass dir=...")
        dir.listFiles(f => f.isFile && f.getName.endsWith(".xml")).toList.sorted
    }

    if (files.isEmpty) sys.error("No files to validate.")

    val schemaFile = cfg.schema.getOrElse(new File(CarfParser.DefaultSchemaPath))
    val parser     = CarfParser.fromSchemaFile(schemaFile)

    val batch =
      if (cfg.repeat > 1) Seq.fill(cfg.repeat)(files).flatten else files

    val totalBytes = batch.map(_.length()).sum
    val runtime    = Runtime.getRuntime

    println(f"""|Performance test
                |  schema:       ${schemaFile.getPath}
                |  files:        ${files.size} unique (${batch.size} runs total)
                |  total size:   ${totalBytes.toDouble / (1024 * 1024)}%.1f MB across all runs
                |  pool size:    ${cfg.pool}
                |  concurrency:  ${cfg.concurrency}
                |""".stripMargin)

    val validator = new ParallelValidator(parser, poolSize = cfg.pool, maxConcurrent = cfg.concurrency)
    try {
      // Encourage a clean baseline before timing.
      System.gc()
      val memBefore = usedMemory(runtime)
      val started   = System.nanoTime()

      val results = validator.validateAllBlocking(batch, cfg.timeout)

      val elapsedNs = System.nanoTime() - started
      val memAfter  = usedMemory(runtime)

      report(results, elapsedNs, totalBytes, memBefore, memAfter)
    } finally validator.close()
  }

  private def report(
    results: Seq[concurrent.FileResult],
    elapsedNs: Long,
    totalBytes: Long,
    memBefore: Long,
    memAfter: Long,
  ): Unit = {
    val elapsedMs = elapsedNs / 1e6
    val elapsedS  = elapsedNs / 1e9
    val (ok, bad) = results.partition(_.result.isValid)

    val perFileMs = results.map(_.durationNanos / 1e6).sorted
    val p50 = percentile(perFileMs, 50)
    val p95 = percentile(perFileMs, 95)
    val p99 = percentile(perFileMs, 99)
    val max = perFileMs.lastOption.getOrElse(0.0)

    val mbTotal    = totalBytes.toDouble / (1024 * 1024)
    val filesPerS  = results.size / math.max(elapsedS, 1e-9)
    val mbPerS     = mbTotal      / math.max(elapsedS, 1e-9)

    println("---")
    println(f"Wall clock:      $elapsedMs%.0f ms")
    println(f"Throughput:      $filesPerS%.2f files/s | $mbPerS%.1f MB/s")
    println(f"Per-file (ms):   p50=$p50%.1f  p95=$p95%.1f  p99=$p99%.1f  max=$max%.1f")
    println(f"Memory used:     ${memBefore.toDouble / (1024 * 1024)}%.1f MB -> ${memAfter.toDouble / (1024 * 1024)}%.1f MB")
    println(f"Results:         ${ok.size} valid, ${bad.size} invalid")

    if (bad.nonEmpty) {
      println()
      println("Invalid files:")
      bad.take(10).foreach {
        case concurrent.FileResult(f, Validated.Invalid(errs), _) =>
          println(s"  - ${f.getName}")
          errs.iterator.take(3).foreach(e => println(s"      * ${e.render}"))
          if (errs.length > 3) println(s"      * ...and ${errs.length - 3} more")
        case _ => // unreachable
      }
      if (bad.size > 10) println(s"  ...and ${bad.size - 10} more invalid files")
    }
  }

  private def usedMemory(rt: Runtime): Long = rt.totalMemory() - rt.freeMemory()

  private def percentile(sortedMs: Seq[Double], p: Int): Double = {
    if (sortedMs.isEmpty) 0.0
    else {
      val idx = math.min(sortedMs.size - 1, (p.toDouble / 100.0 * sortedMs.size).toInt)
      sortedMs(idx)
    }
  }

  private final case class Config(
    dir: Option[File],
    files: Option[Seq[File]],
    schema: Option[File],
    pool: Int,
    concurrency: Int,
    repeat: Int,
    timeout: FiniteDuration,
  )

  private object Config {
    def parse(args: Array[String]): Config = {
      val kv = args.iterator.flatMap { s =>
        val i = s.indexOf('=')
        if (i < 0) None else Some(s.substring(0, i) -> s.substring(i + 1))
      }.toMap
      Config(
        dir         = kv.get("dir").map(new File(_)),
        files       = kv.get("files").map(_.split(",").toSeq.map(new File(_))),
        schema      = kv.get("schema").map(new File(_)),
        pool        = kv.get("pool").map(_.toInt).getOrElse(Runtime.getRuntime.availableProcessors()),
        concurrency = kv.get("concurrency").map(_.toInt).getOrElse(Runtime.getRuntime.availableProcessors()),
        repeat      = kv.get("repeat").map(_.toInt).getOrElse(1),
        timeout     = kv.get("timeout").map(s => s.toLong.seconds).getOrElse(30.minutes),
      )
    }
  }
}
