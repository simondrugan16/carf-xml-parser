package http

import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient.{Redirect, Version}
import java.net.http.HttpResponse.BodyHandlers
import java.net.http.{HttpClient, HttpRequest}
import java.time.Duration

/**
 * Streams an HTTP response body straight into a consumer without
 * buffering the whole payload to disk or memory first.
 *
 * Uses the JDK's built-in `java.net.http.HttpClient` (Java 11+) so we
 * don't pull in a fat HTTP dependency for this demo. In a Play app you
 * would swap this for `WSClient.url(url).stream()`; the important
 * property — that the SAX parser reads bytes as the network delivers
 * them — is the same either way.
 */
object StreamingDownloader {

  private val client: HttpClient =
    HttpClient
      .newBuilder()
      .version(Version.HTTP_2)
      .connectTimeout(Duration.ofSeconds(10))
      .followRedirects(Redirect.NORMAL)
      .build()

  /**
   * Open a streaming InputStream to `url` and hand it to `use`. The
   * stream is closed when `use` returns (or throws) so the underlying
   * connection is released promptly.
   *
   * A 250 MB response will use roughly the SAX buffer's worth of memory
   * (a few KB), regardless of the file size, because bytes flow:
   *   socket -> InputStream -> SAX parser -> data model
   * without ever being fully accumulated.
   */
  def withStream[A](url: String)(use: InputStream => A): A = {
    val request = HttpRequest
      .newBuilder(URI.create(url))
      .timeout(Duration.ofMinutes(5))
      .GET()
      .build()

    val response = client.send(request, BodyHandlers.ofInputStream())

    if (response.statusCode() / 100 != 2) {
      response.body().close()
      throw new java.io.IOException(
        s"HTTP ${response.statusCode()} for $url"
      )
    }

    val body = response.body()
    try use(body) finally body.close()
  }
}
