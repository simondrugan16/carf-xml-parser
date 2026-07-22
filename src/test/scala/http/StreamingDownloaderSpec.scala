package http

import com.sun.net.httpserver.{HttpExchange, HttpHandler, HttpServer}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.io.IOException
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

/**
 * Drives StreamingDownloader against a locally-bound HttpServer so no
 * real network is involved. The server binds to 127.0.0.1:0 to pick a
 * free port automatically.
 */
class StreamingDownloaderSpec extends AnyFlatSpec with Matchers with BeforeAndAfterAll {

  private var server: HttpServer = _
  private var baseUrl: String    = _

  override def beforeAll(): Unit = {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)

    server.createContext("/ok", new HttpHandler {
      def handle(x: HttpExchange): Unit = respond(x, 200, "hello world")
    })

    server.createContext("/notfound", new HttpHandler {
      def handle(x: HttpExchange): Unit = respond(x, 404, "nope")
    })

    server.createContext("/servererr", new HttpHandler {
      def handle(x: HttpExchange): Unit = respond(x, 500, "boom")
    })

    server.setExecutor(null)
    server.start()
    baseUrl = s"http://127.0.0.1:${server.getAddress.getPort}"
  }

  override def afterAll(): Unit = if (server != null) server.stop(0)

  private def respond(x: HttpExchange, code: Int, body: String): Unit = {
    val bytes = body.getBytes(StandardCharsets.UTF_8)
    x.sendResponseHeaders(code, bytes.length.toLong)
    val os = x.getResponseBody
    try os.write(bytes) finally os.close()
  }

  "withStream" should "yield the body InputStream for a 2xx response" in {
    val body = StreamingDownloader.withStream(s"$baseUrl/ok") { in =>
      new String(in.readAllBytes(), StandardCharsets.UTF_8)
    }
    body shouldBe "hello world"
  }

  it should "close the body when the consumer returns normally" in {
    // The consumer returning normally must complete the try/finally.
    // We assert indirectly: a subsequent call still works (no leaked
    // connections stall the underlying HttpClient).
    StreamingDownloader.withStream(s"$baseUrl/ok") { _ => () }
    StreamingDownloader.withStream(s"$baseUrl/ok") { _ => () }
  }

  it should "close the body when the consumer throws" in {
    intercept[RuntimeException] {
      StreamingDownloader.withStream(s"$baseUrl/ok") { _ => throw new RuntimeException("boom") }
    }
    // And the client is still usable afterwards.
    StreamingDownloader.withStream(s"$baseUrl/ok") { in =>
      in.readAllBytes().length should be > 0
    }
  }

  it should "throw IOException for a 404" in {
    val ex = intercept[IOException] {
      StreamingDownloader.withStream(s"$baseUrl/notfound") { _ => () }
    }
    ex.getMessage should include("404")
  }

  it should "throw IOException for a 500" in {
    intercept[IOException] {
      StreamingDownloader.withStream(s"$baseUrl/servererr") { _ => () }
    }
  }
}
