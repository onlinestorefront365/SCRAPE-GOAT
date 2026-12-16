package app.scrapegoat

import kotlin.math.ln

data class Hit(val url: String, val title: String, val score: Double, val snippet: String)

/** Google-style full-text search: BM25 ranking, "exact phrases", -excluded words, highlighted snippets. */
class SearchIndex(pages: List<Page>) {
    class Doc(val page: Page, val len: Int, val tf: Map<String, Int>, val titleSet: Set<String>, val lower: String)

    val docs: List<Doc>
    val df = HashMap<String, Int>()
    val avg: Double

    init {
        docs = pages.map { p ->
            val words = tokens(p.title + " " + p.text)
            val tf = HashMap<String, Int>()
            for (w in words) tf[w] = (tf[w] ?: 0) + 1
            Doc(p, words.size, tf, tokens(p.title).toSet(), (p.title + " " + p.text).lowercase())
        }
        for (d in docs) for (w in d.tf.keys) df[w] = (df[w] ?: 0) + 1
        avg = if (docs.isEmpty()) 1.0 else docs.sumOf { it.len }.toDouble() / docs.size
    }

    fun search(query: String, limit: Int = 10): List<Hit> {
        val q = parse(query)
        if (q.terms.isEmpty()) return emptyList()
        val n = docs.size; val k1 = 1.5; val b = 0.75
        val hits = ArrayList<Hit>()
        for (d in docs) {
            if (q.exclude.any { d.tf.containsKey(it) }) continue
            if (q.phrases.any { !d.lower.contains(it) }) continue
            var score = 0.0; var matched = 0
            for (t in q.terms.toSet()) {
                val f = d.tf[t] ?: continue
                matched++
                val dft = df[t] ?: 0
                val idf = ln(1 + (n - dft + 0.5) / (dft + 0.5))
                score += idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * d.len / avg))
                if (t in d.titleSet) score += idf
            }
            if (matched == 0) continue
            hits.add(Hit(d.page.url, d.page.title, Math.round(score * 1000) / 1000.0, snippet(d.page.text, q.terms)))
        }
        return hits.sortedByDescending { it.score }.take(limit)
    }

    private class Q(val phrases: List<String>, val exclude: List<String>, val terms: List<String>)

    private fun parse(query: String): Q {
        val phrases = ArrayList<String>(); val exclude = ArrayList<String>(); val terms = ArrayList<String>()
        val rest = Regex("\"([^\"]+)\"").replace(query) { phrases.add(it.groupValues[1].lowercase().trim()); " " }
        for (w in rest.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            if (w.startsWith("-") && w.length > 1) exclude.addAll(tokens(w.drop(1))) else terms.addAll(tokens(w))
        }
        for (p in phrases) terms.addAll(tokens(p))
        return Q(phrases, exclude, terms)
    }

    private fun snippet(text: String, terms: List<String>, n: Int = 200): String {
        val lower = text.lowercase()
        var at = -1
        for (t in terms) { val i = lower.indexOf(t); if (i >= 0 && (at < 0 || i < at)) at = i }
        val s = maxOf(0, (if (at < 0) 0 else at) - 60)
        // Mark matches with control characters first, then escape, so a term like "amp" can't corrupt "&amp;".
        var out = text.substring(s, minOf(text.length, s + n))
        for (t in terms.toSet()) out = Regex("(" + Regex.escape(t) + ")", RegexOption.IGNORE_CASE).replace(out, "\u0001$1\u0002")
        out = out.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\u0001", "<mark>").replace("\u0002", "</mark>")
        return (if (s > 0) "…" else "") + out + (if (s + n < text.length) "…" else "")
    }

    companion object {
        private val TOKEN = Regex("[\\p{L}\\p{N}]+")
        fun tokens(s: String): List<String> = TOKEN.findAll(s.lowercase()).map { it.value }.toList()

        fun findFiles(files: List<FileEntry>, types: String): List<FileEntry> {
            val want = types.lowercase().split(Regex("[,\\s]+")).map { it.removePrefix(".") }.filter { it.isNotEmpty() }.toSet()
            return files.filter { want.isEmpty() || it.ext in want }
        }
    }
}
