package io.github.khaliltabbal.tabbalia

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The server's answers. Everything in them that matters is encrypted. */
data class Joined(val family: String, val device: String, val token: String, val payload: String)

data class RemotePhone(val id: String, val state: String?)

data class RemoteFamily(val generation: Int, val phones: List<RemotePhone>, val newKeys: Map<Int, String>)

/** The invitation is used or expired, or this phone was removed from the family. */
class RefusedException : IOException("refused")

/** The family changed in the meantime: read it again. */
class OutdatedException : IOException("outdated")

/** Requests described in docs/family-tracking.md. Each one waits for the network: never call them on the main thread. */
interface FamilyServer {
    fun join(invite: String): Joined
    fun family(token: String): RemoteFamily
    fun publish(token: String, generation: Int, state: String)
    fun invite(token: String, payload: String, seconds: Long): String
    fun remove(token: String, generation: Int, phones: List<String>, keys: Map<String, String>)
    fun leave(token: String)
}

class HttpFamilyServer(private val address: String) : FamilyServer {
    override fun join(invite: String): Joined =
        call("POST", "/v1/join", null, json("invite" to invite)) {
            Joined(getString("family"), getString("device"), getString("token"), getString("payload"))
        }

    override fun family(token: String): RemoteFamily = call("GET", "/v1/family", token) {
        RemoteFamily(
            getInt("generation"),
            getJSONArray("devices").objects().map { RemotePhone(it.getString("id"), it.textOrNull("state")) },
            getJSONArray("keys").objects().associate { it.getInt("generation") to it.getString("blob") },
        )
    }

    override fun publish(token: String, generation: Int, state: String) =
        call("PUT", "/v1/state", token, json("generation" to generation, "state" to state)) {}

    override fun invite(token: String, payload: String, seconds: Long): String =
        call("POST", "/v1/invites", token, json("payload" to payload, "seconds" to seconds)) { getString("invite") }

    override fun remove(token: String, generation: Int, phones: List<String>, keys: Map<String, String>) = call(
        "POST",
        "/v1/removals",
        token,
        json("generation" to generation, "remove" to JSONArray(phones), "keys" to JSONObject(keys)),
    ) {}

    override fun leave(token: String) = call("DELETE", "/v1/self", token) {}

    private fun <T> call(method: String, path: String, token: String?, body: JSONObject? = null, read: JSONObject.() -> T): T {
        val connection = URL(address + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            failure(connection.responseCode)?.let { throw it }
            return JSONObject(connection.inputStream.use { it.readAtMost(MAX_ANSWER) }.decodeToString().ifEmpty { "{}" }).read()
        } catch (e: JSONException) {
            throw IOException("unexpected answer", e)
        } finally {
            connection.disconnect()
        }
    }

    private fun failure(status: Int): IOException? = when (status) {
        HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_NO_CONTENT -> null
        HttpURLConnection.HTTP_UNAUTHORIZED -> RefusedException()
        HttpURLConnection.HTTP_CONFLICT -> OutdatedException()
        else -> IOException("unexpected status $status")
    }

    private companion object {
        const val TIMEOUT_MS = 8_000

        // Ten phones, at 64 KB each.
        const val MAX_ANSWER = 1 shl 20
    }
}

/** Reads everything, or fails beyond [limit] bytes. */
fun InputStream.readAtMost(limit: Int): ByteArray {
    val read = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = read(buffer)
        if (count < 0) return read.toByteArray()
        read.write(buffer, 0, count)
        if (read.size() > limit) throw IOException("answer too long")
    }
}

fun json(vararg values: Pair<String, Any?>) = JSONObject().apply { values.forEach { (name, value) -> put(name, value) } }

fun JSONArray.objects(): List<JSONObject> = List(length(), ::getJSONObject)

fun JSONObject.textOrNull(name: String): String? = if (isNull(name)) null else getString(name)
