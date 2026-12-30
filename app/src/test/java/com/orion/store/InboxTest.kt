package com.orion.store

import com.orion.store.data.Inbox
import com.orion.store.data.InboxItem
import com.orion.store.data.PushNotice
import com.orion.store.data.PushRules
import com.orion.store.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The notification inbox and what a push from the AppStoops site turns into. */
class InboxTest {
    private fun item(id: String, at: Long, title: String = "T", read: Boolean = false) = InboxItem(id, Inbox.KIND_NEWS, title, "text", "", at, read)

    @Test fun newestFirstAndTheSameThingTwiceIsKeptOnce() {
        var l = Inbox.add(emptyList(), item("a", 1_000))
        l = Inbox.add(l, item("b", 30_000))                 // the same words within a minute
        assertEquals(listOf("a"), l.map { it.id })
        l = Inbox.add(l, item("c", 90_000))                 // later: kept
        l = Inbox.add(l, item("d", 95_000, title = "Other"))
        assertEquals(listOf("d", "c", "a"), l.map { it.id })
        assertEquals(3, Inbox.unread(l))
        assertEquals(2, Inbox.unread(Inbox.mark(l, "c", true)))
        assertEquals(0, Inbox.unread(Inbox.markAll(l)))
        assertEquals(listOf("d", "a"), Inbox.delete(l, "c").map { it.id })
        val many = (1..150).fold(emptyList<InboxItem>()) { acc, i -> Inbox.add(acc, item("i$i", i * 100_000L, title = "T$i")) }
        assertEquals(Inbox.MAX, many.size); assertEquals("i150", many.first().id)
    }

    @Test fun targetNamesTheApp() {
        assertEquals("youtube-morphe", Inbox.appId("app:YouTube Morphe"))
        assertNull(Inbox.appId("")); assertNull(Inbox.appId("updates")); assertNull(Inbox.appId("app:"))
        val now = 10L * 24 * 3600 * 1000
        assertTrue(Inbox.thisWeek(item("a", now - 3600_000), now)); assertTrue(!Inbox.thisWeek(item("a", now - 8L * 24 * 3600 * 1000), now))
    }

    @Test fun anUpdateIsSaidOncePerVersion() {
        val s0 = Settings(installedVersions = mapOf("reddit" to "1"))
        val (n, s1) = PushRules.read(mapOf("t" to "upd", "app" to "Reddit", "v" to "2026.40.0", "n" to "0"), s0)
        assertEquals(PushNotice.Updated("Reddit", "2026.40.0", mine = true), n)
        assertNull("the same version again stays quiet", PushRules.read(mapOf("t" to "upd", "app" to "Reddit", "v" to "2026.40.0"), s1).first)
        assertEquals(PushNotice.Updated("Reddit", "2026.41.0", true), PushRules.read(mapOf("t" to "upd", "app" to "Reddit", "v" to "2026.41.0"), s1).first)
        assertEquals("an app that is not on this phone", PushNotice.Updated("TikTok", "43", false), PushRules.read(mapOf("t" to "upd", "app" to "TikTok", "v" to "43"), s0).first)
        assertNull("only my apps", PushRules.read(mapOf("t" to "upd", "app" to "TikTok", "v" to "43"), s0.copy(notifyOnlyMine = true)).first)
        assertNull("switched off", PushRules.read(mapOf("t" to "upd", "app" to "Reddit", "v" to "9"), s0.copy(notifyUpdates = false)).first)
        val several = mapOf("t" to "upd", "b" to "0", "n" to "0")   // "upload several": no app named
        assertNull(PushRules.read(several, s0).first); assertTrue("but the catalog is read again", PushRules.refresh(several))
    }

    @Test fun aNewAppIsSaidOnceEvenWhenTheNewsFollows() {
        val s0 = Settings()
        val (n, s1) = PushRules.read(mapOf("t" to "upd", "app" to "Grok", "v" to "1.2", "n" to "1"), s0)
        assertEquals(PushNotice.NewApp("Grok"), n)
        assertNull(PushRules.read(mapOf("t" to "upd", "app" to "Grok", "v" to "1.2", "n" to "1"), s1).first)
        assertNull("the owner's New on AppStoops message for the same app", PushRules.read(mapOf("t" to "say", "id" to "x1", "ti" to "New on AppStoops", "tx" to "Grok", "go" to "app:Grok", "k" to "new"), s1).first)
        assertNull("new apps switched off", PushRules.read(mapOf("t" to "upd", "app" to "Grok", "v" to "1.2", "n" to "1"), s0.copy(notifyNewApps = false)).first)
        assertNull("the store itself is not a new app", PushRules.read(mapOf("t" to "upd", "app" to "AppStoops", "v" to "2", "n" to "1"), s0).first)
    }

    @Test fun newsIsShownOnce() {
        val d = mapOf("t" to "say", "id" to "n7", "ti" to "Please update MicroG", "tx" to "Version 8 is needed.", "go" to "app:MicroG")
        val (n, s1) = PushRules.read(d, Settings())
        assertEquals(PushNotice.News("n7", "Please update MicroG", "Version 8 is needed.", "app:MicroG"), n)
        assertNull("the same message twice", PushRules.read(d, s1).first)
        assertNull("news switched off", PushRules.read(d, Settings(notifyNews = false)).first)
        assertNull("no words", PushRules.read(mapOf("t" to "say", "id" to "n8", "ti" to "", "tx" to "x"), Settings()).first)
        assertEquals("a reply from the team is its own kind of notice", PushNotice.Reply, PushRules.read(mapOf("t" to "msg"), Settings()).first)
    }
}
