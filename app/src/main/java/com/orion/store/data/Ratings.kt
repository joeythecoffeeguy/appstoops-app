package com.orion.store.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * AppStoops star ratings and download counts.
 * The site keeps one rating per phone per app (the phone is a random code, hashed there) and counts downloads over the
 * last 14 days; this file holds the rules and the three small calls.
 */
object Ratings {
    /** Phantom votes that pull a thin average towards [MIDDLE], so one five-star vote does not top the list. */
    const val PHANTOM = 3
    const val MIDDLE = 3.5
    /** Fewest apps a ranked row needs before it is shown. */
    const val ROW_MIN = 3

    /** Ranking score of an app, null when nobody rated it. */
    fun score(app: AppItem): Double? {
        val n = app.ratingCount ?: return null; val avg = app.rating ?: return null
        return if (n <= 0) null else (avg * n + MIDDLE * PHANTOM) / (n + PHANTOM)
    }

    /** Best rated first; apps nobody rated are left out. */
    fun topRated(apps: List<AppItem>): List<AppItem> = apps.mapNotNull { a -> score(a)?.let { a to it } }
        .sortedWith(compareByDescending<Pair<AppItem, Double>> { it.second }.thenByDescending { it.first.ratingCount ?: 0 }).map { it.first }

    /** Most downloaded lately first; apps without a count are left out. */
    fun topDownloaded(apps: List<AppItem>): List<AppItem> = apps.filter { (it.downloadCount ?: 0) > 0 }.sortedByDescending { it.downloadCount }

    /** "4.6" for the app page and list rows. */
    fun label(avg: Double): String = String.format(java.util.Locale.US, "%.1f", avg)

    /** The site's top list ({top: [{name, n}]}) as app id to count. */
    fun topCounts(root: JsonElement?): Map<String, Long> = ((root as? JsonObject)?.get("top") as? JsonArray).orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val id = AppStoops.idOf(o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()); val n = o["n"]?.jsonPrimitive?.longOrNull ?: 0
        if (id.isEmpty() || n <= 0) null else id to n
    }.toMap()

    private val JSON = "application/json".toMediaType()
    private fun post(path: String, body: String): String? = runCatching {
        Net.client.newCall(Request.Builder().url("${AppStoops.SITE}$path").apply { AppStoops.HEADERS.forEach { (k, v) -> header(k, v) } }.post(body.toRequestBody(JSON)).build()).execute().use { r -> if (r.isSuccessful) r.body?.string().orEmpty() else null }
    }.getOrNull()

    /** Sends this phone's stars for an app. Returns the app's new average and count, or null when the site did not take it. */
    fun send(name: String, stars: Int, phone: String): Pair<Double, Int>? {
        val text = post("/api/rate", buildJsonObject { put("name", name); put("stars", stars); put("id", phone) }.toString()) ?: return null
        val r = (runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject)?.get("rating") as? JsonObject ?: return null
        val avg = r["avg"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null
        return avg to (r["n"]?.jsonPrimitive?.longOrNull?.toInt() ?: 1)
    }

    /** "This version works / does not work for me". True when the site counted it. */
    fun worked(name: String, version: String, ok: Boolean): Boolean = post("/api/feedback", buildJsonObject { put("name", name); put("version", version); put("ok", ok) }.toString()) != null

    /** What the site's own assistant said: the answer and the names of the apps it points to. */
    class Answer(val text: String, val apps: List<String>, val refused: Boolean = false)

    /** The site's JSON for a question; a refusal (too many questions today, store paused) carries the site's own words. */
    fun answer(code: Int, body: String): Answer? {
        val o = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
        if (code != 200) return o?.get("error")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() && it != "Slow down" && code != 404 }?.let { Answer(it, emptyList(), true) }
        val text = o?.get("answer")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (text.isEmpty()) return null
        return Answer(text, (o?.get("apps") as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }.take(4))
    }

    /** Asks the site's assistant. [have] is the names of the site's apps on this phone. Null when there was no usable answer. */
    fun ask(q: String, phone: String, have: List<String>): Answer? = runCatching {
        val body = buildJsonObject { put("q", q); put("id", phone); put("have", kotlinx.serialization.json.JsonArray(have.take(60).map { kotlinx.serialization.json.JsonPrimitive(it) })) }.toString()
        Net.client.newCall(Request.Builder().url("${AppStoops.SITE}/api/ask").apply { AppStoops.HEADERS.forEach { (k, v) -> header(k, v) } }.post(body.toRequestBody(JSON)).build()).execute().use { r -> answer(r.code, r.body?.string().orEmpty()) }
    }.getOrNull()

    /** Tells the site one download of this app started (it counts one per phone per app per hour). */
    fun counted(name: String) { post("/api/dl", buildJsonObject { put("name", name) }.toString()) }

    /** The site's most downloaded apps of the last 14 days; empty when it did not answer. */
    suspend fun top(): Map<String, Long> = runCatching { topCounts(json.parseToJsonElement(Net.text("${AppStoops.SITE}/api/top", AppStoops.HEADERS, noStore = true))) }.getOrDefault(emptyMap())
}
