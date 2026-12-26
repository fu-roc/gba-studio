package com.gbastudio.android.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class SyncPhase {
    CONNECTING,
    WAITING_PEER,
    TRANSFERRING,
}

class SaveSyncClient internal constructor(
    private val preferences: SharedPreferences,
) {
    constructor(context: Context) : this(
        context.getSharedPreferences("save-sync", Context.MODE_PRIVATE),
    )

    private val random = SecureRandom()

    data class Reply(val status: String, val data: ByteArray?)
    data class QrTransfer(val code: String, val toComputer: Boolean, val state: Boolean)

    data class Pairing(
        val host: String,
        val port: Int,
        val secret: String,
        val key: ByteArray,
    ) {
        /** Canonical `host:port/secret` pairing address expected by desktop and storage. */
        val code: String get() = "$host:$port/$secret"

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Pairing) return false
            return host == other.host &&
                port == other.port &&
                secret == other.secret &&
                key.contentEquals(other.key)
        }

        override fun hashCode(): Int {
            var result = host.hashCode()
            result = 31 * result + port
            result = 31 * result + secret.hashCode()
            result = 31 * result + key.contentHashCode()
            return result
        }
    }

    fun savedCode(): String = preferences.getString("computer", "").orEmpty()

    fun clearSavedCode() {
        preferences.edit().remove("computer").apply()
    }

    fun readQr(payload: String): QrTransfer? = parseQr(payload)

    fun parseManualPairing(input: String): Pairing? = Companion.parseManualPairing(input)

    fun base(code: String, rom: String): String = preferences.getString(baseKey(code, rom), "").orEmpty()

    fun remember(code: String, rom: String, bytes: ByteArray) {
        val normalized = requirePairing(code).code
        preferences.edit().putString("computer", normalized)
            .putString(baseKey(normalized, rom), digest(bytes)).apply()
    }

    private fun baseKey(code: String, rom: String): String = "${digest(requirePairing(code).key)}/$rom"

    private fun requirePairing(code: String): Pairing =
        Companion.parseManualPairing(code) ?: throw IOException("Invalid pairing address")

    fun request(
        code: String,
        rom: String,
        action: String,
        data: ByteArray? = null,
        state: Boolean = false,
        onPhase: (SyncPhase) -> Unit = {},
    ): Reply = Socket().use { socket ->
        executeRequest(socket, code, rom, action, data, state, onPhase)
    }

    suspend fun requestCancellable(
        code: String,
        rom: String,
        action: String,
        data: ByteArray? = null,
        state: Boolean = false,
        onPhase: (SyncPhase) -> Unit = {},
    ): Reply = suspendCancellableCoroutine { cont ->
        val socket = Socket()
        cont.invokeOnCancellation {
            runCatching { socket.close() }
        }
        val emitPhase: (SyncPhase) -> Unit = { phase ->
            if (cont.isActive) onPhase(phase)
        }
        val worker = Thread(
            {
                try {
                    if (!cont.isActive) return@Thread
                    val reply = executeRequest(socket, code, rom, action, data, state, emitPhase)
                    if (cont.isActive) cont.resume(reply)
                } catch (t: Throwable) {
                    if (cont.isActive) cont.resumeWithException(t)
                } finally {
                    runCatching { socket.close() }
                }
            },
            "gba-save-sync",
        )
        worker.isDaemon = true
        worker.start()
    }

    suspend fun download(
        code: String,
        rom: String,
        state: Boolean = false,
        onPhase: (SyncPhase) -> Unit = {},
    ): Reply = requestCancellable(
        code = code,
        rom = rom,
        action = "download",
        data = null,
        state = state,
        onPhase = onPhase,
    )

    suspend fun upload(
        code: String,
        rom: String,
        data: ByteArray,
        state: Boolean = false,
        onPhase: (SyncPhase) -> Unit = {},
    ): Reply = requestCancellable(
        code = code,
        rom = rom,
        action = "upload",
        data = data,
        state = state,
        onPhase = onPhase,
    )

    suspend fun acknowledge(
        code: String,
        rom: String,
        data: ByteArray,
        state: Boolean = false,
        onPhase: (SyncPhase) -> Unit = {},
    ): Reply = requestCancellable(
        code = code,
        rom = rom,
        action = "done",
        data = data,
        state = state,
        onPhase = onPhase,
    )

    private fun executeRequest(
        socket: Socket,
        code: String,
        rom: String,
        action: String,
        data: ByteArray?,
        state: Boolean,
        onPhase: (SyncPhase) -> Unit,
    ): Reply {
        val pairing = requirePairing(code)
        val request = JSONObject().put("rom", rom).put("action", action)
        if (state) request.put("kind", "state")
        if (action == "upload" && data != null) {
            request.put("data", Base64.getEncoder().encodeToString(data))
            if (!state) request.put("base", base(pairing.code, rom))
        }
        if (action == "done" && data != null) request.put("data", digest(data))

        if (socket.isClosed) throw IOException("Sync cancelled")
        onPhase(SyncPhase.CONNECTING)
        socket.connect(InetSocketAddress(pairing.host, pairing.port), 5_000)
        socket.soTimeout = if (action == "upload") 120_000 else 10_000

        val input = socket.getInputStream().buffered()
        val challenge = input.readLineBounded(32)
        if (!CHALLENGE_REGEX.matches(challenge)) throw IOException("Invalid sync challenge")

        onPhase(SyncPhase.TRANSFERRING)
        val iv = ByteArray(12).also(random::nextBytes)
        val encrypt = cipher(Cipher.ENCRYPT_MODE, pairing.key, iv, "request", challenge)
        val encrypted = encrypt.doFinal(request.toString().toByteArray(Charsets.UTF_8))
        // Node sends the GCM tag before its ciphertext, while JCA appends it.
        val envelope = iv + encrypted.copyOfRange(encrypted.size - 16, encrypted.size) +
            encrypted.copyOfRange(0, encrypted.size - 16)
        socket.getOutputStream().apply {
            write(Base64.getUrlEncoder().withoutPadding().encode(envelope))
            write('\n'.code)
            flush()
        }

        if (action == "upload") {
            onPhase(SyncPhase.WAITING_PEER)
        }

        val replyLine = input.readLineBounded(768 * 1024)
        val reply = try {
            Base64.getUrlDecoder().decode(replyLine)
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid sync response", e)
        }
        if (reply.size < 28) throw IOException("Invalid sync response")
        val decrypt = cipher(Cipher.DECRYPT_MODE, pairing.key, reply.copyOfRange(0, 12), "response", challenge)
        val plain = decrypt.doFinal(reply.copyOfRange(28, reply.size) + reply.copyOfRange(12, 28))
        val response = JSONObject(plain.toString(Charsets.UTF_8))
        val bytes = if (response.has("data")) {
            try {
                Base64.getMimeDecoder().decode(response.getString("data"))
            } catch (e: IllegalArgumentException) {
                throw IOException("Invalid GBA save", e)
            }
        } else {
            null
        }
        if (bytes != null && (if (state) !isPortableState(bytes) else bytes.size !in SaveStore.gbaBatterySizes)) {
            throw IOException("Invalid GBA save")
        }
        return Reply(response.getString("status"), bytes)
    }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray, direction: String, challenge: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD("gba-sync/1/$direction/$challenge".toByteArray(Charsets.US_ASCII))
        }

    private fun BufferedInputStream.readLineBounded(limit: Int): String {
        val line = ByteArrayOutputStream()
        while (line.size() <= limit) {
            val byte = read()
            if (byte == '\n'.code) return line.toString("US-ASCII")
            if (byte < 0 || line.size() == limit) throw IOException("Incomplete sync message")
            line.write(byte)
        }
        throw IOException("Invalid sync message")
    }

    companion object {
        const val SYNC_PORT = 43179

        private val QR_REGEX = Regex("gba-studio-(sync|state)/1/(phone|desktop)/(.+)")
        private val CANONICAL_PAIRING_REGEX = Regex("([0-9.]+):([0-9]{1,5})/([A-Za-z0-9_-]{43})")
        private val MANUAL_PAIRING_REGEX = Regex("([0-9.]+):([0-9]{1,5})(?:/|\\s+)([A-Za-z0-9_-]{43}=?)")
        private val CHALLENGE_REGEX = Regex("[a-f0-9]{32}")

        fun parseQr(payload: String): QrTransfer? {
            val match = QR_REGEX.matchEntire(payload.trim()) ?: return null
            val (kind, direction, code) = match.destructured
            val parsed = parseCanonicalPairing(code) ?: return null
            return QrTransfer(parsed.code, direction == "desktop", kind == "state")
        }

        /**
         * Parses a manual pairing code in any of the user-facing formats:
         * - `host:43179/secret` (desktop canonical format)
         * - `host:43179 secret` (whitespace-separated)
         * - `gbastudio://host:43179/secret` or `gbastudio://sync/host:43179/secret`
         * - `http(s)://host:43179/secret`
         * - Full QR string `gba-studio-(sync|state)/1/(phone|desktop)/host:43179/secret`
         */
        fun parseManualPairing(input: String): Pairing? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null

            parseQr(trimmed)?.let { return parseCanonicalPairing(it.code) }

            var body = when {
                trimmed.startsWith("gbastudio://", ignoreCase = true) -> trimmed.substring("gbastudio://".length)
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed.substring("http://".length)
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed.substring("https://".length)
                else -> trimmed
            }.trim().trimEnd('/')

            val queryIndex = body.indexOfAny(charArrayOf('?', '#'))
            if (queryIndex >= 0) body = body.substring(0, queryIndex).trimEnd('/')

            if (body.startsWith("sync/", ignoreCase = true)) {
                body = body.substring("sync/".length)
            } else if (body.startsWith("state/", ignoreCase = true)) {
                body = body.substring("state/".length)
            }

            val match = MANUAL_PAIRING_REGEX.matchEntire(body) ?: return null
            val (host, portStr, rawSecret) = match.destructured
            val secret = if (rawSecret.length == 44 && rawSecret.endsWith('=')) rawSecret.dropLast(1) else rawSecret
            return buildPairing(host, portStr, secret)
        }

        private fun parseCanonicalPairing(code: String): Pairing? {
            val match = CANONICAL_PAIRING_REGEX.matchEntire(code.trim()) ?: return null
            val (host, portStr, secret) = match.destructured
            return buildPairing(host, portStr, secret)
        }

        private fun buildPairing(host: String, portStr: String, secret: String): Pairing? {
            val port = portStr.toIntOrNull() ?: return null
            if (port != SYNC_PORT) return null
            val ip = host.split('.').map { it.toIntOrNull() ?: -1 }
            if (ip.size != 4 || ip.any { it !in 0..255 }) return null
            val isPrivateLan = ip[0] == 10 ||
                (ip[0] == 192 && ip[1] == 168) ||
                (ip[0] == 172 && ip[1] in 16..31)
            if (!isPrivateLan) return null
            val key = try {
                Base64.getUrlDecoder().decode(secret)
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (key.size != 32) return null
            return Pairing(host = host, port = port, secret = secret, key = key)
        }

        fun isPortableState(bytes: ByteArray): Boolean {
            if (bytes.size != 0x61000) return false
            val version = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
            return version in 0x01000007..0x0100000B
        }

        fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }
}
