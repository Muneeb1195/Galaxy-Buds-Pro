package dev.pk.budspro

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.pk.budspro.protocol.FirmwareBinary
import dev.pk.budspro.protocol.FirmwareParseResult
import dev.pk.budspro.protocol.FirmwareVersionRelation
import dev.pk.budspro.protocol.SwVersionDecoder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class FotaSource { SAMSUNG_FOTA, GITHUB_ARCHIVE }

enum class FirmwareUpdateStatus { UPDATE_AVAILABLE, UP_TO_DATE, CURRENT_VERSION_UNKNOWN }

data class UpdateCheckResult(
    val latestVersion: String,
    val installedVersion: String? = null,
    val status: FirmwareUpdateStatus,
    val downloadUrl: String,
    val fallbackDownloadUrl: String? = null,
    val source: FotaSource = FotaSource.SAMSUNG_FOTA,
) {
    val isUpdateAvailable: Boolean get() = status == FirmwareUpdateStatus.UPDATE_AVAILABLE
}

sealed interface FotaCheckOutcome {
    data class Found(val result: UpdateCheckResult) : FotaCheckOutcome
    data class Failed(val detail: String) : FotaCheckOutcome
}

sealed interface FotaDownloadOutcome {
    data class Parsed(val result: FirmwareParseResult) : FotaDownloadOutcome
    data class NetworkError(val detail: String) : FotaDownloadOutcome
}

data class ArchiveFirmwareEntry(
    val version: String,
    val repoPath: String,
    val blobSha: String,
)

/**
 * Zero-dependency HTTPS & SAF repository for Samsung Galaxy Buds Pro (SM-R190) FOTA updates.
 *
 * Resolution pipeline:
 * 1. Queries Samsung's official SM-R190 FOTA XML manifest across major CSCs with FUS headers.
 * 2. Resolves the verified latest official SM-R190 `.bin` from the GitHub Galaxy Buds Firmware
 *    Archive (`timschneeb/galaxy-buds-firmware-archive`) — automatically falling back to the
 *    archive whenever Samsung's CDN rejects direct requests (e.g., HTTP 403).
 * 3. Every downloaded or local `.bin` still passes strict local `0xCAFECAFE`, `SM-R190`, and
 *    per-segment CRC32 validation before flashing.
 */
object FotaRepository {
    private const val MODEL = "SM-R190"
    private const val TIMEOUT_MS = 12_000
    private const val MAX_REDIRECTS = 4
    private const val MAX_BINARY_BYTES = 16 * 1024 * 1024 // Buds Pro firmware binaries are ~2-4 MB
    private const val ARCHIVE_REPO = "timschneeb/galaxy-buds-firmware-archive"
    private const val GITHUB_TREE_URL = "https://api.github.com/repos/$ARCHIVE_REPO/git/trees/HEAD?recursive=1"
    private const val SAMSUNG_UA = "Kies2.0_FUS"
    private const val GITHUB_UA = "BudsPro-Android/1.0"
    private val CSC_FALLBACKS = listOf("XAA", "XAR", "KOO", "EUX", "BTU", "XEU", "INS")

    private val LATEST_TAG_REGEX = Regex(
        pattern = "<latest\\b[^>]*>\\s*([^<\\s]+)\\s*</latest>",
        option = RegexOption.IGNORE_CASE,
    )
    private val R190_VERSION_REGEX = Regex("R190[A-Z0-9]{6,12}", RegexOption.IGNORE_CASE)
    private val JSON_OBJ_REGEX = Regex("\\{[^{}]*\\}")
    private val JSON_PATH_REGEX = Regex("\"path\"\\s*:\\s*\"([^\"]+)\"")
    private val JSON_TYPE_REGEX = Regex("\"type\"\\s*:\\s*\"([^\"]+)\"")
    private val JSON_SHA_REGEX = Regex("\"sha\"\\s*:\\s*\"([^\"]+)\"")

    /**
     * Checks Samsung's official FOTA XML first, then resolves/falls back to the GitHub
     * Galaxy Buds Firmware Archive for the single latest official SM-R190 build.
     */
    fun checkLatestOfficial(currentVersion: String?): FotaCheckOutcome {
        var samsungVersion: String? = null
        var samsungFailure: String? = null

        for (csc in CSC_FALLBACKS) {
            val url = "https://fota-cloud-dn.ospserver.net/firmware/$csc/$MODEL/version.xml"
            when (val res = httpGetString(url, userAgent = SAMSUNG_UA, accept = "application/xml, text/xml, */*")) {
                is HttpTextResult.Ok -> {
                    val parsed = parseSamsungVersionXml(res.body)
                    if (parsed != null) {
                        samsungVersion = parsed
                        break
                    } else {
                        samsungFailure = "Invalid FOTA XML"
                    }
                }
                is HttpTextResult.Error -> {
                    samsungFailure = res.reason
                    // Don't burn timeouts across 7 CSCs if the device is offline or DNS is blocked.
                    if (res.isOfflineOrDns) break
                }
            }
        }

        val archiveResult = fetchArchiveEntries()
        val archiveEntries = (archiveResult as? ArchiveFetchResult.Ok)?.entries.orEmpty()
        val archiveFailure = (archiveResult as? ArchiveFetchResult.Error)?.reason

        if (samsungVersion != null) {
            val matched = archiveEntries.firstOrNull { it.version.equals(samsungVersion, ignoreCase = true) }
                ?: archiveEntries.maxWithOrNull { a, b -> SwVersionDecoder.compareAscending(a.version, b.version) }
            val resolvedVersion = samsungVersion
            val (installed, status) = evaluateUpdateStatus(currentVersion, resolvedVersion)
            val primaryUrl = matched?.let(::rawDownloadUrl)
                ?: "https://raw.githubusercontent.com/$ARCHIVE_REPO/master/$MODEL/$resolvedVersion.bin"
            val fallbackUrl = matched?.let(::blobApiDownloadUrl)
                ?: "https://raw.githubusercontent.com/$ARCHIVE_REPO/main/$MODEL/$resolvedVersion.bin"
            return FotaCheckOutcome.Found(
                UpdateCheckResult(
                    latestVersion = resolvedVersion,
                    installedVersion = installed,
                    status = status,
                    downloadUrl = primaryUrl,
                    fallbackDownloadUrl = fallbackUrl,
                    source = FotaSource.SAMSUNG_FOTA,
                ),
            )
        }

        val latestArchive = archiveEntries.maxWithOrNull { a, b -> SwVersionDecoder.compareAscending(a.version, b.version) }
        if (latestArchive != null) {
            val (installed, status) = evaluateUpdateStatus(currentVersion, latestArchive.version)
            return FotaCheckOutcome.Found(
                UpdateCheckResult(
                    latestVersion = latestArchive.version,
                    installedVersion = installed,
                    status = status,
                    downloadUrl = rawDownloadUrl(latestArchive),
                    fallbackDownloadUrl = blobApiDownloadUrl(latestArchive),
                    source = FotaSource.GITHUB_ARCHIVE,
                ),
            )
        }

        val detail = buildString {
            if (!samsungFailure.isNullOrBlank()) append("Samsung: ").append(samsungFailure)
            if (!archiveFailure.isNullOrBlank()) {
                if (isNotEmpty()) append(" · ")
                append("Archive: ").append(archiveFailure)
            }
            if (isEmpty()) append("No response from update servers")
        }
        return FotaCheckOutcome.Failed(detail)
    }

    /** Streams a firmware `.bin` over HTTPS (with fallback URL retry) and strictly validates magic, model, and CRC32. */
    fun downloadAndVerify(
        url: String,
        fallbackUrl: String? = null,
        versionHint: String,
        onProgress: (progress: Float, bytesRead: Long, totalBytes: Long) -> Unit,
    ): FotaDownloadOutcome {
        val candidates = listOfNotNull(url, fallbackUrl).distinct()
        var lastError = "Download failed"

        for (candidate in candidates) {
            when (val res = downloadSingleUrl(candidate, versionHint, onProgress)) {
                is FotaDownloadOutcome.Parsed -> return res
                is FotaDownloadOutcome.NetworkError -> lastError = res.detail
            }
        }
        return FotaDownloadOutcome.NetworkError(lastError)
    }

    /** Reads and strictly validates a user-picked local `.bin` package via Android SAF. */
    fun loadLocalBinary(context: Context, uri: Uri): Pair<String, FirmwareParseResult> {
        val displayName = queryDisplayName(context, uri) ?: "local.bin"
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                readBoundedStream(input)
            }
        } catch (_: Exception) {
            null
        } ?: return displayName to FirmwareParseResult.InvalidFormat

        return displayName to FirmwareBinary.parseAndValidate(bytes, filenameHint = displayName)
    }

    /** Evaluates update availability without treating an unreadable earbud version as an update. */
    internal fun evaluateUpdateStatus(
        currentVersion: String?,
        latestVersion: String,
    ): Pair<String?, FirmwareUpdateStatus> {
        val normalizedCurrent = SwVersionDecoder.normalizeVersion(currentVersion)
            ?: return null to FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN
        val status = when (SwVersionDecoder.compareRelation(normalizedCurrent, latestVersion)) {
            FirmwareVersionRelation.NEWER -> FirmwareUpdateStatus.UPDATE_AVAILABLE
            FirmwareVersionRelation.SAME, FirmwareVersionRelation.OLDER -> FirmwareUpdateStatus.UP_TO_DATE
            FirmwareVersionRelation.UNKNOWN -> FirmwareUpdateStatus.CURRENT_VERSION_UNKNOWN
        }
        return normalizedCurrent to status
    }

    /**
     * Pure parser for Samsung FOTA `version.xml`, normalizing slash-delimited triplets
     * like `R190XXU0AVF1/R190XXU0AVF1/R190XXU0AVF1` down to `R190XXU0AVF1`.
     */
    internal fun parseSamsungVersionXml(xmlText: String): String? {
        val raw = LATEST_TAG_REGEX.find(xmlText)?.groupValues?.getOrNull(1)?.trim() ?: return null
        return SwVersionDecoder.normalizeVersion(raw)
    }

    /**
     * Pure parser for GitHub's recursive git tree JSON, finding all `SM-R190` `.bin` firmware
     * entries regardless of branch name or directory layout inside the archive repository.
     */
    internal fun parseArchiveEntriesFromTreeJson(jsonText: String): List<ArchiveFirmwareEntry> {
        val results = LinkedHashMap<String, ArchiveFirmwareEntry>()
        for (match in JSON_OBJ_REGEX.findAll(jsonText)) {
            val obj = match.value
            val type = JSON_TYPE_REGEX.find(obj)?.groupValues?.getOrNull(1)
            if (type != "blob") continue
            val path = JSON_PATH_REGEX.find(obj)?.groupValues?.getOrNull(1)?.replace("\\/", "/") ?: continue
            if (!path.endsWith(".bin", ignoreCase = true)) continue
            val sha = JSON_SHA_REGEX.find(obj)?.groupValues?.getOrNull(1) ?: continue
            val fileName = path.substringAfterLast('/')
            val version = R190_VERSION_REGEX.find(fileName)?.value?.uppercase() ?: continue
            results.putIfAbsent(version, ArchiveFirmwareEntry(version = version, repoPath = path, blobSha = sha))
        }
        return results.values.toList()
    }

    internal fun rawDownloadUrl(entry: ArchiveFirmwareEntry): String {
        val encodedPath = entry.repoPath.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        return "https://raw.githubusercontent.com/$ARCHIVE_REPO/HEAD/$encodedPath"
    }

    internal fun blobApiDownloadUrl(entry: ArchiveFirmwareEntry): String =
        "https://api.github.com/repos/$ARCHIVE_REPO/git/blobs/${entry.blobSha}"

    private fun fetchArchiveEntries(): ArchiveFetchResult {
        return when (
            val res = httpGetString(
                url = GITHUB_TREE_URL,
                userAgent = GITHUB_UA,
                accept = "application/vnd.github+json",
            )
        ) {
            is HttpTextResult.Ok -> {
                val entries = parseArchiveEntriesFromTreeJson(res.body)
                if (entries.isNotEmpty()) {
                    ArchiveFetchResult.Ok(entries)
                } else {
                    ArchiveFetchResult.Error("No SM-R190 builds found")
                }
            }
            is HttpTextResult.Error -> ArchiveFetchResult.Error(res.reason)
        }
    }

    private fun downloadSingleUrl(
        url: String,
        versionHint: String,
        onProgress: (progress: Float, bytesRead: Long, totalBytes: Long) -> Unit,
    ): FotaDownloadOutcome {
        val accept = if (url.contains("api.github.com/repos/") && url.contains("/git/blobs/")) {
            "application/vnd.github.raw+json"
        } else {
            "application/octet-stream, */*"
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(url, userAgent = GITHUB_UA, accept = accept)
            val code = conn.responseCode
            if (code !in 200..299) {
                return FotaDownloadOutcome.NetworkError("HTTP $code")
            }
            val total = conn.contentLengthLong.coerceAtLeast(-1L)
            if (total > MAX_BINARY_BYTES) {
                return FotaDownloadOutcome.Parsed(FirmwareParseResult.InvalidFormat)
            }
            val bytes = conn.inputStream.use { input ->
                readBoundedStream(
                    input = input,
                    initialCapacity = if (total > 0) total.toInt() else 2 * 1024 * 1024,
                    totalHint = total,
                    onProgress = onProgress,
                )
            } ?: return FotaDownloadOutcome.Parsed(FirmwareParseResult.InvalidFormat)
            FotaDownloadOutcome.Parsed(
                FirmwareBinary.parseAndValidate(bytes, filenameHint = versionHint),
            )
        } catch (e: Exception) {
            FotaDownloadOutcome.NetworkError(classifyException(e))
        } finally {
            conn?.disconnect()
        }
    }

    private fun readBoundedStream(
        input: InputStream,
        initialCapacity: Int = 8192,
        totalHint: Long = -1L,
        onProgress: ((progress: Float, bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ): ByteArray? {
        val out = ByteArrayOutputStream(initialCapacity)
        val buf = ByteArray(8192)
        var readTotal = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            readTotal += n
            if (readTotal > MAX_BINARY_BYTES) return null
            out.write(buf, 0, n)
            if (onProgress != null) {
                val pct = if (totalHint > 0) (readTotal.toFloat() / totalHint.toFloat()).coerceIn(0f, 1f) else 0f
                onProgress(pct, readTotal, totalHint)
            }
        }
        return out.toByteArray()
    }

    private fun httpGetString(url: String, userAgent: String, accept: String): HttpTextResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = openFollowingRedirects(url, userAgent = userAgent, accept = accept)
            val code = conn.responseCode
            if (code !in 200..299) {
                return HttpTextResult.Error("HTTP $code", isOfflineOrDns = false)
            }
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            HttpTextResult.Ok(text)
        } catch (e: Exception) {
            val offline = e is UnknownHostException
            HttpTextResult.Error(classifyException(e), isOfflineOrDns = offline)
        } finally {
            conn?.disconnect()
        }
    }

    private fun openFollowingRedirects(
        startUrl: String,
        userAgent: String,
        accept: String,
    ): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", accept)
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308) && hop < MAX_REDIRECTS) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IOException("Empty redirect")
                val resolved = URL(URL(currentUrl), loc).toString()
                if (!resolved.startsWith("https://", ignoreCase = true)) {
                    throw IOException("Blocked non-HTTPS redirect")
                }
                currentUrl = resolved
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects")
    }

    private fun classifyException(e: Exception): String = when (e) {
        is UnknownHostException -> "Offline or DNS blocked (check Network permission)"
        is SocketTimeoutException -> "Connection timed out"
        is SSLException -> "TLS handshake error"
        else -> e.message?.take(60) ?: "Network error"
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    private sealed interface HttpTextResult {
        data class Ok(val body: String) : HttpTextResult
        data class Error(val reason: String, val isOfflineOrDns: Boolean) : HttpTextResult
    }

    private sealed interface ArchiveFetchResult {
        data class Ok(val entries: List<ArchiveFirmwareEntry>) : ArchiveFetchResult
        data class Error(val reason: String) : ArchiveFetchResult
    }
}
