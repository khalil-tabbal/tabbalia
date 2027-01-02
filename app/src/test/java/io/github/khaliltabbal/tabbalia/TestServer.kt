package io.github.khaliltabbal.tabbalia

import java.io.File
import java.io.IOException
import java.net.Socket
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Server used by the tests: a simple imitation, or the real one when TABBALIA_REAL_SERVER is "true". */
interface TestServer : FamilyServer {
    /** What "new-family" prints on the real server. */
    fun newFamily(): InviteLink

    /** Cuts the network. */
    var down: Boolean

    /** Everything received, to check that nothing in it can be read. */
    val received: List<String>

    companion object {
        fun create(): TestServer = Watched(if (System.getenv("TABBALIA_REAL_SERVER") == "true") RealServer else ImitationServer())
    }
}

interface Backend : FamilyServer {
    fun newCode(): String
}

private class Watched(private val server: Backend) : TestServer {
    override var down = false
    override val received = mutableListOf<String>()

    override fun newFamily() = InviteLink("localhost", server.newCode(), null)

    private fun <T> online(vararg sent: Any, call: () -> T): T {
        if (down) throw IOException("no network")
        received += sent.map { it.toString() }
        return call()
    }

    override fun join(invite: String) = online(invite) { server.join(invite) }
    override fun family(token: String) = online { server.family(token) }
    override fun publish(token: String, generation: Int, state: String) = online(state) { server.publish(token, generation, state) }
    override fun invite(token: String, payload: String, seconds: Long) = online(payload) { server.invite(token, payload, seconds) }
    override fun remove(token: String, generation: Int, phones: List<String>, keys: Map<String, String>) =
        online(keys) { server.remove(token, generation, phones, keys) }

    override fun leave(token: String) = online { server.leave(token) }
}

/** Same rules as server/store.go, for one family per code. */
private class ImitationServer : Backend {
    private class Phone(val id: String, val family: Group) {
        var state: String? = null
        val keys = sortedMapOf<Int, String>()
    }

    private class Group(val id: String = random()) {
        var generation = 1
        val phones = mutableMapOf<String, Phone>()
    }

    private val invites = mutableMapOf<String, Pair<Group, String>>()
    private val tokens = mutableMapOf<String, Phone>()

    override fun newCode() = random().also { invites[it] = Group() to "" }

    override fun join(invite: String): Joined {
        val (family, payload) = invites.remove(invite) ?: throw RefusedException()
        val phone = Phone(random(), family)
        val token = random()
        family.phones[phone.id] = phone
        tokens[token] = phone
        return Joined(family.id, phone.id, token, payload)
    }

    private fun phone(token: String) = tokens[token] ?: throw RefusedException()

    private fun current(token: String, generation: Int) = phone(token).also { if (it.family.generation != generation) throw OutdatedException() }

    override fun family(token: String) = phone(token).run {
        RemoteFamily(family.generation, family.phones.values.map { RemotePhone(it.id, it.state) }, keys.toMap())
    }

    override fun publish(token: String, generation: Int, state: String) {
        val phone = current(token, generation)
        phone.state = state
        phone.keys.clear()
    }

    override fun invite(token: String, payload: String, seconds: Long) = random().also { invites[it] = phone(token).family to payload }

    override fun remove(token: String, generation: Int, phones: List<String>, keys: Map<String, String>) {
        val family = current(token, generation).family
        if (family.phones.keys - phones.toSet() != keys.keys) throw OutdatedException()
        phones.forEach { family.phones.remove(it) }
        tokens.values.removeAll { it.id in phones }
        invites.values.removeAll { it.first == family }
        family.generation++
        keys.forEach { (id, blob) -> family.phones.getValue(id).keys[family.generation] = blob }
    }

    override fun leave(token: String) {
        tokens.remove(token)?.let { it.family.phones.remove(it.id) }
    }

    private companion object {
        fun random() = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "").take(43)
    }
}

/** The program of the server/ folder, started once for all the tests. It needs Go. */
private object RealServer : Backend {
    private const val ADDRESS = "http://127.0.0.1:8080"
    private val data = Files.createTempDirectory("tabbalia").toFile()
    private val program = File(data, "server")
    private val http = HttpFamilyServer(ADDRESS)

    init {
        val build = ProcessBuilder("go", "build", "-o", program.path, ".").directory(File("../server")).inheritIO().start()
        check(build.waitFor(5, TimeUnit.MINUTES) && build.exitValue() == 0) { "the server does not build" }
        val server = start("serve").inheritIO().start()
        Runtime.getRuntime().addShutdownHook(Thread { server.destroy() })
        val deadline = System.currentTimeMillis() + 10_000
        while (!isReady() && System.currentTimeMillis() < deadline) Thread.sleep(100)
    }

    private fun isReady() = try {
        Socket("127.0.0.1", 8080).close()
        true
    } catch (_: IOException) {
        false
    }

    private fun start(command: String) = ProcessBuilder(program.path, command).apply {
        environment() += mapOf("TABBALIA_DATA" to data.path, "TABBALIA_DOMAIN" to "localhost", "TABBALIA_BEHIND_PROXY" to "true")
    }

    override fun newCode(): String {
        val printed = start("new-family").start().inputStream.bufferedReader().readText()
        return InviteLink.parse(printed.lines().last { it.startsWith("https://") })!!.invite
    }

    override fun join(invite: String) = http.join(invite)
    override fun family(token: String) = http.family(token)
    override fun publish(token: String, generation: Int, state: String) = http.publish(token, generation, state)
    override fun invite(token: String, payload: String, seconds: Long) = http.invite(token, payload, seconds)
    override fun remove(token: String, generation: Int, phones: List<String>, keys: Map<String, String>) =
        http.remove(token, generation, phones, keys)

    override fun leave(token: String) = http.leave(token)
}
