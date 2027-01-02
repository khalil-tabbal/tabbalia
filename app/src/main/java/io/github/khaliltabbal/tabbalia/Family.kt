package io.github.khaliltabbal.tabbalia

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Content of an invitation link or QR code. [key] is null for the phone that starts a family. */
data class InviteLink(val host: String, val invite: String, val key: String?) {
    override fun toString() = "https://$host/join#$invite" + key?.let { ".$it" }.orEmpty()

    companion object {
        private val FORMAT = Regex("""(?:https|tabbalia)://([A-Za-z0-9.-]+(?::\d{1,5})?)/join#([\w-]{43})(?:\.([\w-]{43}))?""")

        fun parse(text: String): InviteLink? = FORMAT.matchEntire(text.trim())?.destructured?.let { (host, invite, key) ->
            InviteLink(host, invite, key.ifEmpty { null })
        }
    }
}

/** What the family screens show. [me] is null without a family. */
data class FamilyState(
    val now: Instant,
    val me: String?,
    val relatives: List<Relative>,
    val alerts: Boolean,
    /** Another phone removed this one. */
    val removed: Boolean,
    /** This phone only follows the others. */
    val follows: Boolean = false,
)

/**
 * Optional link with the other phones of the family. Reminders never wait for it: changes are
 * sent in the background, when there is a network. Without a family, nothing here runs.
 */
class Family(
    private val context: Context,
    private val store: DoseStore,
    private val now: () -> Instant,
    private val myDoses: () -> SharedDoses,
    private val connect: (host: String) -> FamilyServer = { HttpFamilyServer("https://$it") },
) {
    private val versions = MutableStateFlow(0)

    /** Changes each time there is something new to show. */
    val changes: StateFlow<Int> = versions

    /** This phone's place in the family. */
    private data class Membership(
        val host: String,
        val family: String,
        val device: String,
        val token: String,
        val name: String,
        val generation: Int,
        val familyKey: String,
        val phoneKey: String,
    )

    fun state(): FamilyState {
        val me = membership()
        return FamilyState(
            now(),
            me?.name,
            if (me == null) emptyList() else relatives(),
            alerts = store.setting(ALERTS) == ON,
            removed = store.setting(REMOVED) == ON,
            follows = store.use() == Use.FOLLOW,
        )
    }

    fun exists(): Boolean = membership() != null

    fun setAlerts(on: Boolean) {
        store.saveSettings(ALERTS to if (on) ON else "")
        scheduleCheck()
        versions.value++
    }

    /** Uses an invitation. The first phone of a family chooses its [name]; the others receive theirs. */
    @Synchronized
    fun join(link: InviteLink, name: String) {
        check(membership() == null) { "already in a family" }
        val server = connect(link.host)
        val joined = server.join(link.invite)
        val invitation = runCatching { open(link, joined) }.getOrElse {
            // The link lost or changed its key on the way, and the invitation is used up. Do not
            // leave a phone that nobody can read in the family.
            runCatching { server.leave(joined.token) }
            throw RefusedException()
        }
        save(
            Membership(
                link.host,
                joined.family,
                joined.device,
                joined.token,
                invitation?.getString("name") ?: name,
                invitation?.getInt("generation") ?: 1,
                invitation?.getString("key") ?: FamilyKey.create().export(),
                PhoneKey.create().export(),
            ),
            ALERTS to if (invitation?.getBoolean("alerts") != false) ON else "",
            REMOVED to "",
            RELATIVES to "",
        )
        request()
    }

    /** What the inviting phone says; null for the first phone. */
    private fun open(link: InviteLink, joined: Joined): JSONObject? {
        if (link.key != null) return JSONObject(InviteKey(link.key).open(joined.payload))
        require(joined.payload.isEmpty()) { "the link has no key" }
        return null
    }

    /** A link that lets one more phone in, once. [alerts]: whether that phone is told about missed doses. */
    @Synchronized
    fun invite(name: String, alerts: Boolean, lifetime: Duration): InviteLink {
        // The key may have changed since the last exchange.
        exchange()
        val me = membership() ?: throw RefusedException()
        val key = InviteKey.create()
        val payload = key.seal(
            json("name" to name, "alerts" to alerts, "generation" to me.generation, "key" to me.familyKey).toString(),
        )
        return InviteLink(me.host, connect(me.host).invite(me.token, payload, lifetime.seconds), key.text)
    }

    /**
     * Cuts a phone's access and changes the key, in one request. A phone that never sent anything
     * cannot receive the new key: it is removed too.
     */
    @Synchronized
    fun remove(id: String) {
        retryIfOutdated {
            exchange()
            val me = membership() ?: throw RefusedException()
            val (kept, removed) = relatives().partition { it.id != id && it.publicKey != null }
            if (removed.none { it.id == id }) return@retryIfOutdated
            val current = FamilyKey.import(me.familyKey)
            val renewed = current.renewed().export()
            val generation = me.generation + 1
            // This phone too: if it stops right now, it finds the key again on the server.
            val recipients = kept.associate { it.id to it.publicKey!! } + (me.device to PhoneKey.import(me.phoneKey).public)
            val keys = recipients.mapValues { (device, public) ->
                val purpose = me.keyPurpose(device, generation)
                // The outer layer proves that it comes from the family, not from the server.
                current.seal(PhoneKey.sealFor(public, renewed, purpose), purpose)
            }
            connect(me.host).remove(me.token, me.generation, removed.map { it.id }, keys)
            save(me.copy(generation = generation, familyKey = renewed), RELATIVES to kept.toText())
        }
        versions.value++
        request()
    }

    @Synchronized
    fun leave() {
        val me = membership() ?: return
        try {
            connect(me.host).leave(me.token)
        } catch (_: RefusedException) {
            // Already out.
        }
        forget(removed = false)
    }

    /** Sends the doses in the background, as soon as there is a network. */
    fun request() {
        if (exists()) FamilyJob.request(context)
    }

    /** Call it whenever the phone restarts, or its clock changes. */
    fun wake() {
        scheduleCheck()
        request()
    }

    /** Sends this phone's doses and reads the others'. Returns false when it must be tried again later. */
    @Synchronized
    fun sync(): Boolean {
        if (!exists()) return true
        return try {
            exchange()
            true
        } catch (_: RefusedException) {
            forget(removed = true)
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun exchange() {
        retryIfOutdated {
            val me = membership() ?: return@retryIfOutdated
            val server = connect(me.host)
            try {
                // First, because others may be waiting to know.
                publish(server, me)
                read(server, me)
            } catch (e: OutdatedException) {
                read(server, me)
                throw e
            }
        }
        announce()
        scheduleCheck()
        versions.value++
    }

    private fun publish(server: FamilyServer, me: Membership) {
        val state = myDoses().toJson()
            .put("name", me.name)
            .put("publicKey", PhoneKey.import(me.phoneKey).public)
        server.publish(me.token, me.generation, FamilyKey.import(me.familyKey).seal(state.toString(), me.statePurpose(me.device)))
    }

    private fun read(server: FamilyServer, before: Membership) {
        val remote = server.family(before.token)
        val me = withNewKeys(before, remote)
        val key = FamilyKey.import(me.familyKey)
        val known = relatives().associateBy { it.id }
        val relatives = remote.phones.filter { it.id != me.device }.map { phone ->
            val old = known[phone.id] ?: Relative(phone.id)
            val new = phone.state?.let { open(key, it, me.statePurpose(phone.id), old) }
            if (new?.shared == null || isReplay(new.shared, old.shared)) old else new
        }
        save(me, RELATIVES to relatives.toText())
    }

    /** An older message than the last one read. Unless that one came from a clock set in the future. */
    private fun isReplay(new: SharedDoses, old: SharedDoses?) =
        old != null && new.sentAt < old.sentAt && old.sentAt < now() + CLOCK_TOLERANCE

    private fun open(key: FamilyKey, state: String, purpose: String, old: Relative): Relative? = try {
        val json = JSONObject(key.open(state, purpose))
        val shared = json.toSharedDoses()
        old.copy(
            name = json.getString("name").take(MAX_NAME),
            publicKey = json.getString("publicKey"),
            shared = shared,
            // A newcomer's past is not news.
            announced = if (old.shared == null) shared.doses.lastOrNull { it.status == DoseStatus.MISSED }?.at else old.announced,
        )
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: JSONException) {
        null
    }

    /** Applies, in order, the key changes made by other phones. */
    private fun withNewKeys(before: Membership, remote: RemoteFamily): Membership {
        var me = before
        remote.newKeys.toSortedMap().forEach { (generation, sealed) ->
            if (generation != me.generation + 1) return@forEach
            val purpose = me.keyPurpose(me.device, generation)
            val renewed = try {
                PhoneKey.import(me.phoneKey).open(FamilyKey.import(me.familyKey).open(sealed, purpose), purpose)
            } catch (_: GeneralSecurityException) {
                return me
            }
            me = me.copy(generation = generation, familyKey = renewed)
        }
        // A server restored from a backup can be behind: the newest key stays in use.
        return if (remote.generation < me.generation) me.copy(generation = remote.generation) else me
    }

    private fun announce() {
        val now = now()
        val alerts = store.setting(ALERTS) == ON
        val relatives = relatives().map { relative ->
            val missed = relative.toAnnounce(now)
            if (missed.isEmpty()) return@map relative
            if (alerts) MissedNotification.show(context, relative, missed)
            relative.copy(announced = missed.last().at)
        }
        store.saveSettings(RELATIVES to relatives.toText())
    }

    /** Wakes up after the next dose expected from a relative, even in Doze. No push service is needed. */
    private fun scheduleCheck() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val check = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.CHECK_FAMILY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val now = now()
        val next = if (store.setting(ALERTS) == ON) relatives().mapNotNull { it.nextCheck(now) }.minOrNull() else null
        when {
            next == null -> alarms.cancel(check)
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms() ->
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), check)
            else -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toEpochMilli(), check)
        }
    }

    private fun forget(removed: Boolean) {
        store.saveSettings(MEMBERSHIP to "", RELATIVES to "", ALERTS to "", REMOVED to if (removed) ON else "")
        scheduleCheck()
        versions.value++
    }

    /** Two phones can change the family at the same time: the second one starts over. */
    private fun retryIfOutdated(action: () -> Unit) {
        repeat(ATTEMPTS - 1) {
            try {
                return action()
            } catch (_: OutdatedException) {
                // Once more, with what was just read.
            }
        }
        action()
    }

    private fun Membership.statePurpose(device: String) = "state|$family|$device"

    private fun Membership.keyPurpose(device: String, generation: Int) = "key|$family|$device|$generation"

    private fun membership(): Membership? = store.setting(MEMBERSHIP)?.ifEmpty { null }?.let(::JSONObject)?.run {
        Membership(
            getString("host"),
            getString("family"),
            getString("device"),
            getString("token"),
            getString("name"),
            getInt("generation"),
            getString("familyKey"),
            getString("phoneKey"),
        )
    }

    private fun save(me: Membership, vararg others: Pair<String, String>) {
        val text = json(
            "host" to me.host,
            "family" to me.family,
            "device" to me.device,
            "token" to me.token,
            "name" to me.name,
            "generation" to me.generation,
            "familyKey" to me.familyKey,
            "phoneKey" to me.phoneKey,
        ).toString()
        store.saveSettings(MEMBERSHIP to text, *others)
    }

    /** Last known state of each one, readable without a network. */
    private fun relatives(): List<Relative> = store.setting(RELATIVES)?.ifEmpty { null }?.let(::JSONArray)?.objects().orEmpty().map {
        Relative(
            it.getString("id"),
            it.textOrNull("name"),
            it.textOrNull("publicKey"),
            it.optJSONObject("shared")?.toSharedDoses(),
            it.textOrNull("announced")?.let(LocalDateTime::parse),
        )
    }

    private fun List<Relative>.toText() = JSONArray(
        map {
            json(
                "id" to it.id,
                "name" to it.name,
                "publicKey" to it.publicKey,
                "shared" to it.shared?.toJson(),
                "announced" to it.announced?.toString(),
            )
        },
    ).toString()

    companion object {
        const val MAX_NAME = 20

        private val CLOCK_TOLERANCE = Duration.ofMinutes(10)
        private const val ATTEMPTS = 3
        private const val ON = "1"
        private const val MEMBERSHIP = "family"
        private const val RELATIVES = "family_relatives"
        private const val ALERTS = "family_alerts"
        private const val REMOVED = "family_removed"
    }
}
