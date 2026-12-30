package com.orion.store

import com.orion.store.data.AppStoops
import com.orion.store.data.CatalogProcessor
import com.orion.store.data.*
import com.orion.store.data.json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The AppStoops catalog adapter: the site's list becomes apps the store can show and install. */
class AppStoopsTest {
    private val site = """{"updated":1,"apps":[
      {"name":"YouTube Morphe","version":"20.1","vname":"20.1.2","bytes":73420012,"file":"/files/yt.apk","icon":"/icons/yt.png?v=1","patchedWith":"Morphe Patches-v2.6.0",
       "changes":["New: Downloads","Fix [Feed]: spacing"],"microg":true,"pkg":"app.morphe.android.youtube","screenshots":["/shots/a.png","http://evil.example/x.png"],
       "description":"Video app.","about":"Long text.","category":"Media","source":"https://github.com/MorpheApp/morphe-patches"},
      {"name":"WhatsApp messenger","version":"2.26","bytes":100,"file":"/files/wa.apk","icon":"/icons/wa.png","patchedWith":"","split":true,"pkg":"com.whatsapp","category":"Social"},
      {"name":"BitChord","version":"1.0","bytes":5,"file":"https://appstoops.com/files/b.apk","patchedWith":"Original release"},
      {"name":"No file","version":"1"},
      {"name":"Bad link","version":"1","file":"http://elsewhere.example/a.apk"},
      "junk"
    ]}"""

    @Test fun convertsTheSiteList() {
        val apps = CatalogProcessor.process(AppStoops.convert(json.parseToJsonElement(site)), emptyMap())
        assertEquals(listOf("youtube-morphe", "whatsapp-messenger", "bitchord"), apps.map { it.id })
        val yt = apps[0]
        assertEquals("YouTube Morphe", yt.name)
        assertEquals("20.1.2", yt.latestVersion)
        assertEquals("https://appstoops.com/files/yt.apk", yt.downloadUrl)
        assertEquals("https://appstoops.com/icons/yt.png?v=1", yt.icon)
        assertEquals("app.morphe.android.youtube", yt.packageName)
        assertEquals("Media", yt.category)
        assertEquals("70 MB", yt.size)
        assertEquals(listOf("Enhanced"), yt.tags)
        assertEquals("Morphe Patches-v2.6.0", yt.author)
        assertEquals(listOf("https://appstoops.com/shots/a.png"), yt.screenshots)
        assertEquals("Video app.\n\nLong text.", yt.description)
        assertEquals("### New\n- Downloads\n\n### Fixed\n- [Feed]: spacing", yt.releaseNotes)
        assertEquals("https://github.com/MorpheApp/morphe-patches", yt.officialSite)
        assertTrue(yt.installsHere())
    }

    @Test fun originalsAndMicroG() {
        val apps = CatalogProcessor.process(AppStoops.convert(json.parseToJsonElement(site)), emptyMap())
        assertEquals(listOf("Original"), apps[1].tags)
        assertEquals(listOf("Original"), apps[2].tags)
        assertEquals("Original", apps[2].author)
        assertEquals(setOf("youtube-morphe"), AppStoops.microG)
        assertTrue(AppStoops.isOriginal("")); assertTrue(AppStoops.isOriginal("NO PATCHES NEEDED")); assertFalse(AppStoops.isOriginal("HushGram 0.0.24"))
    }

    @Test fun nothingUsableGivesNothing() {
        assertTrue(AppStoops.convert(json.parseToJsonElement("""{"apps":[]}""")).isEmpty())
        assertTrue(AppStoops.convert(json.parseToJsonElement("""[1,2]""")).isEmpty())
        assertEquals("", AppStoops.abs("http://x.example/a")); assertEquals("", AppStoops.abs("files/a.apk"))
    }

    private val linked = """{"apps":[
      {"name":"YTDLnis","vname":"1.9.1","file":"/files/y.apk","patchedWith":"","pkg":"com.deniscerri.ytdl","source":"https://github.com/deniscerri/ytdlnis"},
      {"name":"BitChord","vname":"1.0","file":"/files/b.apk","patchedWith":"Original release","source":"https://github.com/kushagrasinghx/BitChord/blob/main/LICENSE"},
      {"name":"YouTube","vname":"20.1","file":"/files/yt.apk","patchedWith":"Morphe Patches-v2.6.0","source":"https://github.com/MorpheApp/morphe-patches"},
      {"name":"Stay","vname":"1","file":"/files/s.apk","patchedWith":"","source":"https://github.com/a/b","follow":false},
      {"name":"Site link","vname":"1","file":"/files/l.apk","patchedWith":"Some patches 1","gitlabRepo":"Group/builds","releaseKeyword":"tube"},
      {"name":"Plain","vname":"1","file":"/files/p.apk","patchedWith":"","source":"https://example.com/about"}
    ]}"""

    @Test fun untouchedAppsFollowTheirRepository() {
        val apps = CatalogProcessor.process(AppStoops.convert(json.parseToJsonElement(linked)), emptyMap()).associateBy { it.id }
        assertEquals("https://github.com/deniscerri/ytdlnis", apps["ytdlnis"]!!.repoUrl)
        assertEquals("https://github.com/kushagrasinghx/BitChord", apps["bitchord"]!!.repoUrl)
        assertEquals("deniscerri/ytdlnis", com.orion.store.data.appRepo(apps["ytdlnis"]!!)!!.repoPath)
        // a changed app never follows its source link, and one app can be switched off on the site
        assertEquals(null, com.orion.store.data.appRepo(apps["youtube"]!!))
        assertEquals(null, com.orion.store.data.appRepo(apps["stay"]!!))
        assertEquals(null, com.orion.store.data.appRepo(apps["plain"]!!))
        // link fields set on the site are used as they are, for any app
        assertEquals("Group/builds", apps["site-link"]!!.gitlabRepo); assertEquals("tube", apps["site-link"]!!.releaseKeyword)
        // with nothing read from the repository yet, the site's own file stays the download
        assertEquals("https://appstoops.com/files/y.apk", apps["ytdlnis"]!!.downloadUrl)
    }

    @Test fun aNewerReleaseInTheRepositoryBecomesTheUpdate() {
        val app = CatalogProcessor.process(AppStoops.convert(json.parseToJsonElement(linked)), emptyMap()).first { it.id == "ytdlnis" }
        val rel = CatalogProcessor.releasesFrom(json.parseToJsonElement("""[{"tag_name":"v1.9.2","name":"1.9.2","prerelease":false,"published_at":"2026-12-01T10:00:00Z","body":"Fixes","assets":[
          {"name":"YTDLnis-1.9.2-arm64-v8a-release.apk","browser_download_url":"https://github.com/deniscerri/ytdlnis/releases/download/v1.9.2/YTDLnis-1.9.2-arm64-v8a-release.apk","size":50000000},
          {"name":"YTDLnis-1.9.2-arm64-v8a-release.apk.sha256","browser_download_url":"https://github.com/deniscerri/ytdlnis/releases/download/v1.9.2/x.sha256","size":64}]}]"""))
        val keyed = (CatalogProcessor.mirrorKeys(app) + "deniscerri/ytdlnis").distinct().associateWith { rel }
        val got = CatalogProcessor.processItem(app, keyed)
        assertEquals("1.9.2", got.latestVersion)
        assertEquals("https://github.com/deniscerri/ytdlnis/releases/download/v1.9.2/YTDLnis-1.9.2-arm64-v8a-release.apk", got.downloadUrl)
        assertEquals(listOf("Original"), got.tags)
    }

    /** A patched app made again with newer patches keeps its version number: the publish day is what shows it as an update. */
    @Test fun aRemadeCopyWithTheSameVersionIsAnUpdate() {
        fun list(day: String) = CatalogProcessor.process(AppStoops.convert(json.parseToJsonElement("""{"apps":[
            {"name":"YouTube Morphe","version":"21.35.448","date":"$day","bytes":70000000,"file":"/files/yt.apk","patchedWith":"Morphe Patches 2.6.0","pkg":"app.morphe.android.youtube"},
            {"name":"WhatsApp","version":"2.26.1","date":"$day","bytes":70000000,"file":"/files/wa.apk","patchedWith":"","pkg":"com.whatsapp"}]}""")), emptyMap())
        val (yt, wa) = list("2026-12-13")
        assertTrue(AppStoops.remade(yt)); assertFalse(AppStoops.remade(wa)); assertTrue(isPatchedBuildApp(yt)); assertFalse(isPatchedBuildApp(wa))
        val t = resolveTargetVariant(yt)
        assertEquals("2026-12-13", t.releaseDate); assertEquals("https://appstoops.com/files/yt.apk", t.variant?.url)
        val old = InstalledBuild("21.35.448", "21.35.448", releaseDate = "2026-12-01", sourceAppId = yt.id)
        assertTrue("an older copy of the same version sees the update", hasAvailableUpdate(yt, "21.35.448", build = old))
        assertFalse("the copy from the same day is up to date", hasAvailableUpdate(yt, "21.35.448", build = old.copy(releaseDate = "2026-12-13")))
        assertFalse("a copy AppStoops Next did not install is left alone", hasAvailableUpdate(yt, "21.35.448", build = null))
        assertFalse("an untouched app uploaded again is not an update", hasAvailableUpdate(wa, "2.26.1", build = InstalledBuild("2.26.1", "2.26.1", releaseDate = "2026-12-01", sourceAppId = wa.id)))
        assertTrue("a higher version still is", hasAvailableUpdate(yt, "21.30.1", build = null))
        // the list of updates shows it without waiting for a second check
        val s = Settings(installedVersions = mapOf(yt.id to "21.35.448"), installedBuilds = mapOf(yt.id to old))
        if (isManaged(yt.id, s)) assertEquals(listOf(yt.id), availableUpdates(listOf(yt, wa), s, System.currentTimeMillis()).map { it.id })
    }

    private fun root(text: String) = kotlinx.serialization.json.Json.parseToJsonElement(text)

    @Test fun theStoreItselfIsNotListedAndBecomesTheStoreUpdate() {
        val me = com.orion.store.BuildConfig.APPLICATION_ID
        val r = root("""{"paused":false,"apps":[
            {"name":"AppStoops","pkg":"com.appstoops.app","version":"1.22.0","file":"/files/AppStoops-1.22.0.apk"},
            {"name":"AppStoops Next","pkg":"$me","version":"9.9.9","file":"/files/Next-9.9.9.apk"},
            {"name":"Reddit","pkg":"com.reddit.frontpage","version":"2026.40.0","file":"/files/Reddit.apk"}]}""")
        val ids = AppStoops.convert(r).map { (it as kotlinx.serialization.json.JsonObject)["id"].toString().trim('"') }
        assertEquals("neither the old store app nor this one is offered as an app", listOf("reddit"), ids)
        val c = AppStoops.config(r)
        // built under the real name (the switch build), the store's entry on the site is this app's own update
        val real = me == "com.appstoops.app"
        assertEquals(if (real) "1.22.0" else "9.9.9", c.latestStoreVersion)
        assertEquals("https://appstoops.com/files/" + (if (real) "AppStoops-1.22.0.apk" else "Next-9.9.9.apk"), c.storeDownloadUrl)
        assertEquals(false, c.maintenanceMode); assertEquals(false, c.testBuilds)
        val none = AppStoops.config(root("""{"apps":[{"name":"AppStoops","pkg":"com.other.app","version":"1.22.0","file":"/files/a.apk"}]}"""))
        assertEquals("an entry under another package is not this app's update", null, none.latestStoreVersion)
    }

    @Test fun aPausedSiteIsMaintenanceAndTheBannerIsTheAnnouncement() {
        val r = root("""{"paused":true,"message":"Back at noon.","apps":[],"announcement":{"text":"MicroG 8 is out","level":"info"}}""")
        assertTrue(AppStoops.paused(r)); assertEquals(0, AppStoops.convert(r).size)
        val c = AppStoops.config(r)
        assertTrue(c.maintenanceMode); assertEquals("Back at noon.", c.maintenanceMessage); assertEquals("MicroG 8 is out", c.announcement)
    }

    @Test fun testCodeGoesInTheAddressAndTestBuildsAreMarked() {
        assertEquals("https://appstoops.com/apps.json", AppStoops.catalogUrl("  "))
        assertEquals("https://appstoops.com/apps.json?beta=ab+c%26d", AppStoops.catalogUrl("ab c&d"))
        val r = root("""{"betaOk":true,"apps":[
            {"name":"Reddit","pkg":"a.b","version":"2026.41.0","isBeta":true,"file":"/files/Reddit-beta.apk?k=code","patchedWith":"Morphe 2.8.0"},
            {"name":"TikTok","pkg":"c.d","version":"43","file":"/files/TikTok.apk","patchedWith":"Morphe 2.8.0"}]}""")
        assertTrue(AppStoops.config(r).testBuilds)
        val tags = AppStoops.convert(r).map { o -> ((o as kotlinx.serialization.json.JsonObject)["tags"] as kotlinx.serialization.json.JsonArray).map { it.toString().trim('"') } }
        assertEquals(listOf(listOf("Enhanced", "Test build"), listOf("Enhanced")), tags)
    }

    @Test fun ratingsAndDownloadCountsComeWithTheList() {
        val r = root("""{"apps":[
            {"name":"Reddit","pkg":"a.b","version":"1","file":"/files/r.apk","rating":{"avg":4.6,"n":12}},
            {"name":"TikTok","pkg":"c.d","version":"1","file":"/files/t.apk","rating":{"avg":9,"n":3}},
            {"name":"Vela","pkg":"e.f","version":"1","file":"/files/v.apk"}]}""")
        val top = com.orion.store.data.Ratings.topCounts(root("""{"top":[{"name":"Vela","n":7},{"name":"Reddit","n":2},{"name":"","n":4},{"name":"Gone","n":0}]}"""))
        assertEquals(mapOf("vela" to 7L, "reddit" to 2L), top)
        val apps = AppStoops.convert(r, top).map { json.decodeFromJsonElement(com.orion.store.data.AppItem.serializer(), it) }
        assertEquals(listOf(4.6 to 12, null to null, null to null), apps.map { it.rating to it.ratingCount })
        assertEquals(listOf(2L, null, 7L), apps.map { it.downloadCount })
        assertEquals(listOf("vela", "reddit"), com.orion.store.data.Ratings.topDownloaded(apps).map { it.id })
    }

    @Test fun oneFiveStarVoteDoesNotBeatManyGoodOnes() {
        fun app(id: String, avg: Double?, n: Int?) = com.orion.store.data.AppItem(id = id, name = id, rating = avg, ratingCount = n)
        val l = listOf(app("one", 5.0, 1), app("many", 4.6, 40), app("none", null, null), app("bad", 2.0, 10))
        assertEquals(listOf("many", "one", "bad"), com.orion.store.data.Ratings.topRated(l).map { it.id })
        assertEquals(null, com.orion.store.data.Ratings.score(l[2])); assertEquals("4.6", com.orion.store.data.Ratings.label(4.62))
        val sorted = CatalogProcessor.search("", "All", com.orion.store.data.SortOption.TOP_RATED, l)
        assertEquals(listOf("many", "one", "bad", "none"), sorted.map { it.id })
    }
}
