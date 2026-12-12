package com.man3ric.lyrical.data.lyrics

import com.man3ric.lyrical.domain.model.LyricsCandidate
import com.man3ric.lyrical.domain.model.LyricsResult
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Lyricsify scraping client.
 *
 * Strategy (confirmed in Phase 0 recon):
 *  1. Try the direct slug URL: /lyrics/{artist-slug}/{title-slug}
 *  2. Fall back to the search page: /search?q=...
 *  3. Extract the LRC text from the song page (inline <pre> / textarea).
 *
 * All requests carry the session cookie captured from the WebView login,
 * so we never need to automate a captcha-protected login POST.
 */
class LyricsifyClient(private val http: OkHttpClient) {

    companion object {
        const val BASE = "https://www.lyricsify.com"
    }

    /** Slugify for Lyricsify URLs: lowercase, spaces -> hyphens, strip punctuation. */
    fun slugify(input: String): String {
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "") // strip diacritics
        return normalized.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s-]"), "")
            .trim()
            .replace(Regex("\\s+"), "-")
            .replace(Regex("-+"), "-")
    }

    suspend fun search(artist: String?, title: String?): List<LyricsCandidate> {
        val results = mutableListOf<LyricsCandidate>()
        if (title.isNullOrBlank()) return results

        // 1) Direct slug attempt
        if (!artist.isNullOrBlank()) {
            val directUrl = "$BASE/lyrics/${slugify(artist)}/${slugify(title)}"
            val direct = fetchSongPage(directUrl, artist, title)
            if (direct != null) {
                results.add(direct)
                return results // exact hit — no need to search further
            }
        }

        // 2) Search page scrape
        val query = URLEncoder.encode(
            listOfNotNull(artist, title).joinToString(" "), "UTF-8"
        )
        val html = get("$BASE/search?q=$query") ?: return results
        val doc = Jsoup.parse(html)
        // Song links look like /lyrics/{artist}/{song}
        doc.select("a[href*=\"/lyrics/\"]").forEach { el ->
            val href = el.attr("href")
            val fullUrl = if (href.startsWith("http")) href else BASE + href
            val text = el.text().trim()
            if (text.isNotBlank()) {
                results.add(
                    LyricsCandidate(
                        title = text,
                        artist = artist ?: "",
                        url = fullUrl,
                        provider = "lyricsify",
                        confidence = scoreMatch(artist, title, text, artist)
                    )
                )
            }
        }
        return results.distinctBy { it.url }.sortedByDescending { it.confidence }
    }

    /** Fetch a song page and return a candidate if it looks like a real song page. */
    private fun fetchSongPage(url: String, artist: String?, title: String?): LyricsCandidate? {
        val html = get(url) ?: return null
        val doc = Jsoup.parse(html)
        // A real song page has an <h1> with the title and LRC content.
        val h1 = doc.selectFirst("h1")?.text() ?: return null
        if (h1.isBlank()) return null
        val lrc = extractLrc(doc) ?: return null
        if (lrc.isBlank()) return null
        return LyricsCandidate(
            title = h1,
            artist = artist ?: "",
            url = url,
            provider = "lyricsify",
            confidence = 0.99f // direct slug hit
        )
    }

    suspend fun download(candidate: LyricsCandidate): LyricsResult {
        val html = get(candidate.url)
            ?: throw IllegalStateException("Could not fetch song page (session expired? Log in again.)")
        val doc = Jsoup.parse(html)
        val lrc = extractLrc(doc)
            ?: throw IllegalStateException("No LRC content found on page — site layout may have changed.")
        val title = doc.selectFirst("h1")?.text() ?: candidate.title
        return LyricsResult(
            lrcContent = lrc,
            title = title,
            artist = candidate.artist,
            provider = candidate.provider
        )
    }

    /** LRC text lives in a <pre>, <textarea>, or element with class containing "lrc"/"lyrics". */
    private fun extractLrc(doc: org.jsoup.nodes.Document): String? {
        doc.selectFirst("pre")?.text()?.takeIf { it.contains("[") }?.let { return it }
        doc.selectFirst("textarea")?.text()?.takeIf { it.contains("[") }?.let { return it }
        doc.select("[class*=lrc], [class*=lyrics]").forEach { el ->
            val t = el.text()
            if (t.contains("[00:") || t.contains("[0:")) return t
        }
        return null
    }

    private fun get(url: String): String? {
        return try {
            val request = Request.Builder().url(url).get().build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Simple token-overlap similarity score 0..1. */
    fun scoreMatch(
        queryArtist: String?, queryTitle: String?,
        candTitle: String, candArtist: String?
    ): Float {
        val q = tokenize("$queryArtist $queryTitle")
        val c = tokenize("$candTitle $candArtist")
        if (q.isEmpty() || c.isEmpty()) return 0f
        val overlap = q.intersect(c).size.toFloat()
        return (overlap / maxOf(q.size, c.size)).coerceIn(0f, 1f)
    }

    private fun tokenize(s: String?): Set<String> {
        if (s.isNullOrBlank()) return emptySet()
        return s.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length > 1 }
            .toSet()
    }
}
