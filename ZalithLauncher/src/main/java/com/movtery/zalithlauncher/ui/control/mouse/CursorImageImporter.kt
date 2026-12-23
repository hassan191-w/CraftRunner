package com.movtery.zalithlauncher.ui.control.mouse

import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

private const val MAX_CURSOR_IMAGE_BYTES = 5 * 1024 * 1024
private const val MAX_CURSOR_PAGE_BYTES = 2 * 1024 * 1024

/**
 * Imports a cursor image from either a direct image URL or a webpage.
 * For webpages, Open Graph/Twitter image metadata is preferred, then the first image.
 */
suspend fun downloadCursorImageFromUrl(pageUrl: String, destination: File) = withContext(Dispatchers.IO) {
    val start = URL(pageUrl.trim())
    require(start.protocol == "https" || start.protocol == "http") { "Only HTTP and HTTPS links are supported." }
    validatePublicHost(start)

    val first = readUrl(start, MAX_CURSOR_IMAGE_BYTES)
    val imageUrl = if (first.contentType.startsWith("image/") || looksLikeImage(first.bytes)) {
        start
    } else {
        val html = first.bytes.toString(Charsets.UTF_8)
        val candidate = extractImageUrl(html)
            ?: throw IllegalArgumentException("This webpage does not expose a preview image. Paste a direct image URL instead.")
        URL(start, candidate).also { validatePublicHost(it) }
    }

    val imageResponse = readUrl(imageUrl, MAX_CURSOR_IMAGE_BYTES)
    require(imageResponse.contentType.startsWith("image/") || looksLikeImage(imageResponse.bytes)) {
        "The selected link did not return an image."
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(imageResponse.bytes, 0, imageResponse.bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The downloaded file is not a supported image." }
    require(bounds.outWidth <= 8192 && bounds.outHeight <= 8192) { "The cursor image dimensions are too large." }

    destination.parentFile?.mkdirs()
    val temporary = File(destination.parentFile, destination.name + ".download")
    temporary.writeBytes(imageResponse.bytes)
    if (destination.exists()) destination.delete()
    check(temporary.renameTo(destination)) { "Could not save the cursor image." }
}

private data class UrlResponse(val bytes: ByteArray, val contentType: String)

private fun readUrl(url: URL, limit: Int, redirectsLeft: Int = 5): UrlResponse {
    validatePublicHost(url)
    val connection = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 12_000
        readTimeout = 12_000
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "CraftRunner-CursorImporter/1.0")
        setRequestProperty("Accept", "image/*,text/html;q=0.9,*/*;q=0.5")
    }
    try {
        val status = connection.responseCode
        if (status in 300..399) {
            require(redirectsLeft > 0) { "The website redirected too many times." }
            val location = connection.getHeaderField("Location")
                ?: throw IllegalArgumentException("The website returned an invalid redirect.")
            val redirectedUrl = URL(url, location)
            validatePublicHost(redirectedUrl)
            return readUrl(redirectedUrl, limit, redirectsLeft - 1)
        }
        require(status in 200..299) { "The website returned HTTP $status." }
        val contentType = connection.contentType.orEmpty().substringBefore(';').lowercase()
        val stream = connection.inputStream
        val output = ByteArrayOutputStream()
        stream.use { input ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= limit) { "The downloaded content is too large." }
                output.write(buffer, 0, count)
            }
        }
        return UrlResponse(output.toByteArray(), contentType)
    } finally {
        connection.disconnect()
    }
}

private fun extractImageUrl(html: String): String? {
    val metaTags = Regex("(?is)<meta\\b[^>]*>").findAll(html).map { it.value }
    for (tag in metaTags) {
        val key = Regex("(?i)(?:property|name)\\s*=\\s*['\"]([^'\"]+)['\"]")
            .find(tag)?.groupValues?.get(1)?.lowercase()
        if (key == "og:image" || key == "twitter:image" || key == "twitter:image:src") {
            val value = Regex("(?i)content\\s*=\\s*['\"]([^'\"]+)['\"]")
                .find(tag)?.groupValues?.get(1)
            if (!value.isNullOrBlank()) return value.decodeHtmlAttribute()
        }
    }
    val imageTag = Regex("(?is)<img\\b[^>]*>").find(html)?.value ?: return null
    val source = Regex("(?i)(?:src|data-src)\\s*=\\s*['\"]([^'\"]+)['\"]")
        .find(imageTag)?.groupValues?.get(1)
    return source?.decodeHtmlAttribute()
}

private fun String.decodeHtmlAttribute(): String = replace("&amp;", "&")
    .replace("&#x2F;", "/", true)
    .replace("&quot;", "\"")

private fun looksLikeImage(bytes: ByteArray): Boolean =
    bytes.size >= 8 && (
        bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) ||
        bytes.copyOfRange(0, 3).contentEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())) ||
        bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "GIF8" ||
        bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF"
    )

private fun validatePublicHost(url: URL) {
    val host = url.host.lowercase()
    require(host.isNotBlank() && host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local") &&
        host != "::1" && !host.startsWith("fc") && !host.startsWith("fd") && !host.startsWith("fe80:")) {
        "Local network addresses are not supported."
    }
    val ipv4 = host.split(".").mapNotNull { it.toIntOrNull() }
    if (ipv4.size == 4) {
        val (a, b) = ipv4
        require(a != 10 && a != 127 && a != 0 && !(a == 169 && b == 254) &&
            !(a == 172 && b in 16..31) && !(a == 192 && b == 168)) {
            "Local network addresses are not supported."
        }
    }
    val uri = URI(url.toString())
    require(uri.userInfo == null) { "Links containing embedded credentials are not supported." }
}
