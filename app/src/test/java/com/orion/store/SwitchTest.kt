package com.orion.store

import com.orion.store.data.hasAvailableUpdate
import com.orion.store.data.isPatchedBuildApp
import com.orion.store.data.InstalledBuild
import com.orion.store.data.AppItem
import com.orion.store.data.AppStoops
import com.orion.store.data.FavSync
import com.orion.store.data.Ratings
import com.orion.store.data.Settings
import com.orion.store.data.availableFilterCategories
import com.orion.store.data.json
import com.orion.store.data.pickVariant
import com.orion.store.platform.Sums
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What the old AppStoops app did with the site's list that the new one has to keep doing. */
class SwitchTest {
    private val day = 86_400_000L; private val now = 1_800_000_000_000L
    private val a64 = "a".repeat(64); private val b64 = "b".repeat(64); private val c64 = "c".repeat(64); private val d64 = "d".repeat(64)
    private val root = json.parseToJsonElement("""{"apps":[
      {"name":"PixelMusic","version":"2.0","date":"2026-12-16","bytes":93000000,"sha256":"$a64","file":"/files/PixelMusic-2.0.apk","patchedWith":"","pkg":"com.unshoo.pixelmusic","sig":"$d64",
       "license":"GPLv3","source":"https://github.com/x/PixelMusic","added":${now - 2 * day},"works":{"yes":3,"no":1},"follow":false,
       "variants":[{"file":"/files/PixelMusic-2.0.apk","bytes":93000000,"sha256":"$a64","abis":["arm64-v8a","armeabi-v7a","x86","x86_64"]},
                   {"file":"/files/PixelMusic-2.0-arm64-v8a.apk","bytes":50000000,"sha256":"$b64","abis":["arm64-v8a"]},
                   {"file":"/files/PixelMusic-2.0-armeabi-v7a.apk","bytes":48000000,"sha256":"$c64","abis":["armeabi-v7a"]}],
       "features":[{"h":"Playback","items":["Lossless FLAC","Synced lyrics"]},{"h":"Empty","items":[]}], "note":"Sign in again after updating."},
      {"name":"YouTube Morphe","version":"21.35.448","date":"2026-12-24","bytes":119000000,"sha256":"$c64","file":"/files/YouTube-Morphe-21.35.448.apk","patchedWith":"Morphe Patches 2.8.0",
       "pkg":"app.morphe.android.youtube","sig":"$a64","microg":true,"added":${now - 40 * day},
       "changes":["New [Player]: Add speed button","Fix [Shorts]: Crash on open","Improve: Faster start","Thanks to the testers"],
       "previous":{"version":"21.30.216","date":"2026-12-02","bytes":114000000,"sha256":"$b64","file":"/files/YouTube-Morphe-21.30.216.apk"}},
      {"name":"MicroG","version":"8.0.0-dev.1","date":"2026-12-20","file":"/files/MicroG-8.0.0-dev.1.apk","patchedWith":"","pkg":"app.morphe.android.gms"},
      {"name":"Old one","version":"1","file":"/files/old.apk","patchedWith":""}],
      "bundles":[{"name":"Google without Google","apps":["YouTube Morphe","MicroG"]},{"name":"Too small","apps":["MicroG"]}]}""")
    private val apps: List<AppItem> = AppStoops.convert(root, now = now).map { json.decodeFromJsonElement<AppItem>(it) }
    private fun app(id: String) = apps.first { it.id == id }

    @Test fun thePhoneGetsTheFileForItsOwnChip() {
        val v = app("pixelmusic").variants
        assertEquals("the chip files first, the one-for-all file last", listOf("ARMv8a", "ARMv7a", "Universal"), v.map { it.arch })
        assertEquals("https://appstoops.com/files/PixelMusic-2.0-arm64-v8a.apk", pickVariant(v, Settings(), "ARMv8a", listOf("arm64-v8a", "armeabi-v7a"))?.url)
        assertEquals("https://appstoops.com/files/PixelMusic-2.0-armeabi-v7a.apk", pickVariant(v, Settings(), "ARMv7a", listOf("armeabi-v7a"))?.url)
        assertEquals("a chip with no file of its own takes the one for all", "https://appstoops.com/files/PixelMusic-2.0.apk", pickVariant(v, Settings(), "x86_64", listOf("x86_64"))?.url)
        assertEquals("one file: nothing to pick", 1, app("youtube-morphe").variants.size)
    }

    @Test fun everySiteFileHasItsChecksumAndAWrongFileIsRefused() {
        assertEquals(b64, AppStoops.sumOf("https://appstoops.com/files/PixelMusic-2.0-arm64-v8a.apk", apps))
        assertEquals("the version before this one too", b64, AppStoops.sumOf("https://appstoops.com/files/YouTube-Morphe-21.30.216.apk", apps))
        assertNull("not one of the site's files", AppStoops.sumOf("https://github.com/x/y/releases/download/v1/a.apk", apps))
        val f = File.createTempFile("sum", ".apk").apply { writeText("hello"); deleteOnExit() }
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", Sums.of(f))
        assertTrue(Sums.matches(f, "2CF24DBA5FB0A30E26E83B2AC5B9E29E1B161E5C1FA7425E73043362938B9824")); assertFalse(Sums.matches(f, a64))
        assertTrue("nothing listed, nothing to compare", Sums.matches(f, null))
    }

    @Test fun siteFactsReachTheAppPage() {
        val p = app("pixelmusic").site!!; val y = app("youtube-morphe").site!!
        assertEquals(listOf(d64, "GPLv3", "Sign in again after updating.", "2.0", "PixelMusic"), listOf(p.sig, p.license, p.note, p.version, p.name))
        assertEquals(3 to 1, p.worksYes to p.worksNo)
        assertEquals("a group with nothing in it is dropped", listOf("Playback" to 2), p.features.map { it.title to it.items.size })
        assertEquals("21.30.216" to "https://appstoops.com/files/YouTube-Morphe-21.30.216.apk", y.previous!!.version to y.previous!!.url)
        assertTrue(y.microG); assertFalse(p.microG); assertNull(p.previous)
        assertEquals("app.morphe.android.gms", AppStoops.microGApp(apps)?.packageName); assertEquals("microg", AppStoops.microGApp(apps)?.id)
        assertEquals("### New\n- [Player]: Add speed button\n\n### Improved\n- Faster start\n\n### Fixed\n- [Shorts]: Crash on open".let { "- Thanks to the testers\n\n$it" }, app("youtube-morphe").releaseNotes)
        assertEquals("plain lines stay a plain list", "- One\n- Two", AppStoops.notes(listOf("One", "Two")))
    }

    @Test fun newEnhancedAndOriginalsAreListsAndNewestComesFirst() {
        assertTrue(AppStoops.NEW_TAG in app("pixelmusic").tags); assertFalse("40 days old", AppStoops.NEW_TAG in app("youtube-morphe").tags)
        assertEquals(listOf("All", "New", "Enhanced", "Original"), availableFilterCategories(apps).take(4))
        assertEquals("by the day the copy went up; an app without a day last", listOf("youtube-morphe", "microg", "pixelmusic", "old-one"), AppStoops.latest(apps).map { it.id })
        // an app that is not from the site (a followed GitHub app) sorts with the rest; this mix crashed test 14
        assertEquals(listOf("youtube-morphe", "microg", "pixelmusic", "orbit-app", "old-one"), AppStoops.latest(apps + AppItem(id = "orbit-app")).map { it.id })
        val b = AppStoops.bundles(root as JsonObject)!!.single().bundles!!
        assertEquals("a bundle of one is dropped", listOf("Google without Google" to listOf("youtube-morphe", "microg")), b.map { it.title to it.appIds })
        assertNull(AppStoops.bundles(JsonObject(emptyMap())))
    }

    @Test fun linksAndWhatEveryRequestCarries() {
        assertEquals("https://appstoops.com/#app-youtube-morphe", AppStoops.webLink("youtube-morphe"))
        assertEquals("youtube-morphe", AppStoops.linkId("/", "app-youtube-morphe")); assertEquals("reddit", AppStoops.linkId("/reddit", null))
        assertEquals("", AppStoops.linkId("/", null)); assertEquals("", AppStoops.linkId("/whats-new", null))
        assertNull(AppStoops.linkId("/admin", null)); assertNull(AppStoops.linkId("/files/x.apk", null))
        val phone = "AbCdEfGhIjKlMnOpQrSt-_"
        assertEquals(mapOf("x-appstoops-ver" to "2.0.0", "x-appstoops-dev" to phone, "x-appstoops-model" to "Google Pixel 9"), AppStoops.headers("2.0.0", phone, "Google Pixel 9"))
        assertEquals("a tester build must not read as too old for apps in pieces", "1.20.1", AppStoops.headers("0.1.0-test14", "", "x")["x-appstoops-ver"])
        assertEquals("1.20.1", AppStoops.headers("1.20.0", "", "x")["x-appstoops-ver"]); assertEquals("1.22.1", AppStoops.headers("1.22.1", "", "x")["x-appstoops-ver"])
        assertFalse("no phone id yet: no id and no model", AppStoops.headers("2.0.0", "short", "Pixel").containsKey("x-appstoops-model"))
    }

    @Test fun aSiteAppPutOnThePhoneByAnotherAppIsNotCalledAnotherStores() {
        val yt = app("youtube-morphe")
        assertFalse("the site knows its signing key, so the installer says nothing", com.orion.store.data.isForeignStoreManagedPatchedBuild(yt, "com.android.vending", null))
        assertTrue("Orion's rule still holds where no key is known", com.orion.store.data.isForeignStoreManagedPatchedBuild(yt.copy(site = null), "com.android.vending", null))
    }

    @Test fun favoritesFollowTheAccountBothWays() {
        assertEquals("first sync only adds", listOf("a", "b", "c"), FavSync.merge(listOf("a", "b"), listOf("b", "c"), emptyList()))
        assertEquals("removed on the other phone", listOf("a"), FavSync.merge(listOf("a", "b"), listOf("a"), listOf("a", "b")))
        assertEquals("removed here", listOf("a"), FavSync.merge(listOf("a"), listOf("a", "b"), listOf("a", "b")))
        assertEquals("added on both sides", listOf("a", "x", "y"), FavSync.merge(listOf("a", "x"), listOf("a", "y"), listOf("a")))
    }

    @Test fun theSiteAssistantAnswersOrSaysWhyNot() {
        val ok = Ratings.answer(200, """{"answer":" Try YouTube Morphe. ","apps":["YouTube Morphe","MicroG","a","b","c"]}""")!!
        assertEquals("Try YouTube Morphe." to 4, ok.text to ok.apps.size); assertFalse(ok.refused)
        val no = Ratings.answer(429, """{"error":"You have asked 20 questions today. Come back tomorrow."}""")!!
        assertTrue(no.refused); assertEquals("You have asked 20 questions today. Come back tomorrow.", no.text)
        assertNull(Ratings.answer(429, """{"error":"Slow down"}""")); assertNull(Ratings.answer(200, """{"answer":""}""")); assertNull(Ratings.answer(500, "oops"))
    }

    /** New patches on the same app version: a copy the old store installed is offered the site's newer file. */
    @Test fun samePatchedVersionUploadedLaterIsAnUpdate() {
        val day = java.time.LocalDate.parse("2026-12-25").atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        fun yt(sig: String) = AppStoops.convert(json.parseToJsonElement("""{"apps":[{"name":"YouTube Morphe","version":"21.35.448","vname":"21.35.448","date":"2026-12-25","bytes":5,
            "sha256":"$a64","file":"/files/yt.apk","patchedWith":"Morphe Patches 2.8.0","pkg":"app.morphe.android.youtube","vcode":7,"sig":"$sig","category":"Video"}]}"""), now = now)
            .map { json.decodeFromJsonElement<AppItem>(it) }.single()
        val app = yt("66c4")
        assertTrue("the test app counts as a patched build", isPatchedBuildApp(app))
        assertTrue("installed two days before the upload", hasAvailableUpdate(app, "21.35.448", installedLastUpdateTime = day - 2 * 86_400_000L))
        assertFalse("installed after the upload day began", hasAvailableUpdate(app, "21.35.448", installedLastUpdateTime = day + 3_600_000L))
        assertFalse("install time unknown", hasAvailableUpdate(app, "21.35.448"))
        assertFalse("the site does not know the signer: Orion's rule stands", hasAvailableUpdate(yt(""), "21.35.448", installedLastUpdateTime = day - 2 * 86_400_000L))
        // once the new store has installed a build, its own record decides
        assertFalse(hasAvailableUpdate(app, "21.35.448", build = InstalledBuild("21.35.448", releaseDate = "2026-12-25"), installedLastUpdateTime = day - 2 * 86_400_000L))
    }

    /** Orbit is not offered in AppStoops: no tab, no settings card, no way in by a link, and a saved list is set aside. */
    @Test fun orbitIsNotOfferedToPeople() {
        assertFalse(AppStoops.ORBIT)
        val (d1, d2) = Settings(dock2Enabled = true, dock1Tabs = listOf("orbit", "android"), dock2Tabs = listOf("orbit")).resolvedDocks()
        assertFalse("orbit" in d1); assertFalse("orbit" in d2)
        assertFalse("orbit" in Settings.DEFAULT_DOCK1_TABS); assertFalse("orbit" in Settings.CONFIGURABLE_DOCK_TABS)
        assertEquals(com.orion.store.data.Tab.ANDROID, com.orion.store.ui.startupDestination(Settings(dock1Tabs = listOf("orbit", "android"), hiddenTabs = emptyList()), isTv = false).first)
        assertTrue(com.orion.store.ui.GUIDE.none { it.first == com.orion.store.R.string.guide_orbit })
    }

    /** 2.0.5 crashed on Home: the site had "Tools" and "tools", which made two rows with the id cat_tools. */
    @Test fun categoriesSpeltTwoWaysAreOneRow() {
        assertEquals("Tools", AppStoops.category("tools")); assertEquals("Tools", AppStoops.category(" Tools "))
        assertEquals("Music & Audio", AppStoops.category("music  & Audio")); assertEquals("Utility", AppStoops.category(""))
        val mixed = listOf("Tools", "tools", "Tools", "tools", "TOOLS", "tools", "music", "Music", "music", "news", "News", "news")
            .mapIndexed { i, c -> com.orion.store.data.AppItem(id = "a$i", name = "App $i", category = c, platform = com.orion.store.data.Platform.ANDROID) }
        val rows = com.orion.store.data.CatalogProcessor.storefront(mixed, com.orion.store.data.Platform.ANDROID, seed = 3)
        assertEquals(rows.map { it.id }.distinct().size, rows.size)
        assertEquals(1, rows.count { it.id == "cat_tools" }); assertEquals(6, rows.first { it.id == "cat_tools" }.apps.size)
        val cards = com.orion.store.data.homepageCategoryCards(mixed)
        assertEquals(cards.map { it.id }.distinct().size, cards.size)
    }
}
