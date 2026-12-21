package app.iris

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.provider.Settings
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.PrivateStore
import app.iris.enginebridge.Writer
import app.iris.settings.Preferences
import app.iris.settings.UiEvent
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val address = Regex("[0-9]{1,3}(?:[.][0-9]{1,3}){3}")
private val v6 = Regex("[0-9a-fA-F:]+")
private val paths = setOf("", "/", "/v1", "/v1/", "/v1/chat/completions")
private const val MAX_OCTET = 255
private const val MAX_PORT = 65535
private const val PREFIX_MASK = 0xfe
private const val PRIVATE_V6 = 0xfc

internal fun localUrl(text: String): Boolean = try {
    val uri = URI(text)
    val host = uri.host.orEmpty().removeSurrounding("[", "]")
    val allowed = uri.scheme in setOf("http", "https") && uri.rawUserInfo == null &&
        uri.rawQuery == null && uri.rawFragment == null && uri.rawPath in paths &&
        (uri.port == -1 || uri.port in 1..MAX_PORT)
    allowed && privateIp(host)
} catch (_: URISyntaxException) {
    false
} catch (_: UnknownHostException) {
    false
}

private fun privateIp(host: String): Boolean {
    val ipv4 = address.matches(host) && host.split('.').all {
        it.toIntOrNull() in 0..MAX_OCTET && (it == "0" || it.first() != '0')
    }
    if (!ipv4 && !(host.contains(':') && v6.matches(host))) return false
    val ip = InetAddress.getByName(host)
    val lan = if (ipv4) {
        ip.isSiteLocalAddress
    } else {
        ip.address.first().toInt() and PREFIX_MASK == PRIVATE_V6
    }
    return ip.isLoopbackAddress || lan
}

suspend fun PrivateStore.preferences(audit: String): Preferences {
    val prefs = list("prefs")
    val server = JSONObject(prefs["server"] ?: "{}")
    val url = server.optString("url")
    val model = server.optString("model")
    return Preferences(
        theme = prefs["theme"] ?: "System",
        url = url,
        model = model,
        enabled = server.optBoolean("enabled") && model.isNotBlank() && localUrl(url),
        audit = audit,
        quick = prefs["quick"] != "false"
    )
}

suspend fun PrivateStore.connect(event: UiEvent.Connect) {
    require(!event.enabled || (localUrl(event.url) && event.model.isNotBlank()))
    val json = JSONObject().put("url", event.url).put("model", event.model)
        .put("enabled", event.enabled)
    put("prefs", "server", json.toString())
}

private fun traffic(): Long? {
    val uid = Process.myUid()
    val tx = TrafficStats.getUidTxBytes(uid)
    val rx = TrafficStats.getUidRxBytes(uid)
    return if (tx >= 0 && rx >= 0) tx + rx else null
}

private fun Context.airplane() =
    Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

suspend fun Context.offlineAudit(writer: Writer, engine: IrisEngine): String =
    withContext(Dispatchers.IO) {
        val offline = airplane()
        val start = traffic()
        writer.prepare()
        val ok = engine.selfTest()
        val end = traffic()
        val delta = if (start == null || end == null || end < start) {
            "App byte counters unavailable"
        } else {
            "App traffic during test · ${end - start} bytes"
        }
        val radio = if (offline && airplane()) "Airplane mode on" else "Airplane mode unconfirmed"
        val result = if (ok) "Grammar and mention passed" else "Unexpected model result"
        "$result · $radio · $delta. Counts include concurrent downloads."
    }
