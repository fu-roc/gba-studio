package com.gbastudio.android.data

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class SaveSyncClient(context: Context) {
    private val preferences = context.getSharedPreferences("save-sync", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    data class Reply(val status: String, val data: ByteArray?)
    data class QrTransfer(val code: String, val toComputer: Boolean, val state: Boolean)

    private data class Pairing(val host: String, val port: Int, val key: ByteArray)

    fun savedCode(): String = preferences.getString("computer", "").orEmpty()

    fun readQr(payload: String): QrTransfer? {
        val match = Regex("gba-studio-(sync|state)/1/(phone|desktop)/(.+)").matchEntire(payload.trim()) ?: return null
        val (kind, direction, code) = match.destructured
        try { pairing(code) } catch (_: IOException) { return null }
        return QrTransfer(code, direction == "desktop", kind == "state")
    }

    fun base(code: String, rom: String): String = preferences.getString(baseKey(code, rom), "").orEmpty()

    fun remember(code: String, rom: String, bytes: ByteArray) {
        preferences.edit().putString("computer", code.trim())
            .putString(baseKey(code, rom), digest(bytes)).apply()
    }

    private fun baseKey(code: String, rom: String): String = "${digest(pairing(code).key)}/$rom"

    private fun pairing(code: String): Pairing {
        val match = Regex("([0-9.]+):([0-9]{1,5})/([A-Za-z0-9_-]{43})").matchEntire(code.trim())
            ?: throw IOException("Invalid pairing address")
        val (host, port, secret) = match.destructured
        val ip = host.split('.').map { it.toIntOrNull() ?: -1 }
        if (ip.size != 4 || ip.any { it !in 0..255 } ||
            !(ip[0] == 10 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31) ||
            port != "43179"
        ) throw IOException("Invalid LAN address")
        return Pairing(host, port.toInt(), Base64.decode(secret, URL_FLAGS))
    }

    fun request(code: String, rom: String, action: String, data: ByteArray? = null, state: Boolean = false): Reply {
        val pairing = pairing(code)
        val request = JSONObject().put("rom", rom).put("action", action)
        if (state) request.put("kind", "state")
        if (action == "upload" && data != null) {
            request.put("data", Base64.encodeToString(data, Base64.NO_WRAP))
            if (!state) request.put("base", base(code, rom))
        }
        if (action == "done" && data != null) request.put("data", digest(data))
        Socket().use { socket ->
            socket.connect(InetSocketAddress(pairing.host, pairing.port), 5000)
            socket.soTimeout = if (action == "upload") 120_000 else 10_000
            val input = socket.getInputStream().buffered()
            val challenge = input.readLineBounded(32)
            if (!Regex("[a-f0-9]{32}").matches(challenge)) throw IOException("Invalid sync challenge")
            val iv = ByteArray(12).also(random::nextBytes)
            val encrypt = cipher(Cipher.ENCRYPT_MODE, pairing.key, iv, "request", challenge)
            val encrypted = encrypt.doFinal(request.toString().toByteArray(Charsets.UTF_8))
            // Node sends the GCM tag before its ciphertext, while JCA appends it.
            val envelope = iv + encrypted.copyOfRange(encrypted.size - 16, encrypted.size) +
                encrypted.copyOfRange(0, encrypted.size - 16)
            socket.getOutputStream().apply {
                write(Base64.encode(envelope, URL_FLAGS))
                write('\n'.code)
                flush()
            }
            val reply = Base64.decode(input.readLineBounded(768 * 1024), URL_FLAGS)
            if (reply.size < 28) throw IOException("Invalid sync response")
            val decrypt = cipher(Cipher.DECRYPT_MODE, pairing.key, reply.copyOfRange(0, 12), "response", challenge)
            val plain = decrypt.doFinal(reply.copyOfRange(28, reply.size) + reply.copyOfRange(12, 28))
            val response = JSONObject(plain.toString(Charsets.UTF_8))
            val bytes = if (response.has("data")) Base64.decode(response.getString("data"), Base64.DEFAULT) else null
            if (bytes != null && (if (state) !isPortableState(bytes) else bytes.size !in SaveStore.gbaBatterySizes)) {
                throw IOException("Invalid GBA save")
            }
            return Reply(response.getString("status"), bytes)
        }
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
        private const val URL_FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING

        fun isPortableState(bytes: ByteArray): Boolean {
            if (bytes.size != 0x61000) return false
            val version = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
            return version in 0x01000007..0x0100000B
        }

        fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }
}
