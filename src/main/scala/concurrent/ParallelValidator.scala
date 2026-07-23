package concurrent

import cats.data.ValidatedNec
import models._
import parsing.CarfParser

import java.io.File
import java.util.concurrent.{Executors, Semaphore, TimeUnit}
import scala.concurrent.duration.FiniteDuration
import scala.concurrent.{ExecutionContext, Future}
import scala.util.Try

/**
 * Validates many XML files concurrently on a DEDICATED thread pool.
 *
 *  - The pool is not `ExecutionContext.global`, so parsing cannot
 *    starve the rest of the JVM (Play handlers, cats-effect, etc.).
 *  - The compiled schema held by [[CarfParser]] is thread-safe for
 *    read access, and each `parse` call builds its own SAXParser, so
 *    no locking is needed on the hot path.
 *
 * `poolSize` is the only knob. It bounds two things at once:
 *
 *  - How many parses run in parallel (via the executor).
 *  - How many parses are IN FLIGHT (queued or running) at any moment
 *    — a semaphore sized to `poolSize` is acquired on the caller
 *    thread BEFORE `Future.apply`, so a batch of a million files
 *    doesn't allocate a million Future objects up front.
 *
 * The caller loop paces itself against the semaphore, so if you're
 * calling `validateAll` from a single-threaded ExecutionContext you
 * should wrap it in a `Future { validator.validateAll(...) }` on a
 * different EC — otherwise you'll pin the caller thread until the
 * whole batch is submitted.
 */
final class ParallelValidator(
  parser: CarfParser,
  poolSize: Int,
) extends AutoCloseable {

  require(poolSize > 0, "poolSize must be > 0")

  private val executor                      = Executors.newFixedThreadPool(poolSize, namedFactory)
  private implicit val ec: ExecutionContext = ExecutionContext.fromExecutor(executor)
  private val gate                          = new Semaphore(poolSize, /* fair = */ true)

  /**
   * Validate a batch of files. Returns a Future that completes with
   * one result per input file, in the same order.
   */
  def validateAll(files: Seq[File]): Future[Seq[FileResult]] = {
    val futures = files.map { f =>
      // Block the caller until a pool slot is free — bounds in-flight
      // Future allocations to `poolSize` regardless of batch size.
      gate.acquire()

      val task = Future {
        val started = System.nanoTime()
        // CarfParser.parse already converts unexpected Throwables into
        // ParseError.IoFailure, so a single bad file cannot fail the
        // batch. See CarfParser for detail.
        val result = parser.parse(f)
        FileResult(f, result, System.nanoTime() - started)
      }

      // Release regardless of outcome. `andThen` runs after the task
      // completes and preserves the original result.
      task.andThen { case _ => Try(gate.release()) }
    }
    Future.sequence(futures)
  }

  /** Block until all validations complete or the timeout expires. */
  def validateAllBlocking(files: Seq[File], timeout: FiniteDuration): Seq[FileResult] =
    scala.concurrent.Await.result(validateAll(files), timeout)

  override def close(): Unit = {
    executor.shutdown()
    if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
      executor.shutdownNow()
      ()
    }
  }

  private def namedFactory: java.util.concurrent.ThreadFactory = {
    val counter = new java.util.concurrent.atomic.AtomicInteger(0)
    (r: Runnable) => {
      val t = new Thread(r, s"xml-parser-${counter.incrementAndGet()}")
      t.setDaemon(true)
      t
    }
  }
}

final case class FileResult(
  file: File,
  result: ValidatedNec[ParseError, ParsedCarfMessage],
  durationNanos: Long,
)
