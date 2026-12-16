package app.scrapegoat

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.time.Instant

data class Page(val url: String, val title: String, val text: String)
data class FileEntry(val url: String, val ext: String, val type: String?, val size: Long?, val foundOn: String?)
data class CrawlResult(val startUrl: String, val crawledAt: String, val pages: List<Page>, val files: List<FileEntry>)

class Robots(private val rules: List<String>, val delaySeconds: Double) {
    fun allowed(path: String) = rules.none { path.startsWith(it.substringBefore('*').removeSuffix("$")) }
}

/**
 * Polite same-site crawler. Only follows links on the starting host, obeys
 * robots.txt, rate-limits itself and identifies itself honestly.
 * Files are listed (HEAD only), never downloaded.
 */
object Crawler {
    const val UA = "scrape-goat/1.0 (owner-run crawler)"
    private const val MAX_BODY = 2_000_000
    private val FILE_EXT = Regex("\\.([a-z0-9]{2,5})$", RegexOption.IGNORE_CASE)
    private val HTML_EXT = setOf("html", "htm", "php", "asp", "aspx", "jsp", "shtml")
    private val NAMED = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")
    private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val DOT_I = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    private val BLOCKS = Regex("<(script|style|noscript|template|svg)\\b.*?</\\1>", DOT_I)
    private val COMMENTS = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val TAGS = Regex("<[^>]+>")
    private val SPACE = Regex("\\s+")
    private val TITLE = Regex("<title[^>]*>(.*?)</title>", DOT_I)
    private val LINK = Regex(
        "<(?:a|link|iframe|embed|source|img)\\b[^>]*?\\b(?:href|src)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
        RegexOption.IGNORE_CASE
    )

    fun decode(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        if (e[0] == '#') {
            val n = if (e.length > 1 && (e[1] == 'x' || e[1] == 'X')) e.drop(2).toIntOrNull(16) else e.drop(1).toIntOrNull()
            if (n != null && n in 1..0x10FFFF) String(Character.toChars(n)) else m.value
        } else NAMED[e.lowercase()] ?: m.value
    }

    fun htmlToText(html: String): String {
        var s = BLOCKS.replace(html, " ")
        s = COMMENTS.replace(s, " ")
        s = TAGS.replace(s, " ")
        return SPACE.replace(decode(s), " ").trim()
    }

    fun extractLinks(html: String, base: String): List<String> {
        val out = LinkedHashSet<String>()
        for (m in LINK.findAll(html)) {
            val raw = decode((m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }).trim())
            if (raw.isEmpty() || Regex("^(mailto|tel|javascript|data):", RegexOption.IGNORE_CASE).containsMatchIn(raw)) continue
            try {
                val u = URL(URL(base), raw)
                if (u.protocol == "http" || u.protocol == "https") out.add(URL(u.protocol, u.host, u.port, u.file).toString())
            } catch (_: Exception) {}
        }
        return out.toList()
    }

    fun parseRobots(txt: String): Robots {
        val rules = ArrayList<String>(); var applies = false; var delay = 0.0
        for (line in txt.lines()) {
            val l = line.substringBefore('#')
            if (!l.contains(':')) continue
            val key = l.substringBefore(':').trim().lowercase()
            val v = l.substringAfter(':').trim()
            when {
                key == "user-agent" -> applies = v == "*" || v.contains("scrape-goat", ignoreCase = true)
                applies && key == "disallow" && v.isNotEmpty() -> rules.add(v)
                applies && key == "crawl-delay" -> delay = maxOf(delay, v.toDoubleOrNull() ?: 0.0)
            }
        }
        return Robots(rules, delay)
    }

    private fun hostKey(u: URL) = u.host.lowercase() + if (u.port != -1) ":${u.port}" else ""
    private val URL.ext: String? get() = FILE_EXT.find(path)?.groupValues?.get(1)?.lowercase()

    private class Resp(val code: Int, val url: String, val ctype: String, val length: Long?, val body: String?)

    private fun request(url: String, method: String = "GET", readIf: (String) -> Boolean = { false }): Resp {
        var cur = url
        for (hop in 0..5) {
            val c = URL(cur).openConnection() as HttpURLConnection
            c.requestMethod = method
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000; c.readTimeout = 15000
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "text/html,*/*;q=0.5")
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    if (loc != null) { cur = URL(URL(cur), loc).toString(); continue }
                }
                val raw = c.contentType ?: ""
                val ctype = raw.substringBefore(';').trim().lowercase()
                val length = c.getHeaderField("Content-Length")?.toLongOrNull()
                var body: String? = null
                if (method == "GET" && code in 200..299 && readIf(ctype)) {
                    val cs = try { Charset.forName(raw.substringAfter("charset=", "UTF-8").trim().trim('"')) } catch (_: Exception) { Charsets.UTF_8 }
                    val buf = ByteArrayOutputStream()
                    c.inputStream.use { i ->
                        val chunk = ByteArray(8192)
                        while (buf.size() < MAX_BODY) { val n = i.read(chunk); if (n < 0) break; buf.write(chunk, 0, n) }
                    }
                    body = String(buf.toByteArray(), cs)
                }
                return Resp(code, cur, ctype, length, body)
            } finally { c.disconnect() }
        }
        throw IOException("too many redirects")
    }

    private fun recordFile(files: MutableMap<String, FileEntry>, url: String, ext: String, foundOn: String) {
        if (files.containsKey(url)) return
        var size: Long? = null; var type: String? = null
        try { val r = request(url, "HEAD"); size = r.length; type = r.ctype.ifEmpty { null } } catch (_: Exception) {}
        files[url] = FileEntry(url, ext, type, size, foundOn)
    }

    fun crawl(
        startUrl: String, maxPages: Int = 200, maxDepth: Int = 5, delayMs: Long = 500,
        onProgress: (String) -> Unit = {}, stop: () -> Boolean = { false },
    ): CrawlResult {
        val start = URL(startUrl)
        val key = hostKey(start)
        val robots = try {
            parseRobots(request(URL(start, "/robots.txt").toString()) { true }.body ?: "")
        } catch (_: Exception) { parseRobots("") }
        val wait = maxOf(delayMs, (robots.delaySeconds * 1000).toLong())

        val seen = hashSetOf(start.toString())
        val queue = ArrayDeque<Pair<String, Int>>().apply { add(start.toString() to 0) }
        val pages = ArrayList<Page>(); val files = LinkedHashMap<String, FileEntry>()

        while (queue.isNotEmpty() && pages.size < maxPages && !stop()) {
            val (url, depth) = queue.removeFirst()
            val u = URL(url)
            if (!robots.allowed(u.path.ifEmpty { "/" })) { onProgress("skip (robots.txt): $url"); continue }
            val ext = u.ext
            if (ext != null && ext !in HTML_EXT) { recordFile(files, url, ext, "link"); continue }

            val res = try { request(url) { it.contains("html") || it.contains("xml") } }
                      catch (e: Exception) { onProgress("error: $url (${e.message})"); continue }
            if (hostKey(URL(res.url)) != key) continue
            if (res.body == null) { // non-HTML without a telling extension
                if (res.code in 200..299) files[url] = FileEntry(url, ext ?: res.ctype.substringAfter('/').substringBefore('+'), res.ctype, res.length, null)
                continue
            }
            val title = decode(TITLE.find(res.body)?.groupValues?.get(1) ?: "").replace(SPACE, " ").trim()
            pages.add(Page(res.url, title.ifEmpty { res.url }, htmlToText(res.body)))
            onProgress("[${pages.size}/$maxPages] $url")

            for (link in extractLinks(res.body, res.url)) {
                val lu = URL(link)
                if (hostKey(lu) != key) continue // never leave the site you started on
                val lext = lu.ext
                if (lext != null && lext !in HTML_EXT) { recordFile(files, link, lext, url); continue }
                if (seen.add(link) && depth < maxDepth) queue.add(link to depth + 1)
            }
            if (queue.isNotEmpty() && !stop()) Thread.sleep(wait)
        }
        return CrawlResult(start.toString(), Instant.now().toString(), pages, files.values.toList())
    }
}
