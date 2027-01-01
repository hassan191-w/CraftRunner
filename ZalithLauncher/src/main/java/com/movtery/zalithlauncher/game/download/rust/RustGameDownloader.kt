package com.movtery.zalithlauncher.game.download.rust

import android.content.Context
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.account.isMicrosoftAccount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * CraftRunner's own Mojang downloader for the two Horizon Rust builds.
 * It deliberately does not use Starling's account or download implementation.
 */
object RustGameDownloader {
    private const val MANIFEST_URL =
        "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    private const val ASSET_BASE = "https://resources.download.minecraft.net/"
    private const val USER_AGENT = "CraftRunner-Rust/1.0"

    private data class Pins(
        val version: String,
        val clientSha1: String,
        val serverSha1: String,
        val manifestSha1: Set<String>,
        val assetIndexSha1: Set<String>
    )

    private data class Item(
        val url: String,
        val file: File,
        val sha1: String,
        val size: Long,
        val label: String
    )

    private val pins = mapOf(
        "26.4.1" to Pins(
            "26.4.1",
            "c51ee711a01fe08367403248f57ab6be85b372ac",
            "20079a472e74225dc17f924ae69eb7710b372f58",
            setOf("2e78ccd27d8b41f8450ba452a9d47689ee544578"),
            setOf("0ce67b61b37acccf33b9851b92095c2b8343f9a9")
        ),
        "26.3" to Pins(
            "26.3",
            "e877b6a07acd633fb3bb475002175cec036e7b87",
            "33680f5f2ac32864d6d7cf5e56a705fdb3e05f4c",
            setOf(
                "11f1aefe473eefba0af62e3286c33b692807b2eb",
                "4fe1aa1ef8da1cb95c5bad1fb98890ca56dd8ca3",
                "702fe59163c6ee6578607daa85811d9bc9c7cc40",
                "61fff1316bd50312624a858bbb5eb18fa45208ed",
                "5df1795e16eea19d75b923d66ecca9ce183353c5",
                "80608ff6753705b6a82e2cb86a5937d4d233abd4",
                "9f67e10ed013deeaad20ac3c800652765d493408",
                "969f7ab0ce024e8dcf95372971bcf291b34ed9f7",
                "ead839cbccf0ddf013c3f935f2840080b5cb0d26",
                "5f217ef4e6d440e2049d5d91ffcb09ade0da79c0"
            ),
            setOf(
                "abfaa525f923f807df8b4e4d29c1b5e3a104adbe",
                "1e4e4a68dece1c0f51b8f93b45da8fe8da51bcd3",
                "0c8f43b28f837869c1e54a6aeb22c396a1548946",
                "917ff6d74b9f635c46bac0d28857206bbcc1ffe4",
                "331e5c80937c9cd79647ab34bdc1cbb5ef09f456",
                "e99f9973047785b5a9d52eaf72020b97545053c9",
                "4e950fe41d8ad13e66bde63f476afdbe0cb19f94",
                "f3df28b441565ca4e5deb9cda856d90df62e1433",
                "afea8bb2aeb664d53f219ae248248a264afa27c8"
            )
        )
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun dataRoot(context: Context, version: String) =
        File(context.filesDir, "launcher-$version")

    fun isDownloaded(context: Context, version: String): Boolean {
        val spec = pins[version] ?: return false
        val root = dataRoot(context, spec.version)
        val game = File(root, "minecraft")
        val versionDir = File(game, "versions/${spec.version}")
        return File(root, ".rust-download-complete").isFile &&
            File(versionDir, "${spec.version}.json").isFile &&
            File(versionDir, "${spec.version}.jar").isFile &&
            File(root, "server-jars/${spec.version}.jar").isFile
    }

    suspend fun download(
        context: Context,
        version: String,
        onProgress: (Float, String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val spec = pins[version] ?: error("Unsupported Rust version: $version")
        val current = AccountsManager.currentAccountFlow.value
        require(current?.isMicrosoftAccount() == true) {
            "Sign in with the Microsoft account that owns Minecraft: Java Edition before downloading."
        }

        suspend fun report(value: Float, message: String) {
            withContext(Dispatchers.Main) { onProgress(value, message) }
        }

        val root = dataRoot(context, version)
        val game = File(root, "minecraft")
        val versions = File(game, "versions/${spec.version}")
        val libraries = File(game, "libraries")
        val assets = File(game, "assets")
        val assetIndexes = File(assets, "indexes")
        val objects = File(assets, "objects")
        val serverDir = File(root, "server-jars")
        listOf(versions, libraries, assetIndexes, objects, serverDir).forEach { it.mkdirs() }

        report(0f, "Reading Mojang's official version manifest…")
        val manifest = JSONObject(String(fetchBytes(MANIFEST_URL), Charsets.UTF_8))
        val versionsArray = manifest.getJSONArray("versions")
        val versionEntry = (0 until versionsArray.length())
            .asSequence()
            .map { versionsArray.getJSONObject(it) }
            .firstOrNull { it.optString("id") == spec.version }
            ?: error("Minecraft ${spec.version} is not listed in Mojang's official manifest.")

        val versionJsonUrl = versionEntry.getString("url")
        val versionJsonBytes = fetchBytes(versionJsonUrl)
        val versionJsonSha = sha1(versionJsonBytes)
        require(versionJsonSha in spec.manifestSha1 &&
            versionEntry.optString("sha1").equals(versionJsonSha, true)
        ) {
            "Mojang's ${spec.version} metadata checksum changed. Refusing an unverified version."
        }
        writeVerifiedBytes(File(versions, "${spec.version}.json"), versionJsonBytes)

        val versionJson = JSONObject(String(versionJsonBytes, Charsets.UTF_8))
        val downloads = versionJson.getJSONObject("downloads")
        val clientInfo = downloads.getJSONObject("client")
        val serverInfo = downloads.getJSONObject("server")
        require(clientInfo.getString("sha1").equals(spec.clientSha1, true)) {
            "The official client checksum for ${spec.version} does not match Horizon's pinned build."
        }
        require(serverInfo.getString("sha1").equals(spec.serverSha1, true)) {
            "The official server checksum for ${spec.version} does not match Horizon's pinned build."
        }

        val clientFile = File(versions, "${spec.version}.jar")
        val serverFile = File(serverDir, "${spec.version}.jar")
        val tasks = mutableListOf(
            Item(clientInfo.getString("url"), clientFile, spec.clientSha1, clientInfo.optLong("size"), "Minecraft client"),
            Item(serverInfo.getString("url"), serverFile, spec.serverSha1, serverInfo.optLong("size"), "Minecraft server")
        )

        val assetIndexInfo = versionJson.getJSONObject("assetIndex")
        val assetIndexBytes = fetchBytes(assetIndexInfo.getString("url"))
        val assetIndexSha = sha1(assetIndexBytes)
        require(assetIndexSha in spec.assetIndexSha1 &&
            assetIndexInfo.optString("sha1").equals(assetIndexSha, true)
        ) {
            "The asset index for ${spec.version} is not one of Horizon's accepted official indexes."
        }
        writeVerifiedBytes(
            File(assetIndexes, "${assetIndexInfo.getString("id")}.json"),
            assetIndexBytes
        )
        val assetIndex = JSONObject(String(assetIndexBytes, Charsets.UTF_8))
        val assetObjects = assetIndex.getJSONObject("objects")
        val objectKeys = assetObjects.keys()
        while (objectKeys.hasNext()) {
            val name = objectKeys.next()
            val item = assetObjects.getJSONObject(name)
            val hash = item.getString("hash").lowercase(Locale.ROOT)
            tasks += Item(
                "$ASSET_BASE${hash.substring(0, 2)}/$hash",
                File(objects, "${hash.substring(0, 2)}/$hash"),
                hash,
                item.optLong("size"),
                "Asset: $name"
            )
        }

        val libraryArray = versionJson.optJSONArray("libraries")
        if (libraryArray != null) {
            for (i in 0 until libraryArray.length()) {
                val library = libraryArray.getJSONObject(i)
                if (!isAllowedOnLinux(library)) continue
                val libraryDownloads = library.optJSONObject("downloads")

                val artifact = libraryDownloads?.optJSONObject("artifact")
                if (artifact != null) {
                    val path = artifact.optString("path")
                    val url = artifact.optString("url")
                    val hash = artifact.optString("sha1")
                    if (isSafeRelativePath(path) && url.isNotBlank() && hash.isNotBlank()) {
                        tasks += Item(
                            url,
                            File(libraries, path),
                            hash,
                            artifact.optLong("size"),
                            "Library: ${library.optString("name")}"
                        )
                    }
                }

                val nativeKey = library.optJSONObject("natives")
                    ?.optString("linux")
                    ?.replace(36.toChar() + "{arch}", "64")
                val nativeArtifact = nativeKey
                    ?.let { libraryDownloads?.optJSONObject("classifiers")?.optJSONObject(it) }
                if (nativeArtifact != null) {
                    val nativePath = nativeArtifact.optString("path")
                    val nativeUrl = nativeArtifact.optString("url")
                    val nativeHash = nativeArtifact.optString("sha1")
                    if (isSafeRelativePath(nativePath) && nativeUrl.isNotBlank() && nativeHash.isNotBlank()) {
                        tasks += Item(
                            nativeUrl,
                            File(libraries, nativePath),
                            nativeHash,
                            nativeArtifact.optLong("size"),
                            "Native library: ${library.optString("name")}"
                        )
                    }
                }
            }
        }

        val loggingFile = versionJson.optJSONObject("logging")
            ?.optJSONObject("client")
            ?.optJSONObject("file")
        if (loggingFile != null) {
            val id = loggingFile.optString("id")
            val url = loggingFile.optString("url")
            val hash = loggingFile.optString("sha1")
            if (isSafeRelativePath(id) && url.isNotBlank() && hash.isNotBlank()) {
                tasks += Item(
                    url,
                    File(assets, "log_configs/$id"),
                    hash,
                    loggingFile.optLong("size"),
                    "Logging configuration"
                )
            }
        }

        val uniqueTasks = tasks.distinctBy { it.file.absolutePath }
        val completed = AtomicInteger(0)
        val total = uniqueTasks.size.coerceAtLeast(1)
        report(0f, "Downloading and verifying ${uniqueTasks.size} official files…")
        coroutineScope {
            val semaphore = Semaphore(8)
            uniqueTasks.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        downloadItem(item)
                        val count = completed.incrementAndGet()
                        report(count.toFloat() / total, "${item.label} · $count/$total")
                    }
                }
            }.awaitAll()
        }

        File(root, ".rust-download-complete").writeText(spec.version)
        report(1f, "Minecraft ${spec.version} downloaded and checksum-verified.")
    }

    private fun isAllowedOnLinux(library: JSONObject): Boolean {
        val rules = library.optJSONArray("rules") ?: return true
        var allowed = false
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            val osName = rule.optJSONObject("os")?.optString("name")
            if (osName.isNullOrBlank() || osName == "linux") {
                allowed = rule.optString("action") == "allow"
            }
        }
        return allowed
    }

    private fun isSafeRelativePath(path: String): Boolean =
        path.isNotBlank() && !path.contains('\\') &&
            path.split('/').all { it.isNotBlank() && it != "." && it != ".." }

    private fun fetchBytes(url: String): ByteArray {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Download failed: HTTP ${response.code} for $url")
            return response.body?.bytes() ?: error("Empty response from $url")
        }
    }

    private fun writeVerifiedBytes(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".part")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            target.delete()
            check(temp.renameTo(target)) { "Could not store ${target.name}" }
        }
    }

    private suspend fun downloadItem(item: Item) {
        if (item.file.isFile && verify(item.file, item.sha1, item.size)) return
        item.file.parentFile?.mkdirs()
        val part = File(item.file.parentFile, item.file.name + ".part")
        repeat(3) { attempt ->
            try {
                if (item.size > 0 && part.length() > item.size) part.delete()
                val offset = part.length()
                val builder = Request.Builder()
                    .url(item.url)
                    .header("User-Agent", USER_AGENT)
                if (offset > 0) builder.header("Range", "bytes=$offset-")
                client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}: ${item.label}")
                    val append = offset > 0 && response.code == 206
                    FileOutputStream(part, append).use { output ->
                        response.body?.byteStream()?.use { input -> input.copyTo(output) }
                            ?: error("Empty response: ${item.label}")
                    }
                }
                if (!verify(part, item.sha1, item.size)) {
                    part.delete()
                    error("Checksum or size mismatch for ${item.label}; retrying from the beginning.")
                }
                item.file.delete()
                check(part.renameTo(item.file)) { "Could not finalize ${item.label}" }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == 2) throw IllegalStateException(
                    "Could not download ${item.label}: ${e.message}", e
                )
                delay(700L * (attempt + 1))
            }
        }
    }

    private fun verify(file: File, expectedSha1: String, expectedSize: Long): Boolean {
        if (!file.isFile) return false
        if (expectedSize > 0 && file.length() != expectedSize) return false
        return sha1(file).equals(expectedSha1, true)
    }

    private fun sha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha1(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
}{arch}", "64")
                val nativeArtifact = nativeKey
                    ?.let { library.optJSONObject("downloads")?.optJSONObject("classifiers")?.optJSONObject(it) }
                if (nativeArtifact != null) {
                    val nativePath = nativeArtifact.optString("path")
                    val nativeUrl = nativeArtifact.optString("url")
                    val nativeHash = nativeArtifact.optString("sha1")
                    if (isSafeRelativePath(nativePath) && nativeUrl.isNotBlank() && nativeHash.isNotBlank()) {
                        tasks += Item(
                            nativeUrl,
                            File(libraries, nativePath),
                            nativeHash,
                            nativeArtifact.optLong("size"),
                            "Native library: ${library.optString("name")}"
                        )
                    }
                }
            }
        }

        val uniqueTasks = tasks.distinctBy { it.file.absolutePath }
        val completed = AtomicInteger(0)
        val total = uniqueTasks.size.coerceAtLeast(1)
        report(0f, "Downloading and verifying ${uniqueTasks.size} official files…")
        coroutineScope {
            val semaphore = Semaphore(8)
            uniqueTasks.map { item ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        downloadItem(item)
                        val count = completed.incrementAndGet()
                        report(count.toFloat() / total, "${item.label} · $count/$total")
                    }
                }
            }.awaitAll()
        }

        File(root, ".rust-download-complete").writeText(spec.version)
        report(1f, "Minecraft ${spec.version} downloaded and checksum-verified.")
    }

    private fun fetchBytes(url: String): ByteArray {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Download failed: HTTP ${response.code} for $url")
            return response.body?.bytes() ?: error("Empty response from $url")
        }
    }

    private fun writeVerifiedBytes(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".part")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            target.delete()
            check(temp.renameTo(target)) { "Could not store ${target.name}" }
        }
    }

    private suspend fun downloadItem(item: Item) {
        if (item.file.isFile && verify(item.file, item.sha1, item.size)) return
        item.file.parentFile?.mkdirs()
        val part = File(item.file.parentFile, item.file.name + ".part")
        repeat(3) { attempt ->
            try {
                if (item.size > 0 && part.length() > item.size) part.delete()
                val offset = part.length()
                val builder = Request.Builder()
                    .url(item.url)
                    .header("User-Agent", USER_AGENT)
                if (offset > 0) builder.header("Range", "bytes=$offset-")
                client.newCall(builder.build()).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}: ${item.label}")
                    val append = offset > 0 && response.code == 206
                    FileOutputStream(part, append).use { output ->
                        response.body?.byteStream()?.use { input -> input.copyTo(output) }
                            ?: error("Empty response: ${item.label}")
                    }
                }
                if (!verify(part, item.sha1, item.size)) {
                    part.delete()
                    error("Checksum or size mismatch for ${item.label}; retrying from the beginning.")
                }
                item.file.delete()
                check(part.renameTo(item.file)) { "Could not finalize ${item.label}" }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (attempt == 2) throw IllegalStateException(
                    "Could not download ${item.label}: ${e.message}", e
                )
                delay(700L * (attempt + 1))
            }
        }
    }

    private fun verify(file: File, expectedSha1: String, expectedSize: Long): Boolean {
        if (!file.isFile) return false
        if (expectedSize > 0 && file.length() != expectedSize) return false
        return sha1(file).equals(expectedSha1, true)
    }

    private fun sha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha1(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
