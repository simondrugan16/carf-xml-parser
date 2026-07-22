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
 * Optional throttling (`useSemaphore = true`) inserts a semaphore that
 * caps in-flight parses to `maxConcurrent`. The semaphore is acquired
 * on the CALLER'S THREAD (before `Future.apply` submits the task),
 * which paces the whole batch's bookkeeping — with the semaphore off,
 * N Future objects for N files are all allocated eagerly and queued;
 * with it on, only up to `maxConcurrent` are in flight at once, so
 * memory stays bounded even for very large batches.
 *
 * When to turn it on: batches whose file count could be much larger
 * than the pool size, or when each parse's peak memory is what you
 * really want to cap. For small, known batches (`files.size <=
 * poolSize`), leave it off — the pool itself is the limit.
 */
final class ParallelValidator(
  parser: CarfParser,
  poolSize: Int,
  useSemaphore: Boolean = false,
  maxConcurrent: Int    = 0,
) extends AutoCloseable {

  require(poolSize > 0, "poolSize must be > 0")
  if (useSemaphore) require(maxConcurrent > 0, "maxConcurrent must be > 0 when useSemaphore is true")

  private val executor                        = Executors.newFixedThreadPool(poolSize, namedFactory)
  private implicit val ec: ExecutionContext   = ExecutionContext.fromExecutor(executor)
  private val gate: Option[Semaphore]         =
    if (useSemaphore) Some(new Semaphore(maxConcurrent, /* fair = */ true)) else None

  /**
   * Validate a batch of files. Returns a Future that completes with
   * one result per input file, in the same order.
   */
  def validateAll(files: Seq[File]): Future[Seq[FileResult]] = {
    val futures = files.map { f =>
      // Acquire BEFORE Future.apply so the caller thread paces the
      // submission loop. When the semaphore is off this is a no-op.
      gate.foreach(_.acquire())

      val task = Future {
        val started = System.nanoTime()
        // CarfParser.parse already converts unexpected Throwables into
        // ParseError.IoFailure, so a single bad file cannot fail the
        // batch. See CarfParser for detail.
        val result = parser.parse(f)
        FileResult(f, result, System.nanoTime() - started)
      }

      // Release regardless of success or failure. `andThen` runs after
      // the task completes and preserves the original result.
      gate match {
        case Some(sem) => task.andThen { case _ => Try(sem.release()) }
        case None      => task
      }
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
