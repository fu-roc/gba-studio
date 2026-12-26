package com.gbastudio.android.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class UpdateReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long?,
    val publishedAt: String?,
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String, val checkedAtMs: Long) : UpdateCheckState
    data class Available(val currentVersion: String, val release: UpdateReleaseInfo) : UpdateCheckState
    data class Error(val message: String, val isNetworkError: Boolean = true) : UpdateCheckState
}

/**
 * Checks GitHub Releases for newer Android builds of `fu-roc/gba-studio`.
 *
 * Queries the releases feed rather than `/releases/latest` because desktop
 * (`v*`) and Android (`android-v*`) releases live in the same repository.
 */
class AppUpdateChecker internal constructor(
    currentVersion: String,
    private val supportedAbis: List<String>,
    private val apiUrl: String = DEFAULT_RELEASES_API_URL,
    private val fetcher: suspend (String) -> String,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    constructor(
        currentVersion: String,
        supportedAbis: List<String>,
        apiUrl: String = DEFAULT_RELEASES_API_URL,
    ) : this(
        currentVersion = currentVersion,
        supportedAbis = supportedAbis,
        apiUrl = apiUrl,
        fetcher = { url -> defaultFetch(url, currentVersion) },
    )

    private class InFlightCheck(
        val previousState: UpdateCheckState,
        var totalWaiters: Int,
        var manualWaiters: Int,
        val deferred: CompletableDeferred<UpdateCheckState> = CompletableDeferred(),
        var job: Job? = null,
    )

    private val normalizedCurrentVersion: String = normalizeVersionDisplay(currentVersion)
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var inFlight: InFlightCheck? = null
    private val _state = MutableStateFlow<UpdateCheckState>(UpdateCheckState.Idle)
    val state: StateFlow<UpdateCheckState> = _state.asStateFlow()

    suspend fun checkForUpdates(silent: Boolean = false): UpdateCheckState {
        val active: InFlightCheck
        var shouldStart = false
        synchronized(lock) {
            val existing = inFlight
            if (existing != null) {
                active = existing
                active.totalWaiters += 1
                if (!silent) {
                    active.manualWaiters += 1
                    if (_state.value !is UpdateCheckState.Available) {
                        _state.value = UpdateCheckState.Checking
                    }
                }
            } else {
                val previous = _state.value
                active = InFlightCheck(
                    previousState = previous,
                    totalWaiters = 1,
                    manualWaiters = if (silent) 0 else 1,
                )
                inFlight = active
                if (!silent) {
                    _state.value = UpdateCheckState.Checking
                }
                shouldStart = true
            }
        }

        if (shouldStart) {
            val launched = fetchScope.launch {
                val result = try {
                    val json = fetcher(apiUrl)
                    val latest = parseLatestAndroidReleaseOrThrow(json, supportedAbis)
                    if (latest != null && isNewerVersion(latest.versionName, normalizedCurrentVersion)) {
                        UpdateCheckState.Available(
                            currentVersion = normalizedCurrentVersion,
                            release = latest,
                        )
                    } else {
                        UpdateCheckState.UpToDate(
                            currentVersion = normalizedCurrentVersion,
                            checkedAtMs = clockMs(),
                        )
                    }
                } catch (cancelled: CancellationException) {
                    synchronized(lock) {
                        if (inFlight === active) inFlight = null
                        if (_state.value is UpdateCheckState.Checking) {
                            _state.value = active.previousState
                        }
                    }
                    active.deferred.cancel(cancelled)
                    throw cancelled
                } catch (e: Exception) {
                    synchronized(lock) {
                        if (active.manualWaiters > 0) {
                            UpdateCheckState.Error(
                                message = e.message?.takeIf { it.isNotBlank() } ?: "update_check_failed",
                                isNetworkError = e is IOException,
                            )
                        } else {
                            preserveQuietState(active.previousState)
                        }
                    }
                }
                synchronized(lock) {
                    if (inFlight === active) inFlight = null
                    _state.value = result
                }
                active.deferred.complete(result)
            }
            synchronized(lock) {
                active.job = launched
                if (active.totalWaiters <= 0 && !active.deferred.isCompleted) {
                    if (inFlight === active) inFlight = null
                    launched.cancel()
                }
            }
        }

        return try {
            active.deferred.await()
        } catch (cancelled: CancellationException) {
            var jobToCancel: Job? = null
            synchronized(lock) {
                active.totalWaiters -= 1
                if (!silent) active.manualWaiters = (active.manualWaiters - 1).coerceAtLeast(0)
                if (active.totalWaiters <= 0 && !active.deferred.isCompleted) {
                    if (inFlight === active) inFlight = null
                    if (_state.value is UpdateCheckState.Checking) {
                        _state.value = active.previousState
                    }
                    jobToCancel = active.job
                } else if (active.manualWaiters <= 0 && _state.value is UpdateCheckState.Checking) {
                    _state.value = active.previousState
                }
            }
            jobToCancel?.cancel()
            throw cancelled
        }
    }

    private fun preserveQuietState(previous: UpdateCheckState): UpdateCheckState = when (previous) {
        is UpdateCheckState.Available, is UpdateCheckState.UpToDate -> previous
        else -> UpdateCheckState.Idle
    }

    companion object {
        const val DEFAULT_RELEASES_API_URL =
            "https://api.github.com/repos/fu-roc/gba-studio/releases?per_page=20"

        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 8_000
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val ALLOWED_GITHUB_REPO_PREFIX = "/fu-roc/gba-studio/"
        private val ALLOWED_ASSET_HOSTS = setOf(
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )

        private data class SemVer(
            val parts: List<Long>,
            val prerelease: List<String>,
            val coreText: String,
        )

        private data class ApkAsset(
            val name: String,
            val url: String,
            val sizeBytes: Long?,
        )

        fun compareVersions(a: String, b: String): Int {
            val va = parseSemVer(a)
            val vb = parseSemVer(b)
            if (va == null || vb == null) {
                return a.trim().compareTo(b.trim())
            }
            val maxLen = maxOf(va.parts.size, vb.parts.size)
            for (i in 0 until maxLen) {
                val pa = va.parts.getOrElse(i) { 0L }
                val pb = vb.parts.getOrElse(i) { 0L }
                if (pa != pb) return pa.compareTo(pb)
            }
            if (va.prerelease.isEmpty() && vb.prerelease.isEmpty()) return 0
            if (va.prerelease.isEmpty()) return 1
            if (vb.prerelease.isEmpty()) return -1
            val preMax = maxOf(va.prerelease.size, vb.prerelease.size)
            for (i in 0 until preMax) {
                if (i >= va.prerelease.size) return -1
                if (i >= vb.prerelease.size) return 1
                val ia = va.prerelease[i]
                val ib = vb.prerelease[i]
                val na = ia.toLongOrNull()
                val nb = ib.toLongOrNull()
                val cmp = when {
                    na != null && nb != null -> na.compareTo(nb)
                    na != null -> -1
                    nb != null -> 1
                    else -> ia.compareTo(ib)
                }
                if (cmp != 0) return cmp
            }
            return 0
        }

        fun isNewerVersion(candidate: String, current: String): Boolean {
            if (parseSemVer(candidate) == null || parseSemVer(current) == null) return false
            return compareVersions(candidate, current) > 0
        }

        fun isAllowedUpdateUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.code < 0x20 }) return false
            val uri = try {
                URI(trimmed)
            } catch (_: Exception) {
                return false
            }
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (uri.userInfo != null) return false
            if (uri.port != -1 && uri.port != 443) return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            val rawPath = uri.rawPath ?: return false
            val decodedPath = uri.path ?: return false
            if (rawPath.contains('\\') || rawPath.contains("..") ||
                decodedPath.contains('\\') || decodedPath.contains("..")
            ) return false
            val normalizedPath = uri.normalize().rawPath ?: return false
            if (normalizedPath.contains("..")) return false

            return when (host) {
                "github.com" -> rawPath.startsWith(ALLOWED_GITHUB_REPO_PREFIX) &&
                    decodedPath.startsWith(ALLOWED_GITHUB_REPO_PREFIX) &&
                    normalizedPath.startsWith(ALLOWED_GITHUB_REPO_PREFIX)
                in ALLOWED_ASSET_HOSTS -> rawPath.startsWith("/") && rawPath.length > 1
                else -> false
            }
        }

        fun parseLatestAndroidRelease(
            json: String,
            preferredAbis: List<String> = listOf("arm64-v8a"),
        ): UpdateReleaseInfo? = try {
            parseLatestAndroidReleaseOrThrow(json, preferredAbis)
        } catch (_: IOException) {
            null
        }

        internal fun parseLatestAndroidReleaseOrThrow(
            json: String,
            preferredAbis: List<String> = listOf("arm64-v8a"),
        ): UpdateReleaseInfo? {
            val root = try {
                SimpleJsonParser(json).parse()
            } catch (e: JsonSyntaxException) {
                throw IOException("Invalid update response JSON", e)
            }
            val releases = root as? List<*>
                ?: throw IOException("Unexpected update response format")

            val androidTagCandidates = mutableListOf<UpdateReleaseInfo>()
            val apkFallbackCandidates = mutableListOf<UpdateReleaseInfo>()

            for (entry in releases) {
                val obj = entry as? Map<*, *> ?: continue
                if (obj["draft"] == true) continue
                if (obj["prerelease"] == true) continue

                val tagName = (obj["tag_name"] as? String)?.trim().orEmpty()
                if (tagName.isEmpty()) continue

                val releaseUrl = (obj["html_url"] as? String)?.trim().orEmpty()
                if (!isAllowedUpdateUrl(releaseUrl)) continue

                val parsedVersion = parseSemVer(tagName) ?: continue
                if (parsedVersion.prerelease.isNotEmpty()) continue

                val isAndroidTag = tagName.startsWith("android-v", ignoreCase = true)
                val apkAssets = parseApkAssets(obj["assets"])
                if (!isAndroidTag && apkAssets.isEmpty()) continue

                val chosenApk = selectBestApk(apkAssets, preferredAbis)
                val title = (obj["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: tagName
                val notes = (obj["body"] as? String)?.trim().orEmpty()
                val publishedAt = (obj["published_at"] as? String)?.trim()?.takeIf { it.isNotEmpty() }

                val info = UpdateReleaseInfo(
                    tagName = tagName,
                    versionName = parsedVersion.coreText,
                    title = title,
                    notes = notes,
                    releaseUrl = releaseUrl,
                    apkUrl = chosenApk?.url,
                    apkName = chosenApk?.name,
                    apkSizeBytes = chosenApk?.sizeBytes,
                    publishedAt = publishedAt,
                )
                if (isAndroidTag) {
                    androidTagCandidates.add(info)
                } else {
                    apkFallbackCandidates.add(info)
                }
            }

            val pool = androidTagCandidates.ifEmpty { apkFallbackCandidates }
            if (pool.isEmpty()) return null

            var best = pool.first()
            for (i in 1 until pool.size) {
                val contender = pool[i]
                if (compareVersions(contender.versionName, best.versionName) > 0) {
                    best = contender
                }
            }
            return best
        }

        private fun parseApkAssets(rawAssets: Any?): List<ApkAsset> {
            val list = rawAssets as? List<*> ?: return emptyList()
            val out = mutableListOf<ApkAsset>()
            for (item in list) {
                val obj = item as? Map<*, *> ?: continue
                val name = (obj["name"] as? String)?.trim().orEmpty()
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val url = (obj["browser_download_url"] as? String)?.trim().orEmpty()
                if (!isAllowedUpdateUrl(url)) continue
                val size = (obj["size"] as? Number)?.toLong()?.takeIf { it > 0L }
                out.add(ApkAsset(name = name, url = url, sizeBytes = size))
            }
            return out
        }

        private fun selectBestApk(assets: List<ApkAsset>, preferredAbis: List<String>): ApkAsset? {
            if (assets.isEmpty()) return null
            for (abi in preferredAbis) {
                val lowerAbi = abi.lowercase(Locale.ROOT)
                val matched = assets.firstOrNull { asset -> matchesAbi(asset.name, lowerAbi) }
                if (matched != null) return matched
            }
            assets.firstOrNull { it.name.contains("universal", ignoreCase = true) }?.let { return it }
            return assets.first()
        }

        private fun matchesAbi(filename: String, lowerAbi: String): Boolean {
            val lower = filename.lowercase(Locale.ROOT)
            return when (lowerAbi) {
                "arm64-v8a", "arm64", "aarch64" ->
                    lower.contains("arm64-v8a") || lower.contains("arm64") || lower.contains("aarch64")
                "armeabi-v7a", "armeabi" ->
                    lower.contains("armeabi-v7a") || lower.contains("armeabi") || lower.contains("armv7")
                "x86_64", "x86-64", "amd64" ->
                    lower.contains("x86_64") || lower.contains("x86-64") || lower.contains("emulator") || lower.contains("amd64")
                "x86" ->
                    lower.contains("x86") && !lower.contains("x86_64") && !lower.contains("x86-64")
                else -> lower.contains(lowerAbi)
            }
        }

        private fun normalizeVersionDisplay(raw: String): String {
            val stripped = stripVersionPrefixes(raw.trim())
            val semver = parseSemVer(raw)
            return semver?.let {
                if (it.prerelease.isEmpty()) it.coreText else "${it.coreText}-${it.prerelease.joinToString(".")}"
            } ?: stripped
        }

        private fun stripVersionPrefixes(input: String): String {
            var s = input
            if (s.startsWith("android-", ignoreCase = true)) {
                s = s.substring("android-".length)
            }
            if (s.startsWith("v", ignoreCase = true)) {
                s = s.substring(1)
            }
            return s
        }

        private fun parseSemVer(raw: String): SemVer? {
            var s = stripVersionPrefixes(raw.trim())
            if (s.isEmpty()) return null
            val plusIdx = s.indexOf('+')
            if (plusIdx >= 0) s = s.substring(0, plusIdx)
            val dashIdx = s.indexOf('-')
            val corePart = if (dashIdx >= 0) s.substring(0, dashIdx) else s
            val prePart = if (dashIdx >= 0) s.substring(dashIdx + 1) else ""

            val rawSegments = corePart.split('.')
            if (rawSegments.isEmpty()) return null
            val parts = mutableListOf<Long>()
            for (seg in rawSegments) {
                if (seg.isEmpty() || !seg.all { it in '0'..'9' }) return null
                val number = seg.toLongOrNull() ?: return null
                parts.add(number)
            }

            val prerelease = if (dashIdx >= 0) {
                val ids = prePart.split('.')
                if (ids.any { it.isEmpty() }) return null
                ids
            } else {
                emptyList()
            }
            return SemVer(parts = parts, prerelease = prerelease, coreText = corePart)
        }

        private suspend fun defaultFetch(url: String, currentVersion: String): String =
            withContext(Dispatchers.IO) {
                suspendCancellableCoroutine { cont ->
                    val connectionRef = AtomicReference<HttpURLConnection?>(null)
                    cont.invokeOnCancellation {
                        runCatching { connectionRef.getAndSet(null)?.disconnect() }
                    }
                    val worker = Thread(
                        {
                            try {
                                if (!cont.isActive) return@Thread
                                val target = URL(url)
                                if (!target.protocol.equals("https", ignoreCase = true)) {
                                    throw IOException("HTTPS required")
                                }
                                val conn = (target.openConnection() as HttpURLConnection).apply {
                                    requestMethod = "GET"
                                    connectTimeout = CONNECT_TIMEOUT_MS
                                    readTimeout = READ_TIMEOUT_MS
                                    instanceFollowRedirects = true
                                    setRequestProperty("Accept", "application/vnd.github+json")
                                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                                    setRequestProperty("User-Agent", "GBA-Studio-Android/$currentVersion")
                                }
                                connectionRef.set(conn)
                                if (!cont.isActive) {
                                    connectionRef.getAndSet(null)?.disconnect()
                                    return@Thread
                                }
                                val code = conn.responseCode
                                if (code !in 200..299) {
                                    throw IOException("HTTP $code")
                                }
                                val body = conn.inputStream.use { input ->
                                    val buffer = ByteArray(8 * 1024)
                                    val output = ByteArrayOutputStream()
                                    var total = 0
                                    while (cont.isActive) {
                                        val read = input.read(buffer)
                                        if (read <= 0) break
                                        total += read
                                        if (total > MAX_RESPONSE_BYTES) {
                                            throw IOException("Update response exceeded size limit")
                                        }
                                        output.write(buffer, 0, read)
                                    }
                                    output.toString(Charsets.UTF_8.name())
                                }
                                if (cont.isActive) cont.resume(body)
                            } catch (t: Throwable) {
                                if (cont.isActive) cont.resumeWithException(t)
                            } finally {
                                runCatching { connectionRef.getAndSet(null)?.disconnect() }
                            }
                        },
                        "gba-update-check",
                    )
                    worker.isDaemon = true
                    worker.start()
                }
            }
    }
}

private class JsonSyntaxException(message: String) : Exception(message)

/**
 * Minimal RFC-8259 recursive-descent JSON parser with zero Android framework
 * dependencies so release parsing runs identically on Android and JVM tests.
 */
private class SimpleJsonParser(private val input: String) {
    private var pos = 0

    fun parse(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw JsonSyntaxException("Empty JSON")
        val value = parseValue(depth = 0)
        skipWhitespace()
        if (pos != input.length) throw JsonSyntaxException("Unexpected trailing content at $pos")
        return value
    }

    private fun parseValue(depth: Int): Any? {
        if (depth > MAX_DEPTH) throw JsonSyntaxException("JSON nesting too deep")
        skipWhitespace()
        if (pos >= input.length) throw JsonSyntaxException("Unexpected EOF")
        return when (input[pos]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            '-', in '0'..'9' -> parseNumber()
            else -> throw JsonSyntaxException("Unexpected character '${input[pos]}' at $pos")
        }
    }

    private fun parseObject(depth: Int): Map<String, Any?> {
        pos++ // '{'
        skipWhitespace()
        val result = LinkedHashMap<String, Any?>()
        if (pos < input.length && input[pos] == '}') {
            pos++
            return result
        }
        while (true) {
            skipWhitespace()
            if (pos >= input.length || input[pos] != '"') {
                throw JsonSyntaxException("Expected object key at $pos")
            }
            val key = parseString()
            skipWhitespace()
            if (pos >= input.length || input[pos] != ':') {
                throw JsonSyntaxException("Expected ':' at $pos")
            }
            pos++
            result[key] = parseValue(depth)
            skipWhitespace()
            if (pos >= input.length) throw JsonSyntaxException("Unterminated object")
            when (input[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return result
                }
                else -> throw JsonSyntaxException("Expected ',' or '}' at $pos")
            }
        }
    }

    private fun parseArray(depth: Int): List<Any?> {
        pos++ // '['
        skipWhitespace()
        val result = ArrayList<Any?>()
        if (pos < input.length && input[pos] == ']') {
            pos++
            return result
        }
        while (true) {
            result.add(parseValue(depth))
            skipWhitespace()
            if (pos >= input.length) throw JsonSyntaxException("Unterminated array")
            when (input[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return result
                }
                else -> throw JsonSyntaxException("Expected ',' or ']' at $pos")
            }
        }
    }

    private fun parseString(): String {
        pos++ // opening '"'
        val sb = StringBuilder()
        while (pos < input.length) {
            val c = input[pos++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (pos >= input.length) throw JsonSyntaxException("Unterminated escape")
                    when (val esc = input[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > input.length) throw JsonSyntaxException("Truncated unicode escape")
                            var codeUnit = 0
                            for (i in 0 until 4) {
                                val ch = input[pos + i]
                                val digit = when (ch) {
                                    in '0'..'9' -> ch - '0'
                                    in 'a'..'f' -> ch - 'a' + 10
                                    in 'A'..'F' -> ch - 'A' + 10
                                    else -> throw JsonSyntaxException("Invalid unicode escape character '$ch'")
                                }
                                codeUnit = (codeUnit shl 4) or digit
                            }
                            sb.append(codeUnit.toChar())
                            pos += 4
                        }
                        else -> throw JsonSyntaxException("Invalid escape \\$esc")
                    }
                }
                c.code < 0x20 -> throw JsonSyntaxException("Unescaped control character in string")
                else -> sb.append(c)
            }
        }
        throw JsonSyntaxException("Unterminated string")
    }

    private fun parseNumber(): Number {
        val start = pos
        if (input[pos] == '-') pos++
        if (pos >= input.length) throw JsonSyntaxException("Invalid number at $start")
        if (input[pos] == '0') {
            pos++
        } else if (input[pos] in '1'..'9') {
            while (pos < input.length && input[pos] in '0'..'9') pos++
        } else {
            throw JsonSyntaxException("Invalid number at $start")
        }
        var isFloat = false
        if (pos < input.length && input[pos] == '.') {
            isFloat = true
            pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw JsonSyntaxException("Invalid fractional number at $start")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
            isFloat = true
            pos++
            if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw JsonSyntaxException("Invalid exponent at $start")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        val raw = input.substring(start, pos)
        if (!isFloat) {
            raw.toLongOrNull()?.let { return it }
        }
        return raw.toDoubleOrNull() ?: throw JsonSyntaxException("Number out of range: $raw")
    }

    private fun <T> parseLiteral(expected: String, value: T): T {
        if (!input.regionMatches(pos, expected, 0, expected.length)) {
            throw JsonSyntaxException("Expected '$expected' at $pos")
        }
        pos += expected.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < input.length) {
            when (input[pos]) {
                ' ', '\t', '\r', '\n' -> pos++
                else -> return
            }
        }
    }

    companion object {
        private const val MAX_DEPTH = 64
    }
}
