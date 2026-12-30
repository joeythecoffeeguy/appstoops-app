package com.orion.store.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.orion.store.data.AccountRules
import com.orion.store.data.AppStoops
import com.orion.store.data.Net
import com.orion.store.data.Poll
import com.orion.store.data.Polls
import com.orion.store.ui.Store
import com.orion.store.data.TeamChat
import com.orion.store.data.TeamMsg
import com.orion.store.data.json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The signed-in AppStoops account and the calls made in its name (who am I, polls, messages to the team).
 * Only the long-lived token is kept, encrypted with a key in Android's Keystore; the short-lived one stays in memory.
 * Every call here blocks: use it from a background thread.
 */
object Account {
    /** Tests point this at a stand-in for WorkOS. */
    @Volatile var api = AccountRules.API
    private const val ALIAS = "appstoops_auth_v1"
    private val lock = Any()
    @Volatile private var access = ""; @Volatile private var accessExp = 0L
    private val JSON = "application/json".toMediaType()

    class Reply(val code: Int, val body: JsonObject?) { val ok get() = code in 200..299; fun text(k: String) = (body?.get(k) as? JsonPrimitive)?.contentOrNull.orEmpty() }

    private fun call(url: String, body: String? = null, token: String = "", method: String? = null): Reply = runCatching {
        val b = Request.Builder().url(url)
        if (token.isNotEmpty()) b.header("authorization", "Bearer $token")
        AppStoops.HEADERS.forEach { (k, v) -> b.header(k, v) }
        when { method == "PUT" -> b.put((body ?: "{}").toRequestBody(JSON)); body != null -> b.post(body.toRequestBody(JSON)) }
        Net.client.newCall(b.build()).execute().use { r -> Reply(r.code, runCatching { json.parseToJsonElement(r.body?.string().orEmpty()) as? JsonObject }.getOrNull()) }
    }.getOrElse { Reply(0, null) }

    // region sign-in
    /** Opens the sign-in page in the browser. [after] says where to go when the person is back ("polls", "chat" or ""). */
    fun start(ctx: Context, after: String, signUp: Boolean = false): Boolean {
        val verifier = AccountRules.random(48); val state = AccountRules.random(16)
        Store.settings.update { it.copy(authVerifier = verifier, authState = state, authAfter = after, authStarted = System.currentTimeMillis()) }; Store.settings.save()
        return try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AccountRules.authorizeUrl(verifier, state, signUp, api))).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }
        catch (_: ActivityNotFoundException) { false }
    }

    fun isCallback(u: Uri?) = u != null && AccountRules.isCallback(u.scheme, u.host, u.path)

    enum class Outcome { OK, CANCELLED, EXPIRED, FAILED, OFFLINE }

    /** The browser came back. Checks it is the sign-in this phone started and swaps the code for tokens. Returns the outcome and where to go next. */
    fun finish(u: Uri): Pair<Outcome, String> {
        val s = Store.settings.value; val after = s.authAfter
        Store.settings.update { it.copy(authVerifier = "", authState = "", authAfter = "", authStarted = 0) }; Store.settings.save()   // one try per sign-in
        val code = u.getQueryParameter("code")
        when (AccountRules.refuse(code, u.getQueryParameter("state"), u.getQueryParameter("error"), s.authState, s.authVerifier, s.authStarted, System.currentTimeMillis())) {
            AccountRules.Refusal.CANCELLED -> return Outcome.CANCELLED to after
            AccountRules.Refusal.EXPIRED -> return Outcome.EXPIRED to after
            null -> {}
        }
        val r = call("$api/user_management/authenticate", buildJsonObject { put("client_id", AccountRules.CLIENT_ID); put("grant_type", "authorization_code"); put("code", code); put("code_verifier", s.authVerifier) }.toString())
        if (r.code == 0) return Outcome.OFFLINE to after
        if (!r.ok || r.body == null) return Outcome.FAILED to after
        synchronized(lock) { save(r.body) }
        return Outcome.OK to after
    }

    private fun save(j: JsonObject) {
        val at = (j["access_token"] as? JsonPrimitive)?.contentOrNull.orEmpty(); val rt = (j["refresh_token"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (at.isEmpty() || rt.isEmpty()) return
        val u = j["user"] as? JsonObject
        fun f(k: String) = (u?.get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()
        Store.settings.update { s ->
            if (u == null) s.copy(authRefresh = seal(rt))
            else s.copy(authRefresh = seal(rt), authEmail = f("email"), authName = AccountRules.displayName(f("first_name"), f("last_name"), f("email")), authUid = f("id"))
        }
        Store.settings.save()   // the new long-lived token must be on disk before anything else happens
        access = at; accessExp = AccountRules.expiry(at)
    }

    val signedIn get() = Store.settings.value.authRefresh.isNotEmpty()

    /** A usable token, renewed when it is about to run out; "" when signed out. */
    fun token(force: Boolean = false): String = synchronized(lock) {
        val s = Store.settings.value
        if (s.authRefresh.isEmpty()) { access = ""; return "" }
        if (!force && access.isNotEmpty() && accessExp > System.currentTimeMillis() + 60_000) return access
        val rt = unseal(s.authRefresh)
        if (rt.isEmpty()) { signOut(); return "" }   // the key is gone (for example after a restore): sign in again
        val r = call("$api/user_management/authenticate", buildJsonObject { put("client_id", AccountRules.CLIENT_ID); put("grant_type", "refresh_token"); put("refresh_token", rt) }.toString())
        if (r.ok && r.body != null) { save(r.body); return access }
        if (r.code == 400 || r.code == 401) { signOut(); return "" }   // the sign-in was ended
        if (access.isNotEmpty() && accessExp > System.currentTimeMillis()) access else ""
    }

    fun signOut() = synchronized(lock) {
        Store.settings.update { it.copy(authRefresh = "", authEmail = "", authName = "", authUid = "", authBlocked = false) }; Store.settings.save()
        access = ""; accessExp = 0
    }

    /** A call to the site as the signed-in person; one more try with a renewed token when the site says the token is no good. */
    private fun site(path: String, body: String? = null, method: String? = null): Reply {
        val r = call("${AppStoops.SITE}$path", body, token(), method)
        return if (r.code == 401 && signedIn) call("${AppStoops.SITE}$path", body, token(force = true), method) else r
    }

    /** Asks the site who this is; keeps whether the account is switched off for votes and messages. */
    fun me(): Boolean = favorites() != null

    /** The same call, for what it also carries: the names of the apps this account marked as favorites. Null when the site did not answer. */
    fun favorites(): List<String>? {
        val r = site("/api/me"); if (!r.ok || r.body == null) return null
        val blocked = (r.body["blocked"] as? JsonPrimitive)?.contentOrNull == "true"
        Store.settings.update { it.copy(authBlocked = blocked) }; Store.settings.save()
        return (r.body["favs"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { n -> n.isNotBlank() } }
    }

    /** Saves the account's favorites (app names). */
    fun putFavorites(names: List<String>): Boolean =
        site("/api/me/favs", kotlinx.serialization.json.buildJsonObject { put("favs", kotlinx.serialization.json.JsonArray(names.map { JsonPrimitive(it) })) }.toString(), "PUT").ok

    /** Removes what the site keeps for this account (its saved favorites). The sign-in itself is ended on this phone. */
    fun deleteData(): Boolean = site("/api/me/delete", "{}").ok.also { if (it) signOut() }
    // endregion

    // region polls
    fun polls(): List<Poll>? = site("/api/polls").let { if (it.ok) Polls.parse(it.body) else null }

    /** One vote. Returns the poll as it is now and a line to show when the vote was not taken. */
    fun vote(poll: String, option: String): Pair<Poll?, String> {
        val r = site("/api/polls/vote", buildJsonObject { put("id", poll); put("opt", option) }.toString())
        return (r.body?.get("poll") as? JsonObject)?.let(Polls::one) to (if (r.ok) "" else r.text("error"))
    }
    // endregion

    // region messages to the team
    /** Messages after [after] (ms). With [seen] the site is told the person has the thread open. */
    fun messages(phone: String, after: Long, seen: Boolean): List<TeamMsg>? =
        call("${AppStoops.SITE}/api/chat?dev=$phone&after=$after${if (seen) "&seen=1" else ""}").let { if (it.ok) TeamChat.parse(it.body) else null }

    /** Sends one message. Returns it as the site filed it, and a line to show when it was refused. */
    fun send(ctx: Context, phone: String, text: String): Pair<TeamMsg?, String> {
        val name = Store.settings.value.authName
        val r = site("/api/chat/send", buildJsonObject {
            put("dev", phone); put("text", text); if (name.isNotEmpty()) put("name", name)
            putJsonObject("info") { put("model", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()); put("android", android.os.Build.VERSION.RELEASE.orEmpty()); put("app", com.orion.store.BuildConfig.VERSION_NAME) }
        }.toString())
        return (r.body?.get("msg") as? JsonObject)?.let(TeamChat::msg) to (if (r.ok) "" else r.text("error"))
    }
    // endregion

    // region keeping the long-lived token safe
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(ALIAS)) KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
        return ks.getKey(ALIAS, null) as SecretKey
    }

    /** Encrypted with the Keystore key ("k:"). Where there is no Keystore (unit tests) the text is kept as it is, marked "p:". */
    fun seal(plain: String): String = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        "k:" + Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }.getOrElse { "p:$plain" }

    fun unseal(sealed: String): String = runCatching {
        if (sealed.startsWith("p:")) return sealed.drop(2)
        val raw = Base64.decode(sealed.removePrefix("k:"), Base64.NO_WRAP)
        String(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }.doFinal(raw, 12, raw.size - 12))
    }.getOrDefault("")
    // endregion
}
