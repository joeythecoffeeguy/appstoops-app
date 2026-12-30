package com.orion.store

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.orion.store.data.AccountRules
import com.orion.store.data.Inbox
import com.orion.store.data.Polls
import com.orion.store.data.PushNotice
import com.orion.store.data.PushRules
import com.orion.store.data.Settings
import com.orion.store.data.TeamChat
import com.orion.store.data.TeamMsg
import com.orion.store.data.json
import com.orion.store.platform.Account
import com.orion.store.ui.Store
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.util.Base64

/** The AppStoops account, polls and the message thread with the team. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class AccountTest {
    @Test fun signInAddressCarriesTheChallengeNotTheSecret() {
        // the example from the PKCE standard (RFC 7636, appendix B)
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", AccountRules.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        val u = AccountRules.authorizeUrl("verifier-123", "st ate", signUp = true)
        assertTrue(u.startsWith("https://api.workos.com/user_management/authorize?client_id=client_01M6S18G2Q2EQKF567FNPNPSBV&redirect_uri=com.appstoops.app%3A%2F%2Fauth%2Fcallback"))
        assertTrue(u.contains("code_challenge=${AccountRules.challenge("verifier-123")}&code_challenge_method=S256&state=st+ate&screen_hint=sign-up"))
        assertFalse("the verifier itself never leaves the phone", u.contains("verifier-123"))
        assertFalse(AccountRules.authorizeUrl("v", "s").contains("screen_hint"))
        assertEquals(64, AccountRules.random(48).length)
    }

    @Test fun onlyTheSignInThisPhoneStartedIsTaken() {
        assertTrue(AccountRules.isCallback("com.appstoops.app", "auth", "/callback"))
        assertFalse(AccountRules.isCallback("appstoopsnext", "auth", "/callback")); assertFalse(AccountRules.isCallback("com.appstoops.app", "app", "/callback"))
        val now = 1_000_000_000L
        assertNull(AccountRules.refuse("c", "s1", null, "s1", "v", now - 60_000, now))
        assertEquals("someone else's state", AccountRules.Refusal.EXPIRED, AccountRules.refuse("c", "other", null, "s1", "v", now - 60_000, now))
        assertEquals("too old", AccountRules.Refusal.EXPIRED, AccountRules.refuse("c", "s1", null, "s1", "v", now - 21 * 60_000, now))
        assertEquals("nothing was started", AccountRules.Refusal.EXPIRED, AccountRules.refuse("c", "s1", null, "", "", 0, now))
        assertEquals(AccountRules.Refusal.CANCELLED, AccountRules.refuse(null, "s1", "access_denied", "s1", "v", now, now))
    }

    @Test fun tokenExpiryNameAndPhoneId() {
        val body = Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"user_1","exp":1900000000}""".toByteArray())
        assertEquals(1_900_000_000_000L, AccountRules.expiry("h.$body.sig")); assertEquals(0L, AccountRules.expiry("nonsense"))
        assertEquals("Dana Levi", AccountRules.displayName("Dana", "Levi", "d@x.com")); assertEquals("d.levi", AccountRules.displayName("", "", "d.levi@x.com"))
        repeat(20) { assertTrue(AccountRules.okPhoneId(AccountRules.phoneId())) }
        assertFalse(AccountRules.okPhoneId("abc")); assertFalse("the first test builds used 24 characters", AccountRules.okPhoneId("0123456789abcdef01234567"))
    }

    @Test fun pollsAsTheSiteSendsThem() {
        val l = Polls.parse(json.parseToJsonElement("""{"polls":[
            {"id":"p1","q":"Which app next?","opts":[{"id":"a","t":"Spotify"},{"id":"b","t":"Telegram"}],"ends":99,"open":true,"mine":false,"results":false,"pub":false},
            {"id":"p2","q":"Dark icon?","opts":[{"id":"y","t":"Yes","n":30},{"id":"n","t":"No","n":10}],"open":false,"mine":true,"results":true,"pub":true,"total":40,"note":"Thanks all"},
            {"id":"bad","q":"One answer only","opts":[{"id":"a","t":"x"}]}]}"""))
        assertEquals(listOf("p1", "p2"), l.map { it.id })
        assertEquals(1, Polls.waiting(l)); assertNull(l[0].options[0].votes)
        assertEquals(listOf(75, 25), l[1].options.map { Polls.percent(l[1], it) }); assertEquals("Thanks all", l[1].note)
        assertEquals(0, Polls.percent(l[0], l[0].options[0]))
    }

    @Test fun messagesMergeWithoutRepeatsAndReplyNoticeOpensTheThread() {
        val got = TeamChat.parse(json.parseToJsonElement("""{"msgs":[{"id":"m2","ts":200,"from":"a","text":"Try version 8"},{"id":"m1","ts":100,"from":"u","text":"MicroG fails"}],"adminSeen":0}"""))
        val l = TeamChat.merge(listOf(TeamMsg("m1", 100, true, "MicroG fails")), got)
        assertEquals(listOf("m1" to true, "m2" to false), l.map { it.id to it.mine })
        assertEquals(1, TeamChat.unread(l, 150)); assertEquals(0, TeamChat.unread(l, 200))
        assertEquals(TeamChat.MAX, TeamChat.clean(" " + "x".repeat(2000)).length)
        assertEquals(PushNotice.Reply, PushRules.read(mapOf("t" to "msg"), Settings()).first)
        assertNull(Inbox.appId("chat"))
    }

    /** A stand-in for the sign-in service: swaps the code for tokens, then renews them. */
    @Test fun codeIsSwappedForTokensAndTheLongOneIsKeptSealed() {
        Store.init(ApplicationProvider.getApplicationContext())
        val seen = ArrayList<String>()
        fun jwt(exp: Long) = "h." + Base64.getUrlEncoder().withoutPadding().encodeToString("""{"exp":$exp}""".toByteArray()) + ".s"
        val soon = System.currentTimeMillis() / 1000 + 3600
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.createContext("/user_management/authenticate") { ex ->
            val b = ex.requestBody.readBytes().decodeToString(); seen += b
            val out = when {
                b.contains("\"authorization_code\"") && b.contains("\"code\":\"good\"") && b.contains("\"code_verifier\":\"ver1\"") ->
                    200 to """{"access_token":"${jwt(soon)}","refresh_token":"long-1","user":{"id":"user_9","email":"dana@example.com","first_name":"Dana","last_name":"Levi"}}"""
                b.contains("\"refresh_token\":\"long-1\"") -> 200 to """{"access_token":"${jwt(soon + 10)}","refresh_token":"long-2"}"""
                else -> 400 to """{"error":"invalid_grant"}"""
            }
            ex.sendResponseHeaders(out.first, out.second.toByteArray().size.toLong()); ex.responseBody.use { it.write(out.second.toByteArray()) }
        }
        srv.start()
        try {
            Account.api = "http://127.0.0.1:${srv.address.port}"
            fun begin() = Store.settings.update { it.copy(authVerifier = "ver1", authState = "st1", authAfter = "polls", authStarted = System.currentTimeMillis()) }
            begin()
            assertEquals("a state this phone did not make", Account.Outcome.EXPIRED, Account.finish(Uri.parse("com.appstoops.app://auth/callback?code=good&state=evil")).first)
            assertTrue("nothing was sent for it", seen.isEmpty()); assertFalse(Account.signedIn)
            assertEquals("the try is used up", Account.Outcome.EXPIRED, Account.finish(Uri.parse("com.appstoops.app://auth/callback?code=good&state=st1")).first)
            begin()
            assertEquals(Account.Outcome.OK to "polls", Account.finish(Uri.parse("com.appstoops.app://auth/callback?code=good&state=st1")))
            val s = Store.settings.value
            assertEquals(listOf("Dana Levi", "dana@example.com", "user_9"), listOf(s.authName, s.authEmail, s.authUid))
            assertEquals("long-1", Account.unseal(s.authRefresh)); assertTrue(s.authRefresh.startsWith("p:") || s.authRefresh.startsWith("k:"))
            assertEquals(jwt(soon), Account.token()); assertEquals(1, seen.size)
            assertEquals("renewed, and the new long token replaces the old", jwt(soon + 10), Account.token(force = true))
            assertEquals("long-2", Account.unseal(Store.settings.value.authRefresh)); assertEquals("Dana Levi", Store.settings.value.authName)
            assertEquals("the old long token is refused: signed out", "", Account.also { Store.settings.update { it.copy(authRefresh = Account.seal("stale")) } }.token(force = true))
            assertFalse(Account.signedIn); assertEquals("", Store.settings.value.authEmail)
        } finally { srv.stop(0); Account.api = AccountRules.API }
    }
}

/** The first start after this app replaces the AppStoops app people had. */
class OldAppTest {
    private val old = mapOf<String, Any?>("auth_refresh" to "v1:xx:yy", "auth_email" to "dana@example.com", "auth_name" to "Dana Levi", "auth_uid" to "user_9",
        "dev_id" to "AbCdEfGhIjKlMnOpQrSt-_", "rid" to "rid-1234-5678", "rate:YouTube Morphe" to 5, "rate:Reddit" to 9, "fav:Reddit" to true, "fav:TikTok" to false,
        "beta_code" to "", "theme" to "dark", "wifi_only" to true, "notify" to true, "notify_new" to false, "notify_say" to true, "notify_any" to false, "auto" to "wifi", "chat_seen" to 777L)

    @Test fun signInFavoritesRatingsAndChoicesComeAlong() {
        val c = com.orion.store.data.OldApp.carry(old, Settings(), listOf("vela"), "long-token") { "sealed:$it" }
        val s = c.settings
        assertTrue(c.carried); assertTrue(s.oldAppCarried)
        assertEquals(listOf("sealed:long-token", "dana@example.com", "Dana Levi", "user_9"), listOf(s.authRefresh, s.authEmail, s.authName, s.authUid))
        assertEquals("AbCdEfGhIjKlMnOpQrSt-_", s.pushDev); assertEquals("rid-1234-5678", s.rateId); assertEquals(777L, s.chatSeen)
        assertEquals("a rating outside 1 to 5 is dropped", mapOf("youtube-morphe" to 5), s.myRatings)
        assertEquals(listOf("vela", "reddit"), c.favorites)
        assertEquals(listOf("dark", true, true, false, true, true, true), listOf(s.theme, s.wifiOnly, s.notifyUpdates, s.notifyNewApps, s.notifyNews, s.notifyOnlyMine, s.autoUpdateEnabled))
    }

    @Test fun aTokenThatCannotBeOpenedMeansSignedOutAndNothingOldMeansNothingChanges() {
        val s = com.orion.store.data.OldApp.carry(old, Settings(), emptyList(), "") { "sealed:$it" }.settings
        assertEquals(listOf("", "", ""), listOf(s.authRefresh, s.authEmail, s.authName))
        val fresh = com.orion.store.data.OldApp.carry(emptyMap(), Settings(theme = "light"), listOf("a"), "") { it }
        assertFalse(fresh.carried); assertTrue(fresh.settings.oldAppCarried); assertEquals(Settings(theme = "light").copy(oldAppCarried = true), fresh.settings); assertEquals(listOf("a"), fresh.favorites)
        val mine = com.orion.store.data.OldApp.carry(old, Settings(authRefresh = "k:here", authEmail = "me@x.com"), emptyList(), "long-token") { "sealed:$it" }.settings
        assertEquals("someone already signed in here keeps that sign-in", "k:here" to "me@x.com", mine.authRefresh to mine.authEmail)
    }
}
