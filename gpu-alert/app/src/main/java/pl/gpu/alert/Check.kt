package pl.gpu.alert

import android.app.*
import android.content.*
import android.net.Uri
import androidx.work.*
import org.json.JSONObject
import java.net.*

const val QUERY = "rx 9070 xt"
private val MATCH = Regex("9070\\s*-?\\s*xt", RegexOption.IGNORE_CASE)
private const val AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36"

data class Offer(val id: String, val title: String, val price: String, val url: String)

private fun get(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 15000
    c.readTimeout = 15000
    c.setRequestProperty("User-Agent", AGENT)
    c.setRequestProperty("Accept-Language", "pl-PL,pl;q=0.9")
    if (c.responseCode != 200) error("HTTP ${c.responseCode}")
    return c.inputStream.bufferedReader().use { it.readText() }
}

private fun olx(): List<Offer> {
    val json = get("https://www.olx.pl/api/v1/offers/?limit=40&sort_by=created_at:desc&query=" + Uri.encode(QUERY))
    val data = JSONObject(json).getJSONArray("data")
    return (0 until data.length()).map { i ->
        val o = data.getJSONObject(i)
        var price = ""
        val params = o.getJSONArray("params")
        for (j in 0 until params.length()) {
            val p = params.getJSONObject(j)
            if (p.getString("key") == "price") price = p.getJSONObject("value").optString("label")
        }
        Offer("olx" + o.getString("id"), o.getString("title"), price, o.getString("url"))
    }
}

private fun vinted(): List<Offer> {
    if (CookieHandler.getDefault() == null) CookieHandler.setDefault(CookieManager())
    get("https://www.vinted.pl/") // pobiera ciasteczka sesji
    val json = get("https://www.vinted.pl/api/v2/catalog/items?per_page=40&order=newest_first&search_text=" + Uri.encode(QUERY))
    val items = JSONObject(json).getJSONArray("items")
    return (0 until items.length()).map { i ->
        val o = items.getJSONObject(i)
        val price = o.optJSONObject("price")?.optString("amount") ?: o.optString("price")
        Offer("vinted" + o.getString("id"), o.getString("title"), "$price zł", o.getString("url"))
    }
}

@Synchronized
fun check(ctx: Context): String {
    val prefs = ctx.getSharedPreferences("seen", Context.MODE_PRIVATE)
    val nm = ctx.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("new", "Nowe ogłoszenia", NotificationManager.IMPORTANCE_HIGH))
    return listOf("OLX" to ::olx, "Vinted" to ::vinted).joinToString("\n") { (name, fetch) ->
        try {
            val offers = fetch().filter { MATCH.containsMatchIn(it.title) }
            val old = prefs.getStringSet(name, null)
            val fresh = if (old == null) emptyList() else offers.filter { it.id !in old }
            fresh.forEach {
                val open = PendingIntent.getActivity(ctx, it.id.hashCode(),
                    Intent(Intent.ACTION_VIEW, Uri.parse(it.url)), PendingIntent.FLAG_IMMUTABLE)
                nm.notify(it.id.hashCode(), Notification.Builder(ctx, "new")
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("$name: ${it.price}").setContentText(it.title)
                    .setContentIntent(open).setAutoCancel(true).build())
            }
            if (offers.isNotEmpty()) prefs.edit().putStringSet(name, old.orEmpty() + offers.map { it.id }).apply()
            "$name: pasujące ${offers.size}, nowe ${fresh.size}"
        } catch (e: Exception) {
            "$name: błąd (${e.message})"
        }
    }
}

class CheckWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        check(applicationContext)
        return Result.success()
    }
}
