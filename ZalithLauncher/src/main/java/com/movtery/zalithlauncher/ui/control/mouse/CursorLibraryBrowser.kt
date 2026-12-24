package com.movtery.zalithlauncher.ui.control.mouse

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import com.movtery.zalithlauncher.ui.base.FullScreenAppCompatActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

private const val CURSOR_PAGE_SIZE = 12
private const val MAX_ZIP_BYTES = 30 * 1024 * 1024
private const val MAX_ENTRY_BYTES = 5 * 1024 * 1024
private const val MAX_TOTAL_BYTES = 50 * 1024 * 1024
private const val CURSOR_IO_BUFFER_BYTES = 64 * 1024

private data class CursorSetItem(
    val title: String,
    val slug: String,
    val author: String,
    val previewUrl: String,
    val downloadUrl: String,
    val sourceUrl: String
)

@Composable
fun CursorLibraryBrowserDialog(onDismiss: () -> Unit, onInstalled: (String) -> Unit) {
    val activity = LocalActivity.current as? FullScreenAppCompatActivity
    DisposableEffect(activity) {
        activity?.setSystemBarsVisibleForOverlay(true)
        onDispose { activity?.setSystemBarsVisibleForOverlay(false) }
    }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<CursorSetItem>>(emptyList()) }
    var page by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun loadPage(target: Int) {
        loading = true
        error = null
        try {
            items = withContext(Dispatchers.IO) { fetchCursorSets(target, submittedQuery) }
            page = target
        } catch (t: Throwable) {
            error = t.message ?: "Could not load the cursor library."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadPage(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text("Community Cursor Gallery", style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Browse curated cursor packs, preview them, and install supported pointer roles. Animated source cursors are currently applied as a static first frame.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search cursor packs") },
                    trailingIcon = { TextButton(enabled = !loading, onClick = { submittedQuery = query.trim(); scope.launch { loadPage(0) } }) { Text("Search") } }
                )
                Spacer(Modifier.height(8.dp))
                if (loading) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) { CircularProgressIndicator() }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(items, key = { it.slug }) { item ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                if (item.previewUrl != null) {
                                    val preview by produceState<Bitmap?>(initialValue = null, item.previewUrl) {
                                        value = withContext(Dispatchers.IO) {
                                            runCatching {
                                                val bytes = readBytes(URL(item.previewUrl), 2 * 1024 * 1024)
                                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                            }.getOrNull()
                                        }
                                    }
                                    preview?.let { bitmap ->
                                        Image(bitmap = bitmap.asImageBitmap(), contentDescription = "Cursor preview", modifier = Modifier.fillMaxWidth().height(104.dp), contentScale = ContentScale.Fit)
                                    }
                                }
                                if (item.author.isNotBlank()) Text("by " + item.author)
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    enabled = downloading == null,
                                    onClick = {
                                        scope.launch {
                                            downloading = item.slug
                                            error = null
                                            try {
                                                val count = withContext(Dispatchers.IO) { downloadAndInstallCursorSet(item) }
                                                onInstalled("Installed $count cursor images from ${item.title}.")
                                            } catch (t: Throwable) {
                                                error = t.message ?: "Could not install this cursor set."
                                            } finally {
                                                downloading = null
                                            }
                                        }
                                    }
                                ) {
                                    if (downloading == item.slug) CircularProgressIndicator(Modifier.size(18.dp))
                                    else Text("Download and apply")
                                }
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    TextButton(enabled = !loading && page > 0, onClick = { scope.launch { loadPage(page - 1) } }) { Text("Previous") }
                    Text("Page ${page + 1}")
                    TextButton(enabled = !loading, onClick = { scope.launch { loadPage(page + 1) } }) { Text("Next") }
                }
            }
        }
    }
}

private fun fetchCursorSets(page: Int, search: String = ""): List<CursorSetItem> {
    // Curated GitHub releases replace the old scraped download page.
    // Each entry has a direct ZIP asset and a real preview image.
    val catalog = listOf(
        CursorSetItem(
            title = "Material Bibata Dark",
            slug = "bibata-material-dark",
            author = "Material Bibata",
            previewUrl = "https://raw.githubusercontent.com/SakibShahariar/material-bibata-cursor/master/docs/baselines/Peach/left_ptr/reference-256.png",
            downloadUrl = "https://github.com/SakibShahariar/material-bibata-cursor/releases/download/v1.6.0/bibata-material-dark-v1.6.0-win.zip",
            sourceUrl = "https://github.com/SakibShahariar/material-bibata-cursor"
        ),
        CursorSetItem(
            title = "Material Bibata Light",
            slug = "bibata-material-light",
            author = "Material Bibata",
            previewUrl = "https://raw.githubusercontent.com/SakibShahariar/material-bibata-cursor/master/docs/baselines/Peach-Light/left_ptr/reference-256.png",
            downloadUrl = "https://github.com/SakibShahariar/material-bibata-cursor/releases/download/v1.6.0/bibata-material-light-v1.6.0-win.zip",
            sourceUrl = "https://github.com/SakibShahariar/material-bibata-cursor"
        ),
        CursorSetItem(
            title = "Material Dark Cursors",
            slug = "material-dark-cursors",
            author = "WoodPig4869",
            previewUrl = "https://raw.githubusercontent.com/WoodPig4869/material-dark-cursors/main/preview.png",
            downloadUrl = "https://github.com/WoodPig4869/material-dark-cursors/archive/refs/heads/main.zip",
            sourceUrl = "https://github.com/WoodPig4869/material-dark-cursors"
        ),
        CursorSetItem(
            title = "Sleepy Calico Cursor Set",
            slug = "nemunemu-calico-cursor",
            author = "Sunwood-ai-labs",
            previewUrl = "https://raw.githubusercontent.com/Sunwood-ai-labs/nemunemu-calico-cursor/main/assets/preview/hotspot-guide.png",
            downloadUrl = "https://github.com/Sunwood-ai-labs/nemunemu-calico-cursor/releases/download/v3.0.0/nemunemu-calico-cursor-v3.0.0.zip",
            sourceUrl = "https://github.com/Sunwood-ai-labs/nemunemu-calico-cursor"
        )
    )
    val filtered = catalog.filter {
        search.isBlank() || it.title.contains(search.trim(), ignoreCase = true) ||
            it.author.contains(search.trim(), ignoreCase = true)
    }
    val start = (page * CURSOR_PAGE_SIZE).coerceAtMost(filtered.size)
    return filtered.drop(start).take(CURSOR_PAGE_SIZE)
}

private fun isBlockedCursorTitle(title: String): Boolean {
    val blockedTerms = listOf("gun", "rifle", "pistol", "weapon", "knife", "bomb", "grenade", "ammo", "war", "wwii", "warbird", "battle", "sword", "axe", "blade", "military", "sniper")
    val normalized = title.lowercase()
    return blockedTerms.any { Regex("(^|[^a-z])${Regex.escape(it)}([^a-z]|$)").containsMatchIn(normalized) }
}

private fun downloadAndInstallCursorSet(item: CursorSetItem): Int {
    val zipBytes = readBytes(URL(item.downloadUrl), MAX_ZIP_BYTES)
    val extracted = linkedMapOf<String, Bitmap>()
    val unclassified = mutableListOf<Bitmap>()
    var total = 0
    var entryCount = 0
    ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            entryCount++
            require(entryCount <= 4096) { "This cursor pack contains too many files." }
            if (!entry.isDirectory && (entry.name.endsWith(".cur", true) || entry.name.endsWith(".ani", true))) {
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(CURSOR_IO_BUFFER_BYTES)
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= MAX_TOTAL_BYTES && output.size() + n <= MAX_ENTRY_BYTES) { "This cursor pack is too large." }
                    output.write(buffer, 0, n)
                }
                val entryBytes = output.toByteArray()
                val decoded = if (entry.name.endsWith(".ani", true)) decodeAniFirstFrame(entryBytes) else decodeCur(entryBytes)
                if (decoded != null) {
                    val role = cursorRole(entry.name)
                    if (role != null && !extracted.containsKey(role)) extracted[role] = decoded
                    else if (role == null) unclassified += decoded
                    else decoded.recycle()
                }
            }
            zip.closeEntry()
        }
    }
    // Retain cursor images with custom filenames and assign them to unused slots.
    val fallbackRoles = listOf("arrow", "hand", "ibeam", "crosshair", "resize_ns", "resize_ew", "resize_all", "not_allowed")
    for (role in fallbackRoles) {
        if (unclassified.isEmpty()) break
        if (!extracted.containsKey(role)) extracted[role] = unclassified.removeAt(0)
    }
    unclassified.forEach { it.recycle() }
    require(extracted.isNotEmpty()) { "The downloaded set has no compatible cursor images." }
    val destinations = mapOf(
        "arrow" to arrowPointerFile, "hand" to linkPointerFile, "ibeam" to iBeamPointerFile,
        "crosshair" to crossHairPointerFile, "resize_ns" to resizeNSPointerFile,
        "resize_ew" to resizeEWPointerFile, "resize_all" to resizeAllPointerFile,
        "not_allowed" to notAllowedPointerFile
    )
    var installed = 0
    extracted.forEach { (role, bitmap) ->
        val target = destinations[role] ?: return@forEach
        target.parentFile?.mkdirs()
        val saved = target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        require(saved && target.isFile && target.length() > 0L) {
            "Could not save the ${role} cursor."
        }
        installed++
    }
    File(arrowPointerFile.parentFile, "cursor-${item.slug}.source.txt").writeText(
        "Source: ${item.sourceUrl}\nPack: ${item.title}\n"
    )
    require(installed > 0) { "No supported cursor roles were found in this pack." }
    return installed
}

private fun cursorRole(name: String): String? {
    // RealWorld packs use Windows role names (Normal, Help, Working, Vertical,
    // Diagonal 1, Unavaliable, etc.), while Linux packs use Xcursor names.
    val n = name.substringAfterLast('/').substringBeforeLast('.')
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
    return when {
        listOf("left_ptr", "arrow", "normal", "default", "pointer", "normal_select", "alternate", "working", "progress").any { n.contains(it) } -> "arrow"
        listOf("hand", "link", "pointing", "hyperlink", "link_select", "person_select", "help_select", "help", "handwriting").any { n.contains(it) } -> "hand"
        listOf("ibeam", "i_beam", "xterm", "text", "text_select").any { n.contains(it) } -> "ibeam"
        listOf("crosshair", "precision", "tcross", "aim", "cross").any { n.contains(it) } -> "crosshair"
        listOf("resize_ns", "size_ns", "sb_v_double_arrow", "updown", "top_side", "bottom_side", "vertical", "vertical_resize", "vert", "dgn1").any { n.contains(it) } -> "resize_ns"
        listOf("resize_ew", "size_we", "sb_h_double_arrow", "leftright", "left_side", "right_side", "horizontal", "horizontal_resize", "horz", "dgn2").any { n.contains(it) } -> "resize_ew"
        listOf("resize_all", "size_all", "move", "fleur", "all_scroll", "move_cursor", "diagonal").any { n.contains(it) } -> "resize_all"
        listOf("not_allowed", "no_drop", "crossed_circle", "forbidden", "dnd_none", "unavailable", "unavaliable").any { n.contains(it) } -> "not_allowed"
        else -> null
    }
}


/** ANI is a RIFF container with embedded CUR frames. Install its first frame. */
private fun decodeAniFirstFrame(bytes: ByteArray): Bitmap? {
    if (bytes.size < 16 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
        String(bytes, 8, 4, Charsets.US_ASCII) != "ACON") return null
    for (i in 12 until bytes.size - 8) {
        if (String(bytes, i, 4, Charsets.US_ASCII) != "icon") continue
        val size = ByteBuffer.wrap(bytes, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (size in 22..MAX_ENTRY_BYTES && i.toLong() + 8L + size <= bytes.size) {
            val frame = bytes.copyOfRange(i + 8, i + 8 + size)
            // ANI frame chunks may contain either CUR (type 2) or ICO (type 1)
            // image directories. Convert ICO's directory type to CUR; the
            // renderer does not use the hotspot metadata.
            decodeCur(frame)?.let { return it }
            if (frame.size >= 6 && frame[0] == 0.toByte() && frame[1] == 0.toByte() &&
                frame[2] == 1.toByte() && frame[3] == 0.toByte()) {
                frame[2] = 2
                frame[3] = 0
                decodeCur(frame)?.let { return it }
            }
        }
    }
    return null
}

private fun decodeCur(bytes: ByteArray): Bitmap? {
    if (bytes.size < 22) return null
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    if (b.getShort(0).toInt() != 0 || b.getShort(2).toInt() != 2) return null
    val count = b.getShort(4).toInt() and 0xffff
    var offset = -1
    var size = 0
    for (i in 0 until count) {
        val e = 6 + i * 16
        if (e + 16 > bytes.size) continue
        val candidateSize = b.getInt(e + 8)
        val candidateOffset = b.getInt(e + 12)
        if (candidateSize > size && candidateOffset >= 0 && candidateSize > 0 && candidateOffset.toLong() + candidateSize <= bytes.size) {
            offset = candidateOffset
            size = candidateSize
        }
    }
    if (offset < 0) return null
    val png = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    if (size >= 8 && bytes.copyOfRange(offset, offset + 8).contentEquals(png)) return BitmapFactory.decodeByteArray(bytes, offset, size)
    if (size < 40) return null
    val header = b.getInt(offset)
    val width = b.getInt(offset + 4)
    val doubledHeight = b.getInt(offset + 8)
    val bits = b.getShort(offset + 14).toInt() and 0xffff
    val compression = b.getInt(offset + 16)
    if (header < 40 || width <= 0 || doubledHeight == 0 || bits !in listOf(24, 32) || compression != 0) return null
    val height = kotlin.math.abs(doubledHeight) / 2
    if (height <= 0 || width > 1024 || height > 1024) return null
    val rowBytes = ((width * bits + 31) / 32) * 4
    val xorBytes = rowBytes.toLong() * height
    if (offset.toLong() + header + xorBytes > offset.toLong() + size) return null
    val dib = bytes.copyOfRange(offset, offset + header + xorBytes.toInt())
    ByteBuffer.wrap(dib).order(ByteOrder.LITTLE_ENDIAN).putInt(8, if (doubledHeight < 0) -height else height)
    val bmp = ByteBuffer.allocate(14 + dib.size).order(ByteOrder.LITTLE_ENDIAN)
    bmp.put(0x42.toByte()).put(0x4d.toByte())
    bmp.putInt(14 + dib.size).putInt(0).putInt(14 + header).put(dib)
    return BitmapFactory.decodeByteArray(bmp.array(), 0, bmp.capacity())
}

private fun readText(url: URL): String = readBytes(url, 3 * 1024 * 1024).toString(Charsets.UTF_8)

private fun readBytes(url: URL, maxBytes: Int, redirectsLeft: Int = 4): ByteArray {
    val allowedHosts = setOf(
        "github.com",
        "raw.githubusercontent.com",
        "codeload.github.com",
        "release-assets.githubusercontent.com",
        "objects.githubusercontent.com"
    )
    require(url.protocol == "https" && url.host.lowercase() in allowedHosts) {
        "Only trusted GitHub cursor sources are allowed."
    }
    val connection = (url.openConnection() as HttpURLConnection).apply {
        connectTimeout = 15000
        readTimeout = 20000
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "CraftRunner-CursorLibrary/1.0")
    }
    try {
        val status = connection.responseCode
        if (status in 300..399) {
            require(redirectsLeft > 0) { "The cursor library redirected too many times." }
            val location = connection.getHeaderField("Location") ?: error("Invalid redirect.")
            val next = URL(url, location)
            require(next.protocol == "https" && next.host.lowercase() in allowedHosts) {
                "The GitHub cursor download redirected to an untrusted host."
            }
            return readBytes(next, maxBytes, redirectsLeft - 1)
        }
        require(status in 200..299) { "The GitHub cursor source returned HTTP $status." }
        val out = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(CURSOR_IO_BUFFER_BYTES)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= maxBytes) { "The download exceeds the size limit." }
                out.write(buffer, 0, n)
            }
        }
        return out.toByteArray()
    } finally {
        connection.disconnect()
    }
}

private fun String.decodeHtml(): String = replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")


/**
 * Imports a cursor image from a direct HTTPS image URL or a webpage exposing
 * an Open Graph / Twitter preview image.
 */
fun downloadCursorImageFromUrl(urlText: String, target: File) {
    val supplied = URL(urlText.trim())
    require(supplied.protocol.equals("https", true)) { "Only HTTPS cursor sources are supported." }
    val (pageBytes, contentType, finalUrl) = readExternalCursorSource(supplied)
    val imageBytes = if (contentType.contains("text/html", true) || looksLikeHtml(pageBytes)) {
        val html = pageBytes.toString(Charsets.UTF_8)
        val metaTags = Regex("(?is)<meta\\b[^>]*>").findAll(html).map { it.value }
        val imageRef = metaTags.firstNotNullOfOrNull { tag ->
            val property = Regex("(?i)(?:property|name)\\s*=\\s*['\\\"]([^'\\\"]+)['\\\"]").find(tag)?.groupValues?.get(1)
            if (property.equals("og:image", true) || property.equals("twitter:image", true)) {
                Regex("(?i)content\\s*=\\s*['\\\"]([^'\\\"]+)['\\\"]").find(tag)?.groupValues?.get(1)
            } else null
        } ?: error("This webpage does not provide a supported preview image.")
        val imageUrl = URL(finalUrl, imageRef)
        require(imageUrl.protocol.equals("https", true)) { "The preview image must use HTTPS." }
        readExternalCursorSource(imageUrl).first
    } else pageBytes

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The selected URL did not return a valid image." }
    require(bounds.outWidth <= 8192 && bounds.outHeight <= 8192) { "The cursor image dimensions are too large." }
    val sample = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 2048)
    val bitmap = BitmapFactory.decodeByteArray(
        imageBytes, 0, imageBytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    ) ?: error("Could not decode the cursor image.")
    try {
        target.parentFile?.mkdirs()
        target.outputStream().use { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "Could not save the cursor image." }
        }
    } finally {
        bitmap.recycle()
    }
}

private fun looksLikeHtml(bytes: ByteArray): Boolean {
    val prefix = bytes.take(256).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase()
    return prefix.startsWith("<!doctype html") || prefix.startsWith("<html") || prefix.startsWith("<head")
}

private fun readExternalCursorSource(
    initialUrl: URL,
    redirectsLeft: Int = 4
): Triple<ByteArray, String, URL> {
    require(initialUrl.protocol.equals("https", true)) { "Only HTTPS cursor sources are supported." }
    val host = initialUrl.host.lowercase()
    require(host.contains(".") && host != "localhost" && !host.endsWith(".local") &&
        !host.startsWith("127.") && !host.startsWith("10.") && !host.startsWith("192.168.") &&
        !host.startsWith("169.254.") && !host.startsWith("[::1]")) {
        "Local or private network addresses are not allowed."
    }
    val connection = (initialUrl.openConnection() as HttpURLConnection).apply {
        connectTimeout = 12000
        readTimeout = 15000
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "CraftRunner-CursorImporter/1.0")
    }
    try {
        val status = connection.responseCode
        if (status in 300..399) {
            require(redirectsLeft > 0) { "The cursor source redirected too many times." }
            val location = connection.getHeaderField("Location") ?: error("Invalid redirect.")
            val next = URL(initialUrl, location)
            require(next.protocol.equals("https", true)) { "Redirects must use HTTPS." }
            return readExternalCursorSource(next, redirectsLeft - 1)
        }
        require(status in 200..299) { "The cursor source returned HTTP $status." }
        val output = ByteArrayOutputStream()
        connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= 8 * 1024 * 1024) { "The cursor image or webpage is too large." }
                output.write(buffer, 0, count)
            }
        }
        return Triple(output.toByteArray(), connection.contentType.orEmpty(), initialUrl)
    } finally {
        connection.disconnect()
    }
}
