package app.scrapegoat

import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class ScrapeGoatTest {
    private val pages = mapOf(
        "/" to "<title>Home</title><a href=\"/about\">About</a><a href=\"/files/report.pdf\">r</a><a href=\"https://other.example/x\">ext</a><a href=\"/private/secret\">s</a>",
        "/about" to "<title>About us</title><p>Our annual report covers the free trial &amp; pricing.</p><a href=\"/files/notes.docx\">n</a><script>var hidden=\"zzz\"</script>",
        "/private/secret" to "<title>Secret</title>should not be crawled",
    )

    /** Tiny HTTP server on a raw socket (the JDK's HttpServer isn't visible to Android unit tests). */
    private fun serve(): ServerSocket {
        val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!ss.isClosed) {
                val sock = try { ss.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) {
                    sock.use {
                        val req = it.getInputStream().bufferedReader().readLine() ?: return@thread
                        val (method, path) = req.split(" ").let { p -> p[0] to p[1] }
                        val (code, ctype, body) = when {
                            path == "/robots.txt" -> Triple(200, "text/plain", "User-agent: *\nDisallow: /private\n")
                            path.startsWith("/files/") -> Triple(200, "application/octet-stream", "x")
                            pages.containsKey(path) -> Triple(200, "text/html", pages[path]!!)
                            else -> Triple(404, "text/plain", "")
                        }
                        val len = if (path.startsWith("/files/")) 1234 else body.toByteArray().size
                        val head = "HTTP/1.1 $code X\r\nContent-Type: $ctype\r\nContent-Length: $len\r\nConnection: close\r\n\r\n"
                        it.getOutputStream().apply { write(head.toByteArray()); if (method != "HEAD" && len == body.toByteArray().size) write(body.toByteArray()); flush() }
                    }
                }
            }
        }
        return ss
    }

    @Test fun crawlsOwnSiteAndSearches() {
        val srv = serve()
        try {
            val r = Crawler.crawl("http://127.0.0.1:${srv.localPort}/", delayMs = 0)
            assertEquals(listOf("About us", "Home"), r.pages.map { it.title }.sorted())
            assertTrue("robots.txt respected", r.pages.none { it.url.contains("private") })
            assertTrue("scripts stripped", r.pages.none { it.text.contains("zzz") })
            assertEquals(listOf("docx", "pdf"), r.files.map { it.ext }.sorted())
            assertEquals(1234L, r.files.first().size)
            assertEquals(1, SearchIndex.findFiles(r.files, ".PDF").size)

            val idx = SearchIndex(r.pages)
            assertEquals("About us", idx.search("annual report")[0].title)
            assertEquals(1, idx.search("\"free trial\"").size)
            assertEquals(listOf("Home"), idx.search("about -annual").map { it.title })
            assertTrue(idx.search("pricing")[0].snippet.contains("<mark>pricing</mark>"))
        } finally { srv.close() }
    }

    @Test fun snippetHighlightCannotBreakEntities() {
        val idx = SearchIndex(listOf(Page("http://x/", "T", "fish & amp chips")))
        val s = idx.search("amp")[0].snippet
        assertTrue(s, s.contains("&amp;") && s.contains("<mark>amp</mark>"))
    }

    @Test fun decodesEntitiesAndLinks() {
        assertEquals("a & b <c>", Crawler.decode("a &amp; b &lt;c&gt;"))
        assertEquals("A", Crawler.decode("&#65;"))
        assertEquals(listOf("http://h/a", "http://h/b.pdf"), Crawler.extractLinks("<a href='/a#x'>1</a><img src=b.pdf><a href=\"mailto:x@y\">", "http://h/"))
    }

    @Test fun robotsRules() {
        val r = Crawler.parseRobots("User-agent: other\nDisallow: /\n\nUser-agent: *\nDisallow: /private # c\nCrawl-delay: 2\n")
        assertTrue(r.allowed("/public")); assertFalse(r.allowed("/private/x")); assertEquals(2.0, r.delaySeconds, 0.0)
    }
}
