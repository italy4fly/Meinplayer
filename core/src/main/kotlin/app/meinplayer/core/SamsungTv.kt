package app.meinplayer.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64
import java.util.concurrent.TimeUnit

data class SamsungInfo(
    val id: String, val name: String, val model: String?, val host: String, val mac: String?,
    /** Neuere Geräte verschlüsseln und merken sich die Erlaubnis mit einem Schlüssel. */
    val secure: Boolean,
    /** „The Frame“ geht bei kurzem Druck nur in den Bildermodus. */
    val frame: Boolean,
    /** null: Das Gerät verrät es nicht. */
    val on: Boolean?,
)

/** Samsung-Fernseher ab 2016 über ihre eigene Fernsteuerung im WLAN. Beim ersten Mal fragt der Fernseher um Erlaubnis. */
class SamsungTv(
    http: OkHttpClient, private val host: String, private val mac: String?, private var token: String?,
    private val port: Int = 8001, private val securePort: Int = 8002, private val onToken: (String) -> Unit,
) : TvLink {
    private val client = client(http)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var broken = false
    private var usedAt = 0L
    private var wokenAt = 0L

    /** Fragt um Erlaubnis. Wartet, bis jemand am Fernseher „Zulassen“ gewählt hat. */
    suspend fun allow() { open(info(client, host, port) ?: throw TvProblem(TvProblem.Reason.UNREACHABLE)) }

    override suspend fun press(key: TvKey) {
        send("Click", when (key) { TvKey.VOLUME_UP -> "KEY_VOLUP"; TvKey.VOLUME_DOWN -> "KEY_VOLDOWN"; TvKey.MUTE -> "KEY_MUTE" })
    }

    override suspend fun power(off: Boolean) {
        val info = info(client, host, port)
        when {
            info == null -> {
                if (off || mac == null) throw TvProblem(TvProblem.Reason.UNREACHABLE)
                wokenAt = System.nanoTime()
                withContext(Dispatchers.IO) { wakeOnLan(mac, listOf("255.255.255.255", host.substringBeforeLast('.') + ".255", host)) }
            }
            off && info.on == false -> Unit
            // Gerade geweckt und nun da: Ein ungeduldiger zweiter Druck soll ihn nicht wieder ausschalten.
            !off && info.on != false && wokenAt != 0L && System.nanoTime() - wokenAt < 10_000_000_000 -> Unit
            info.frame && info.on != false -> { send("Press", "KEY_POWER", info); delay(3_500); send("Release", "KEY_POWER", info) }
            else -> send("Click", "KEY_POWER", info)
        }
    }

    /** Lässt den letzten Tastendruck noch hinaus. */
    override fun close() { socket?.let { if (broken || !it.close(1000, null)) it.cancel() }; socket = null }

    private suspend fun send(action: String, key: String, known: SamsungInfo? = null) {
        // Nach einer Pause ist die alte Verbindung womöglich tot, ohne dass es jemand gemerkt hat.
        if (broken || System.nanoTime() - usedAt > 20_000_000_000) close()
        val message = """{"method":"ms.remote.control","params":{"Cmd":"$action","DataOfCmd":"$key","Option":"false","TypeOfRemote":"SendRemoteKey"}}"""
        val target = socket ?: open(known ?: info(client, host, port) ?: throw TvProblem(TvProblem.Reason.UNREACHABLE))
        if (!target.send(message)) { close(); throw TvProblem(TvProblem.Reason.UNREACHABLE) }
        usedAt = System.nanoTime()
    }

    private suspend fun open(info: SamsungInfo): WebSocket {
        close()
        broken = false
        val url = HttpUrl.Builder().scheme(if (info.secure) "https" else "http").host(host).port(if (info.secure) securePort else port)
            .addPathSegments("api/v2/channels/samsung.remote.control")
            .addQueryParameter("name", Base64.getEncoder().encodeToString("Fernbedienung".toByteArray()))
            .apply { token?.let { addQueryParameter("token", it) } }.build()
        val allowed = CompletableDeferred<Unit>()
        val mine = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                when (message.text("event")) {
                    "ms.channel.connect" -> {
                        (message["data"] as? JsonObject)?.text("token")?.let { if (it != token) { token = it; onToken(it) } }
                        allowed.complete(Unit)
                    }
                    "ms.channel.unauthorized", "ms.channel.timeOut" -> allowed.completeExceptionally(TvProblem(TvProblem.Reason.NOT_ALLOWED))
                }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); ended(webSocket, null) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = ended(webSocket, t)
            private fun ended(which: WebSocket, t: Throwable?) {
                if (socket === which) broken = true
                allowed.completeExceptionally(TvProblem(TvProblem.Reason.UNREACHABLE, t))
            }
        })
        try {
            withTimeoutOrNull(40_000) { allowed.await() } ?: throw TvProblem(TvProblem.Reason.NOT_ALLOWED)
        } catch (e: Throwable) {
            mine.cancel()
            throw e
        }
        socket = mine
        usedAt = System.nanoTime()
        return mine
    }

    companion object {
        private fun client(http: OkHttpClient) = http.newBuilder()
            .connectionSpecs(listOf(ConnectionSpec.COMPATIBLE_TLS, ConnectionSpec.CLEARTEXT))
            .sslSocketFactory(LocalTls.context().socketFactory, LocalTls.trust).hostnameVerifier { _, _ -> true }
            .connectTimeout(3, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).build()

        /** Alle Samsung-Fernseher im selben Netz. Sie müssen eingeschaltet sein. */
        suspend fun find(http: OkHttpClient, own: String, port: Int = 8001): List<SamsungInfo> = coroutineScope {
            val net = own.substringBeforeLast('.')
            val client = client(http)
            val many = Dispatchers.IO.limitedParallelism(64)
            (1..254).map { "$net.$it" }.filter { it != own }.map { host ->
                async(many) {
                    val open = runCatching { Socket().use { it.connect(InetSocketAddress(host, port), 1_000) } }.isSuccess
                    if (open) info(client, host, port) else null
                }
            }.awaitAll().filterNotNull()
        }

        internal suspend fun info(client: OkHttpClient, host: String, port: Int): SamsungInfo? = withContext(Dispatchers.IO) {
            runCatching {
                val url = HttpUrl.Builder().scheme("http").host(host).port(port).addPathSegments("api/v2/").build()
                // Der Fernseher legt nach der Antwort auf; eine aufgehobene Verbindung wäre beim nächsten Mal tot.
                client.newCall(Request.Builder().url(url).header("Connection", "close").build()).execute().use { parse(it.body.string(), host) }
            }.getOrNull()
        }

        internal fun parse(json: String, host: String): SamsungInfo? {
            val device = (Json.parseToJsonElement(json) as? JsonObject)?.get("device") as? JsonObject ?: return null
            // Auch Kühlschränke und Lautsprecher antworten hier.
            if (device.text("type")?.contains("TV", true) == false) return null
            val model = device.text("modelName")
            return SamsungInfo(
                id = device.text("id") ?: device.text("duid") ?: host,
                name = device.text("name")?.removePrefix("[TV]")?.trim()?.ifBlank { null } ?: "Samsung-Fernseher",
                model = model, host = host, mac = device.text("wifiMac")?.takeIf { it.count { c -> c == ':' } == 5 },
                secure = device.text("TokenAuthSupport") == "true", frame = device.text("FrameTVSupport") == "true",
                on = device.text("PowerState")?.let { it == "on" },
            )
        }

        private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    }
}
