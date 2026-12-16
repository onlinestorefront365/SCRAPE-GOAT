package app.scrapegoat

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Same small API the Node web UI exposes, but in-process: the WebView calls
 * request(method, "/api/...", body) and gets {"status":..,"body":..} back.
 */
class Engine(private val dataFile: File) {
    private class Job { @Volatile var running = true; var error: String? = null; val log = ArrayList<String>() }

    @Volatile private var state: CrawlResult? = null
    @Volatile private var index: SearchIndex? = null
    @Volatile private var job: Job? = null
    @Volatile private var stopFlag = false

    init { load() }

    private fun load() {
        try {
            if (!dataFile.exists()) return
            val o = JSONObject(dataFile.readText())
            val pages = o.getJSONArray("pages").let { a -> List(a.length()) { a.getJSONObject(it).let { p -> Page(p.getString("url"), p.getString("title"), p.getString("text")) } } }
            val files = o.getJSONArray("files").let { a -> List(a.length()) { a.getJSONObject(it).let { f ->
                FileEntry(f.getString("url"), f.getString("ext"), f.optString("type").ifEmpty { null }, if (f.has("size")) f.getLong("size") else null, f.optString("foundOn").ifEmpty { null }) } } }
            set(CrawlResult(o.getString("startUrl"), o.getString("crawledAt"), pages, files))
        } catch (_: Exception) {}
    }

    private fun set(r: CrawlResult) { state = r; index = SearchIndex(r.pages) }

    private fun save(r: CrawlResult) {
        val o = JSONObject().put("startUrl", r.startUrl).put("crawledAt", r.crawledAt)
            .put("pages", JSONArray(r.pages.map { JSONObject().put("url", it.url).put("title", it.title).put("text", it.text) }))
            .put("files", JSONArray(r.files.map { f -> JSONObject().put("url", f.url).put("ext", f.ext).apply {
                f.type?.let { put("type", it) }; f.size?.let { put("size", it) }; f.foundOn?.let { put("foundOn", it) } } }))
        dataFile.writeText(o.toString())
    }

    private fun reply(status: Int, body: Any) = JSONObject().put("status", status).put("body", body).toString()
    private fun err(status: Int, msg: String) = reply(status, JSONObject().put("error", msg))

    fun request(method: String, url: String, body: String): String {
        val path = url.substringBefore('?')
        val q = url.substringAfter('?', "").split('&').filter { it.contains('=') }
            .associate { URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        return try {
            when {
                path == "/api/status" -> status()
                path == "/api/search" -> reply(200, JSONArray((index?.search(q["q"] ?: "", 20) ?: emptyList()).map {
                    JSONObject().put("url", it.url).put("title", it.title).put("score", it.score).put("snippet", it.snippet) }))
                path == "/api/files" -> reply(200, JSONArray((state?.let { SearchIndex.findFiles(it.files, q["types"] ?: "") } ?: emptyList()).map { f ->
                    JSONObject().put("url", f.url).put("ext", f.ext).put("type", f.type ?: JSONObject.NULL).put("size", f.size ?: JSONObject.NULL) }))
                method == "POST" && path == "/api/crawl" -> startCrawl(JSONObject(body.ifEmpty { "{}" }))
                else -> err(404, "not found")
            }
        } catch (e: Exception) { err(500, e.message ?: "error") }
    }

    private fun status(): String {
        val j = job; val s = state
        val o = JSONObject()
        o.put("job", if (j == null) JSONObject.NULL else JSONObject().put("running", j.running).put("log", JSONArray(synchronized(j.log) { j.log.toList() })).apply { j.error?.let { put("error", it) } })
        o.put("site", if (s == null) JSONObject.NULL else JSONObject().put("startUrl", s.startUrl).put("crawledAt", s.crawledAt).put("pages", s.pages.size).put("files", s.files.size))
        return reply(200, o)
    }

    private fun startCrawl(b: JSONObject): String {
        if (!b.optBoolean("confirm", false)) return err(400, "You must confirm you own this site or have permission to crawl it.")
        if (job?.running == true) return err(409, "A crawl is already running.")
        val url = try { URL(b.optString("url")).also { require(it.protocol == "http" || it.protocol == "https") { "scheme" } } }
                  catch (_: Exception) { return err(400, "Enter a valid http(s) URL.") }
        val max = b.optInt("maxPages", 100).coerceIn(1, 1000)
        val j = Job().also { job = it }
        stopFlag = false
        thread(name = "crawl") {
            try {
                val r = Crawler.crawl(url.toString(), maxPages = max, onProgress = { m -> synchronized(j.log) { j.log.add(m); if (j.log.size > 50) j.log.removeAt(0) } }, stop = { stopFlag })
                set(r); save(r)
            } catch (e: Exception) { j.error = e.message ?: "crawl failed" } finally { j.running = false }
        }
        return reply(202, JSONObject().put("started", true))
    }

    fun stop() { stopFlag = true }
}
