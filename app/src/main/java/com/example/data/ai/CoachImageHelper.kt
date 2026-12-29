package com.example.data.ai

import com.example.ui.WebSourceLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Extracts safe HTTPS image URLs from AI replies and grounded Google Search pages
 * (via og:image / twitter:image meta tags) so the AI Coach can render real photos inline.
 */
object CoachImageHelper {
    private const val MAX_IMAGES = 3
    private const val MAX_HTML_BYTES = 262_144 // 256 KB cap
    private const val CONNECT_TIMEOUT_MS = 3_500
    private const val READ_TIMEOUT_MS = 4_000

    private val DIRECT_IMAGE_URL_REGEX = Regex(
        """https://[^\s"'<>)\]]+\.(?:jpg|jpeg|png|webp)(?:\?[^\s"'<>)\]]*)?""",
        RegexOption.IGNORE_CASE
    )
    private val OG_IMAGE_REGEX = Regex(
        """<meta[^>]+(?:property|name)=["'](?:og:image|og:image:secure_url|twitter:image)["'][^>]+content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val OG_IMAGE_REVERSED_REGEX = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["'](?:og:image|og:image:secure_url|twitter:image)["']""",
        RegexOption.IGNORE_CASE
    )

    fun isSafeHttpsUrl(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        if (clean.length > 600) return false
        val uri = runCatching { URL(clean) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        if (host.isBlank() || host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            return false
        }
        // Block raw private/loopback IP literals
        if (host.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$""")) || host.contains(":")) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress) {
                return false
            }
        }
        return true
    }

    fun extractDirectImageUrlsFromText(text: String): List<String> {
        return DIRECT_IMAGE_URL_REGEX.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ':') }
            .filter { isSafeHttpsUrl(it) && !looksLikeTrackingOrIcon(it) }
            .distinct()
            .take(MAX_IMAGES)
            .toList()
    }

    fun extractMetaImageUrl(html: String, basePageUrl: String? = null): String? {
        val raw = OG_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: OG_IMAGE_REVERSED_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: return null
        val decoded = raw
            .replace("&amp;", "&")
            .trim()
        val resolved = when {
            decoded.startsWith("https://", ignoreCase = true) -> decoded
            decoded.startsWith("//") -> "https:$decoded"
            decoded.startsWith("/") && !basePageUrl.isNullOrBlank() -> {
                runCatching {
                    val base = URL(basePageUrl)
                    "https://${base.host}$decoded"
                }.getOrNull() ?: return null
            }
            else -> return null
        }
        return if (isSafeHttpsUrl(resolved) && !looksLikeTrackingOrIcon(resolved)) resolved else null
    }

    private fun looksLikeTrackingOrIcon(url: String): Boolean {
        val lower = url.lowercase()
        return "favicon" in lower || "sprite" in lower || "pixel" in lower ||
            "1x1" in lower || "analytics" in lower || "doubleclick" in lower ||
            "logo-small" in lower || lower.endsWith(".svg")
    }

    suspend fun resolveVisibleImages(
        replyText: String,
        sources: List<WebSourceLink>
    ): List<String> = withContext(Dispatchers.IO) {
        val found = linkedSetOf<String>()
        found.addAll(extractDirectImageUrlsFromText(replyText))

        if (found.size < MAX_IMAGES && sources.isNotEmpty()) {
            for (src in sources.take(4)) {
                if (found.size >= MAX_IMAGES) break
                val pageUrl = src.url.trim()
                if (!isSafeHttpsUrl(pageUrl)) continue
                if ("google.com/search" in pageUrl.lowercase()) continue
                val metaImg = fetchOgImageUrl(pageUrl)
                if (metaImg != null) {
                    found.add(metaImg)
                }
            }
        }
        found.take(MAX_IMAGES)
    }

    private fun fetchOgImageUrl(pageUrl: String): String? {
        var conn: HttpURLConnection? = null
        return runCatching {
            val url = URL(pageUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "FullMarkStudyApp/1.0")
                setRequestProperty("Accept", "text/html")
            }
            val code = conn!!.responseCode
            if (code !in 200..299) return@runCatching null
            val contentType = conn!!.contentType?.lowercase().orEmpty()
            if (contentType.isNotBlank() && "image/" in contentType) {
                return@runCatching if (isSafeHttpsUrl(pageUrl)) pageUrl else null
            }
            if ("html" !in contentType && contentType.isNotBlank()) return@runCatching null

            val buffer = ByteArray(MAX_HTML_BYTES)
            var total = 0
            BufferedInputStream(conn!!.inputStream).use { input ->
                while (total < MAX_HTML_BYTES) {
                    val read = input.read(buffer, total, MAX_HTML_BYTES - total)
                    if (read <= 0) break
                    total += read
                    val soFar = String(buffer, 0, total, Charsets.UTF_8)
                    if ("</head>" in soFar.lowercase()) {
                        return@runCatching extractMetaImageUrl(soFar, pageUrl)
                    }
                }
            }
            val html = String(buffer, 0, total, Charsets.UTF_8)
            extractMetaImageUrl(html, pageUrl)
        }.getOrNull().also {
            runCatching { conn?.disconnect() }
        }
    }

    fun toJson(urls: List<String>): String? {
        val safe = urls.filter { isSafeHttpsUrl(it) }.distinct().take(MAX_IMAGES)
        if (safe.isEmpty()) return null
        return JSONArray().apply { safe.forEach { put(it) } }.toString()
    }

    fun fromJson(raw: String?): List<String> {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return emptyList()
        return runCatching {
            val arr = JSONArray(clean)
            buildList {
                for (i in 0 until arr.length()) {
                    val u = arr.optString(i).trim()
                    if (isSafeHttpsUrl(u)) add(u)
                }
            }.distinct().take(MAX_IMAGES)
        }.getOrDefault(emptyList())
    }
}
