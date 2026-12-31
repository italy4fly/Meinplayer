package app.meinplayer

import app.meinplayer.core.CategoryRule
import app.meinplayer.core.ChannelView
import app.meinplayer.core.Credentials
import app.meinplayer.core.Grant
import app.meinplayer.core.HomeLink
import app.meinplayer.core.KidsAccess
import app.meinplayer.data.Family
import app.meinplayer.data.LoginStore
import app.meinplayer.data.Look
import app.meinplayer.data.Marks
import app.meinplayer.data.PinHash
import app.meinplayer.data.Profile
import app.meinplayer.data.Progress
import app.meinplayer.data.Reply
import app.meinplayer.data.Settings
import app.meinplayer.data.Shared
import app.meinplayer.data.SharedLogins
import app.meinplayer.data.Sync
import app.meinplayer.data.UserData
import app.meinplayer.data.UserStore
import app.meinplayer.data.Vault
import app.meinplayer.data.Watch
import app.meinplayer.data.shared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

/** Was 4.7 und der PC im Heimnetz wirklich sagen, vor 4.8 aufgezeichnet und seither unverändert. Alles darin ist erfunden. */
class Frozen47Test {
    @get:Rule val folder = TemporaryFolder()
    private fun file(name: String) = javaClass.getResourceAsStream("/abgleich-4.7/$name")!!.use { it.readBytes() }

    @Test fun `Profile und Zugaenge bleiben Byte fuer Byte gleich`() {
        val shared = file("shared.json"); val logins = file("logins.json")
        assertEquals(String(shared), String(Shared.of(shared).bytes())); assertEquals(String(logins), String(SharedLogins.of(logins).bytes()))
        assertEquals(String(shared), String(FAMILY.shared(0).bytes()))
        val hello = Json.parseToJsonElement(String(file("hello.json"))).jsonObject
        assertEquals("\"${HomeLink.digest(shared)}\"", hello.getValue("digest").toString()); assertEquals("\"${HomeLink.digest(logins)}\"", hello.getValue("logins").toString())
    }

    /** Ein Gerät ohne Spielbuch grüsst weiterhin genau wie 4.7: Der PC bleibt, wie er ist. */
    @Test fun `ohne Spielbuch ist der Gruss derselbe`() {
        val (hello, shared, logins) = record(watch = true)
        fun fields(b: ByteArray) = Json.parseToJsonElement(String(b)).jsonObject.keys
        assertEquals(fields(file("hello.json")), fields(hello)); assertEquals(String(file("logins.json")), String(logins))
        assertTrue(Shared.of(shared).profiles.map { it.id } == Shared.of(file("shared.json")).profiles.map { it.id })
        assertEquals(fields(file("hello-pc.json")), fields(record(watch = false).first()))
    }

    /** Ruft ein echtes Gerät an und schreibt mit, was es sagt: Gruss, Profile, Zugänge. */
    private fun record(watch: Boolean): List<ByteArray> {
        val dir = folder.newFolder(); val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); val port = if (watch) 18_880 else 18_881
        File(dir, "family.json").writeText(Json.encodeToString(FAMILY)); File(dir, "geraete.json").writeText("""{"id":"probe-geraet"}""")
        val logins = LoginStore(Vault(dir), clock = { T }).also { it.open(); it.put(Credentials("http://tv.example", "anna", "geheim")); it.share(true) }
        val user = UserStore(dir, scope)
        val sync = Sync(dir, user, scope, if (watch) "Fernseher (Probe)" else "PC (PROBE)", canHost = true, port = port, logins = logins, version = if (watch) "4.7" else "3.2")
        if (watch) sync.watch = Watch { _, _ -> Reply() }
        sync.start(); Thread.sleep(500)
        val said = ArrayList<ByteArray>()
        HomeLink.call("127.0.0.1", port, KEY) { line ->
            line.write("""{"device":{"id":"anrufer","name":"Handy (Probe)"},"digest":"","logins":"","share":true,"shareMark":1}""".toByteArray())
            said += line.read()!!
            line.write(user.family.value.shared().bytes()); said += line.read()!!
            line.write(logins.shared()!!.bytes()); said += line.read()!!
        }
        sync.stop()
        return said
    }

    private companion object {
        /** Anfang Dezember 2026. */
        const val T = 1_796_100_000_000L
        val KEY = ByteArray(32) { it.toByte() }
        val FAMILY = Family(
            activeId = "p0000001", link = Base64.getEncoder().encodeToString(KEY), removed = mapOf("p0000009" to T - 5), ruleMarks = mapOf("LIVE:5" to T, "MOVIE:7" to T - 1), rules = mapOf("LIVE:5" to CategoryRule.SHOW, "MOVIE:7" to CategoryRule.HIDE),
            pin = PinHash("c2Fseg==", "cHJvYmU="), pinMark = T,
            profiles = listOf(
                Profile("p0000001", "Anna", 2, look = Look(1, 2, 3), marks = Marks(mapOf("live:zdf" to T, "movie:3" to T - 1), mapOf("rtl" to T), mapOf("movie:8" to T), mapOf("zdf" to T), mapOf("movie:4" to T), T, T), data = UserData(
                    listOf("live:zdf"), listOf("rtl"), mapOf("episode:101" to Progress(60_000, 2_700_000, T, 7, 1, 3, "Der Anfang", "mkv"), "movie:2" to Progress(3_000_000, 8_000_000, T - 9)),
                    variants = mapOf("zdf" to 12), hiddenSeries = mapOf(9 to T), settings = Settings(autoNext = false), views = listOf(ChannelView("zdf", T / 1000, 1800)), dismissed = listOf("movie:8"))),
                Profile("p0000002", "Mia", 4, child = true, access = KidsAccess(listOf(Grant("MOVIE:23", "Kinderfilme")), listOf(Grant("movie:52", "der kleine drache")), listOf(Grant("movie:53", "nachts")), confirmed = true), marks = Marks(access = T, settings = 1, look = 1)),
            ),
        )
    }
}
