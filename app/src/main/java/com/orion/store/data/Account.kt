package com.orion.store.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64

/**
 * The AppStoops account, polls and the message thread with the team: the rules and the shapes, no network and no Android.
 * Sign-in is WorkOS AuthKit with PKCE, as in the AppStoops app people have today: the browser signs the person in and comes
 * back with a one-time code, which is swapped for tokens. No secret lives in the app.
 */
object AccountRules {
    const val CLIENT_ID = "client_01M6S18G2Q2EQKF567FNPNPSBV"
    /** The address WorkOS sends the browser back to. It is the one already registered for AppStoops. */
    const val REDIRECT = "com.appstoops.app://auth/callback"
    const val API = "https://api.workos.com"
    /** A sign-in that was started longer ago than this is refused when the browser comes back. */
    const val SIGN_IN_WINDOW = 20 * 60 * 1000L

    private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun random(bytes: Int): String = b64(ByteArray(bytes).also { java.security.SecureRandom().nextBytes(it) })
    fun challenge(verifier: String): String = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    fun authorizeUrl(verifier: String, state: String, signUp: Boolean = false, api: String = API): String {
        fun e(s: String) = URLEncoder.encode(s, "UTF-8")
        return "$api/user_management/authorize?client_id=${e(CLIENT_ID)}&redirect_uri=${e(REDIRECT)}&response_type=code&provider=authkit" +
            "&code_challenge=${challenge(verifier)}&code_challenge_method=S256&state=${e(state)}${if (signUp) "&screen_hint=sign-up" else ""}"
    }

    fun isCallback(scheme: String?, host: String?, path: String?) = scheme == "com.appstoops.app" && host == "auth" && path?.startsWith("/callback") == true

    /** Why a returning sign-in is refused, or null when it is the one this phone started. */
    fun refuse(code: String?, state: String?, error: String?, savedState: String, verifier: String, started: Long, now: Long): Refusal? = when {
        error != null && code == null -> Refusal.CANCELLED
        code.isNullOrEmpty() || state.isNullOrEmpty() || savedState.isEmpty() || verifier.isEmpty() -> Refusal.EXPIRED
        !MessageDigest.isEqual(state.toByteArray(), savedState.toByteArray()) || now - started > SIGN_IN_WINDOW -> Refusal.EXPIRED
        else -> null
    }
    enum class Refusal { CANCELLED, EXPIRED }

    /** When a token stops working (ms), read from the token itself; 0 when it cannot be read. */
    fun expiry(jwt: String): Long = runCatching {
        val p = jwt.split(".")[1]
        (json.parseToJsonElement(String(Base64.getUrlDecoder().decode(p + "=".repeat((4 - p.length % 4) % 4)))) as JsonObject)["exp"]?.let { (it as JsonPrimitive).longOrNull }?.times(1000) ?: 0
    }.getOrDefault(0)

    /** The name to show: first and last name, else the part of the address before the @. */
    fun displayName(first: String, last: String, email: String) = "$first $last".trim().ifEmpty { email.substringBefore('@', "") }

    /** The id the team's messages are filed under and reply notices are sent to: 22 letters, digits, - or _. */
    fun phoneId(): String = random(16).take(22)
    fun okPhoneId(s: String) = Regex("^[A-Za-z0-9_-]{22}$").matches(s)
}

@Serializable data class PollOption(val id: String, val text: String, val votes: Int? = null)
@Serializable data class Poll(
    val id: String, val question: String, val options: List<PollOption>, val ends: Long = 0, val open: Boolean = false,
    /** This account already voted. Nobody, the site included, keeps which answer. */
    val mine: Boolean = false,
    /** The numbers may be shown. */
    val results: Boolean = false, val total: Int = 0, val published: Boolean = false, val note: String = "",
)

/** Favorites that follow the account: this phone's list, the account's list, and what both agreed on last time. */
object FavSync {
    /**
     * [local] and [server] are app ids; [base] is what was in step last time. Something added on either side is added,
     * something removed on either side since [base] is removed. A phone that never synced ([base] empty) only adds.
     */
    fun merge(local: List<String>, server: List<String>, base: List<String>): List<String> {
        val gone = base.filter { it !in server }.toSet()
        return (local.filter { it !in gone } + server.filter { it !in base || it in local }).distinct()
    }
}

object Polls {
    private fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.n(k: String) = (get(k) as? JsonPrimitive)?.longOrNull
    private fun JsonObject.b(k: String) = (get(k) as? JsonPrimitive)?.booleanOrNull == true

    fun one(o: JsonObject): Poll? {
        val opts = (o["opts"] as? JsonArray).orEmpty().mapNotNull { e -> (e as? JsonObject)?.let { x -> x.s("id").ifEmpty { null }?.let { PollOption(it, x.s("t"), x.n("n")?.toInt()) } } }
        if (o.s("id").isEmpty() || o.s("q").isEmpty() || opts.size < 2) return null
        return Poll(o.s("id"), o.s("q"), opts, o.n("ends") ?: 0, o.b("open"), o.b("mine"), o.b("results"), o.n("total")?.toInt() ?: 0, o.b("pub"), o.s("note"))
    }
    /** The site's list ({polls: [...]}); open polls first, as the site sends them. */
    fun parse(root: JsonElement?): List<Poll> = ((root as? JsonObject)?.get("polls") as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::one) }

    /** Share of the votes an answer got, 0 to 100. */
    fun percent(p: Poll, o: PollOption): Int = if (p.total <= 0) 0 else Math.round((o.votes ?: 0) * 100f / p.total)
    /** Polls still waiting for this person's vote. */
    fun waiting(l: List<Poll>): Int = l.count { it.open && !it.mine }
}

@Serializable data class TeamMsg(val id: String, val at: Long, val mine: Boolean, val text: String)

object TeamChat {
    const val MAX = 800
    private fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
    fun msg(o: JsonObject): TeamMsg? = o.s("id").ifEmpty { null }?.let { TeamMsg(it, (o["ts"] as? JsonPrimitive)?.longOrNull ?: 0, o.s("from") == "u", o.s("text")) }
    fun parse(root: JsonElement?): List<TeamMsg> = ((root as? JsonObject)?.get("msgs") as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::msg) }
    /** Adds what the site sent to what is on screen: no message twice, oldest first, the last 400 kept. */
    fun merge(have: List<TeamMsg>, more: List<TeamMsg>): List<TeamMsg> = (have + more).distinctBy { it.id }.sortedBy { it.at }.takeLast(400)
    /** Replies from the team that came after the person last looked. */
    fun unread(l: List<TeamMsg>, seen: Long): Int = l.count { !it.mine && it.at > seen }
    fun clean(text: String): String = text.trim().take(MAX)
}
