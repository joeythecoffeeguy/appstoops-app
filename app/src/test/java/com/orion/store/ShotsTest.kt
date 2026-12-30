package com.orion.store

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.allowHardware
import coil3.imageDecoderEnabled
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.orion.store.data.Tab
import com.orion.store.ui.MainViewModel
import com.orion.store.ui.OrionRoot
import com.orion.store.ui.Overlay
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Dev-only visual harness: renders the real app (live catalog) and writes PNGs to app/build/shots. `-Pshots=all` or `-Pshots=home,detail`. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val want = System.getProperty("orion.shots").orEmpty().split(',').filter { it.isNotBlank() }.toSet()

    private fun pump(ms: Long) = repeat((ms / 50).toInt()) {
        Thread.sleep(25); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); rule.mainClock.advanceTimeBy(50)
    }

    @OptIn(coil3.annotation.DelicateCoilApi::class)
    private fun boot(): MainViewModel {
        java.io.File("build/shots").mkdirs(); org.robolectric.shadows.ShadowLog.stream = java.io.PrintStream(java.io.File("build/shots/log.txt"))
        SingletonImageLoader.setUnsafe { ImageLoader.Builder(it).allowHardware(false).imageDecoderEnabled(false).build() }
        val vm = MainViewModel(ApplicationProvider.getApplicationContext())
        vm.set { it.copy(hasSeenModernUITutorial = true, seenNativeWelcome = true, seenFlags = it.seenFlags + "tour=1" + "guide=${com.orion.store.ui.STORE_VERSION}", theme = System.getProperty("orion.theme") ?: "light") }
        if (System.getProperty("orion.shots").orEmpty().contains("ann")) vm.announceNow = true
        rule.mainClock.autoAdvance = false
        rule.setContent { OrionRoot(vm) }
        var waited = 0L
        while ((vm.loading || vm.allApps().isEmpty()) && waited < 60_000) { pump(500); waited += 500 }
        pump(4000); vm.overlays.clear(); vm.guidePrompt = false; vm.tour = false
        return vm
    }

    /** Fling the visible vertical scroller (topmost overlay with [last]) to its end. */
    private fun end(last: Boolean = false) {
        pump(1500)
        val all = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).filter(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        (if (last) all.onLast() else all.onFirst()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
    }

    private val opts = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = .5))

    /** Long-page captures: -Pshots=tall */
    @Config(sdk = [35], qualifiers = "w400dp-h2600dp-xhdpi")
    @Test fun tall() {
        assumeTrue("tall" in want)
        val vm = boot()
        fun cap(n: String, setup: () -> Unit) { setup(); pump(4000); captureScreenRoboImage("build/shots/tall-$n.png", roborazziOptions = opts) }
        cap("modern") { vm.set { it.copy(storeLayout = "modern") } }
        cap("modern2") {
            rule.onAllNodes(hasScrollToIndexAction()).filter(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performScrollToIndex(9)
        }
        cap("pc") { vm.navTo(Tab.PC) }
        cap("guardian") { vm.openSettings("installer"); pump(2500); rule.onAllNodesWithText("Guardian").onFirst().performClick() }
        cap("detail") { vm.navTo(Tab.ANDROID); vm.selectApp(vm.allApps().first { it.platform == "Android" && it.screenshots.isNotEmpty() && it.patches.isNotEmpty() }) }
    }

    /** Every settings page drawn in full, so an item that cannot draw fails here instead of on a phone: -Pshots=tallsettings */
    @Config(sdk = [35], qualifiers = "w400dp-h6400dp-xhdpi")
    @Test fun tallsettings() {
        assumeTrue("tallsettings" in want)
        val vm = boot()
        listOf("visuals", "interface", "network", "installer", "sounds", "identity", "updates", "storage", "ai", "about", "dev").forEach { m ->
            vm.overlays.clear(); pump(500); vm.openSettings(m); pump(4000)
            captureScreenRoboImage("build/shots/tallsettings-$m.png", roborazziOptions = opts)
        }
    }

    /** Frames right after tapping a lane arrow on modern home: -Pshots=catnav */
    @Test fun catnav() {
        assumeTrue("catnav" in want)
        val vm = boot()
        vm.set { it.copy(storeLayout = "modern") }; pump(3000)
        vm.categoryNavigate("Media")
        listOf(16L, 100L, 300L, 700L, 1500L).fold(0L) { prev, at -> pump(at - prev); captureScreenRoboImage("build/shots/catnav-$at.png", roborazziOptions = opts); at }
    }

    /** Frames after backing out of a detail opened from the Recommended carousel: -Pshots=recback */
    @Test fun recback() {
        assumeTrue("recback" in want)
        val vm = boot()
        vm.set { it.copy(storeLayout = "modern") }; vm.navTo(Tab.ANDROID); pump(3000)
        rule.onAllNodes(androidx.compose.ui.test.hasScrollToKeyAction()).onFirst().performScrollToKey("recommended_daily"); pump(2000)
        val app = vm.collections.first { it.id == "recommended_daily" }.apps.first()
        captureScreenRoboImage("build/shots/recback-0before.png", roborazziOptions = opts)
        vm.selectApp(app, "recommended_daily"); pump(2500)
        vm.selectedApp = null
        listOf(16L, 50L, 100L, 200L, 350L, 600L, 1200L).fold(0L) { prev, at -> pump(at - prev); captureScreenRoboImage("build/shots/recback-$at.png", roborazziOptions = opts); at }
    }

    /** Splash mark as a PNG: -Pshots=splash */
    @Test fun splash() {
        assumeTrue("splash" in want)
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val d = androidx.core.content.ContextCompat.getDrawable(ctx, com.orion.store.R.drawable.ic_splash)!!
        val b = android.graphics.Bitmap.createBitmap(576, 576, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b); c.drawColor(ctx.getColor(com.orion.store.R.color.splash_bg)); d.setBounds(0, 0, 576, 576); d.draw(c)
        java.io.File("build/shots").mkdirs(); java.io.FileOutputStream("build/shots/splash.png").use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** README gallery: -Pshots=readme, written to ../shots-readme */
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
    @Test fun readme() {
        assumeTrue("readme" in want)
        val vm = boot(); java.io.File("../shots-readme").mkdirs()
        val full = RoborazziOptions(recordOptions = RoborazziOptions.RecordOptions(resizeScale = .6))
        fun cap(n: String, setup: () -> Unit) { setup(); pump(4000); captureScreenRoboImage("../shots-readme/$n.png", roborazziOptions = full) }
        val apps = vm.allApps().filter { it.platform == "Android" }
        val now = System.currentTimeMillis()
        vm.set { it.copy(storeLayout = "modern", adWatchCount = 120, submissionCount = 12, dinoHighScore = 820, unlockedBadges = listOf("Dino Rookie", "Dino Master"),
            showcasedBadges = listOf("Supernova", "Merge Tamer", "Guardian"), userProfile = com.orion.store.data.UserProfile("Orion Pilot", "astro", null, now)) }
        vm.upd { it.copy(appLibrary = apps.take(4).associate { a -> a.id to com.orion.store.data.LibraryEntry("downloaded", null, a.latestVersion, now, null, now) }, favorites = apps.take(3).map { it.id }) }
        cap("01-home") { vm.navTo(Tab.ANDROID) }
        cap("02-detail") { vm.selectApp(apps.first { it.screenshots.size >= 3 }, "list") }
        cap("03-myapps") { vm.selectedApp = null; vm.navTo(Tab.MYAPPS) }
        cap("04-about") { vm.navTo(Tab.ABOUT) }
        cap("05-profile") { vm.openProfileStats() }
        cap("06-badges") { pump(1500); rule.onAllNodesWithText("Badge collection").onFirst().performClick() }
        cap("07-quest") { vm.overlays.clear(); vm.set { it.copy(adWatchCount = 25) }; pump(1000); vm.open(Overlay.AD_DONATION) }
        cap("08-settings") { vm.overlays.clear(); pump(1000); vm.set { it.copy(adWatchCount = 120) }; vm.openSettings() }
        cap("09-xtra") { vm.settingsMenu = "installer" }
        cap("10-welcome") { vm.overlays.clear(); pump(1000); vm.set { it.copy(seenNativeWelcome = false) } }
        cap("11-dark") { vm.set { it.copy(seenNativeWelcome = true, theme = "dark") }; pump(1500); vm.navTo(Tab.ANDROID) }
        cap("12-pc") { vm.navTo(Tab.PC) }
    }

    @Test fun shots() {
        assumeTrue(want.isNotEmpty() && "tall" !in want)
        val vm = boot()
        fun shot(name: String, setup: () -> Unit) {
            if ("all" !in want && name !in want) return
            vm.guidePrompt = false; vm.tour = false
            setup(); vm.guidePrompt = false; pump(3500)
            captureScreenRoboImage("build/shots/$name.png", roborazziOptions = opts)
        }
        shot("home") { vm.navTo(Tab.ANDROID); vm.switchDock(0) }
        shot("dock2") { vm.navTo(Tab.ANDROID); vm.switchDock(1) }
        shot("dockbar") { vm.set { it.copy(navDock = "bar") }; vm.navTo(Tab.ANDROID); vm.switchDock(0) }
        shot("search") { vm.navTo(Tab.ANDROID); vm.search("youtube") }
        shot("classic") { vm.set { it.copy(storeLayout = "classic") } }
        shot("classicaz") { vm.set { it.copy(storeLayout = "classic") }; vm.sort(com.orion.store.data.SortOption.NAME_ASC) }
        shot("network") { vm.openSettings("network") }
        shot("sounds") { vm.openSettings("sounds") }
        shot("backup") { vm.openSettings("identity") }
        shot("modern") { vm.set { it.copy(storeLayout = "modern") } }
        shot("pc") { vm.navTo(Tab.PC) }
        shot("tv") { vm.navTo(Tab.TV) }
        shot("detail") { vm.navTo(Tab.ANDROID); vm.selectApp(vm.allApps().first { it.platform == "Android" && it.screenshots.isNotEmpty() }, "list") }
        shot("detailpc") { vm.selectApp(vm.allApps().first { it.platform == "PC" }) }
        shot("myapps") { vm.selectedApp = null; vm.navTo(Tab.MYAPPS) }
        shot("about") { vm.navTo(Tab.ABOUT) }
        shot("aboutbadge") { vm.selectedApp = null; vm.navTo(Tab.ABOUT); vm.set { it.copy(showcasedBadges = listOf("Legend")) } }
        shot("androidend") { vm.selectedApp = null; vm.navTo(Tab.ANDROID); end() }
        shot("pcend") { vm.navTo(Tab.PC); end() }
        shot("tvend") { vm.navTo(Tab.TV); end() }
        shot("aboutend") { vm.navTo(Tab.ABOUT); end() }
        shot("settings") { vm.openSettings() }
        shot("settingslite") { vm.overlays.clear(); vm.tour = false; vm.set { it.copy(perfMode = "lite") }; vm.openSettings() }
        shot("settingsend") { vm.set { it.copy(perfMode = "balanced") }; vm.openSettings(); pump(1500); end(last = true) }
        shot("visuals") { vm.set { it.copy(perfMode = "balanced") }; vm.openSettings("visuals") }
        shot("visualsend") { vm.openSettings("visuals"); pump(1500); end(last = true) } // the launcher icon picker sits at the end of the page
        shot("visualslite") { vm.overlays.clear(); vm.tour = false; vm.set { it.copy(perfMode = "lite") }; vm.openSettings("visuals") }
        shot("palette") { vm.set { it.copy(perfMode = "balanced") }; vm.openSettings("visuals"); vm.set { it.copy(palette = "ocean", theme = "dusk") } }
        shot("xtra") { vm.settingsMenu = "installer" }
        shot("vt") { vm.close(Overlay.SETTINGS); vm.vtTarget = vm.allApps().first { it.platform == "Android" } }
        shot("submit") { vm.vtTarget = null; vm.open(Overlay.SUBMISSION) }
        shot("profile") { vm.close(Overlay.SUBMISSION); vm.openProfileStats() }
        shot("bundle") { vm.close(Overlay.PROFILE_STATS); vm.open(Overlay.CUSTOM_BUNDLE) }
        shot("dark") { vm.close(Overlay.CUSTOM_BUNDLE)
 vm.close(Overlay.SETTINGS); vm.navTo(Tab.ANDROID); vm.set { it.copy(theme = "dark") } }
        shot("profiledark") { vm.openProfileStats() }
        shot("darkdetail") { vm.selectApp(vm.allApps().first { it.platform == "Android" && it.screenshots.isNotEmpty() }) }
        // Redesigned screens: -Pshots=maint,badges,guardian,quest
        // The bell and the notification inbox with made-up notices: -Pshots=bell,inbox,inboxdark,notifyset
        shot("bell") {
            val now = System.currentTimeMillis(); val names = vm.allApps().filter { it.platform == "Android" }.take(3).map { it.name }
            vm.selectedApp = null; vm.overlays.clear(); vm.set { it.copy(theme = "light") }; vm.navTo(Tab.ANDROID)
            vm.upd { it.copy(inbox = listOf(
                com.orion.store.data.InboxItem("1", "news", "Please update MicroG", "Version 8 is needed for the patched Google apps to keep working. Open it and tap Update.", "app:MicroG", now - 5 * 60_000),
                com.orion.store.data.InboxItem("2", "update", "${names[0]} was updated", "Version 21.35.448 is ready. Tap to update.", "app:${names[0]}", now - 3 * 3600_000),
                com.orion.store.data.InboxItem("3", "new", "New app: ${names[1]}", "Tap to see it on AppStoops.", "app:${names[1]}", now - 26 * 3600_000, read = true),
                com.orion.store.data.InboxItem("4", "news", "Maintenance on Sunday", "The store will be offline for about an hour on Sunday morning while we move the files.", "", now - 2 * 24 * 3600_000L),
                com.orion.store.data.InboxItem("5", "update", "${names[2]} was updated", "Version 12.53.0 is on AppStoops.", "app:${names[2]}", now - 12 * 24 * 3600_000L, read = true),
            )) }
        }
        shot("inbox") { vm.open(Overlay.INBOX) }
        shot("inboxdark") { vm.set { it.copy(theme = "dark") } }
        shot("notifyset") { vm.overlays.clear(); vm.set { it.copy(theme = "light") }; pump(1000); vm.openSettings("network") }
        // Test builds box and a paused site with the owner's message: -Pshots=testset,testseton,paused
        shot("testset") { vm.selectedApp = null; vm.overlays.clear(); vm.set { it.copy(theme = "light", testCode = "") }; pump(800); vm.openSettings("network") }
        shot("testseton") { vm.set { it.copy(testCode = "stoops-testers") }; vm.config = (vm.config ?: com.orion.store.data.AppStoops.config()).copy(testBuilds = true) }
        shot("paused") { vm.overlays.clear(); vm.set { it.copy(testCode = "") }; vm.config = com.orion.store.data.AppStoops.config().copy(maintenanceMode = true, maintenanceMessage = "We are moving the files to a faster server. Back by noon.") }
        shot("pausedoff") { vm.config = com.orion.store.data.AppStoops.config() }
        shot("storeupdate") { vm.forcedTest = "ready_to_scan_or_install" }
        shot("storeupdateoff") { vm.forcedTest = null }
        // Ratings and download counts with made-up numbers: -Pshots=tophome,toprow,rated,ratedmine
        shot("tophome") {
            vm.selectedApp = null; vm.overlays.clear(); vm.set { it.copy(theme = "light") }; vm.navTo(Tab.ANDROID)
            val stars = listOf(4.8 to 31, 4.6 to 54, 4.4 to 17, 4.9 to 6, 3.9 to 22, 4.2 to 9); val dl = listOf(48L, 41L, 33L, 27L, 19L, 12L, 8L)
            vm.upd { st -> st.copy(apps = st.apps.mapIndexed { i, a -> a.copy(rating = stars.getOrNull(i)?.first, ratingCount = stars.getOrNull(i)?.second, downloadCount = dl.getOrNull(i - 6)) }) }
            vm.announceNow = false
        }
        shot("toplow") { vm.overlays.clear(); rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(1) }
        // an app without preview pictures, so the stars are on the first screen
        shot("rated") { val a = vm.allApps().first { it.rating != null && it.screenshots.isEmpty() }; vm.selectApp(a); pump(600); vm.set { it.copy(installedVersions = it.installedVersions + (a.id to a.version)) } }
        shot("ratedmine") { val a = vm.selectedApp!!; vm.set { it.copy(myRatings = it.myRatings + (a.id to 4)) } }
        // Account card, polls and the message thread, with made-up people, polls and messages: -Pshots=accout,accin,polls,chat,chatdark
        shot("accout") { vm.selectedApp = null; vm.overlays.clear(); vm.set { it.copy(theme = "light", authRefresh = "") }; pump(600); vm.openProfileStats() }
        shot("accin") {
            vm.set { it.copy(authRefresh = "p:x", authName = "Dana Levi", authEmail = "dana@example.com") }
            vm.polls = listOf(com.orion.store.data.Poll("p1", "Which app should we add next?", listOf(com.orion.store.data.PollOption("a", "Spotify"), com.orion.store.data.PollOption("b", "Telegram"), com.orion.store.data.PollOption("c", "Snapchat")), open = true),
                com.orion.store.data.Poll("p2", "Do you use the dark look?", listOf(com.orion.store.data.PollOption("y", "Yes, always", 62), com.orion.store.data.PollOption("s", "Sometimes", 21), com.orion.store.data.PollOption("n", "Never", 9)),
                    open = false, mine = true, results = true, total = 92, published = true, note = "Thanks for voting. Dark stays the default for new installs."))
            val t = System.currentTimeMillis()
            vm.upd { it.copy(teamChat = listOf(com.orion.store.data.TeamMsg("m1", t - 900_000, true, "Hi, YouTube says it needs MicroG but I already have it installed."),
                com.orion.store.data.TeamMsg("m2", t - 600_000, false, "Hi Dana. The patched Google apps need MicroG 8 now. Open MicroG in the store and tap Update, then open YouTube again."),
                com.orion.store.data.TeamMsg("m3", t - 300_000, true, "That fixed it, thank you!"), com.orion.store.data.TeamMsg("m4", t - 60_000, false, "Glad to hear it. Enjoy."))) }
        }
        shot("polls") { vm.overlays.clear(); pump(600); vm.open(Overlay.POLLS) }
        shot("chat") { vm.overlays.clear(); pump(600); vm.open(Overlay.TEAM_CHAT) }
        shot("chatdark") { vm.set { it.copy(theme = "dark") } }
        shot("chatoff") { vm.overlays.clear(); vm.set { it.copy(theme = "light", authRefresh = "", authName = "", authEmail = "") }; vm.polls = emptyList(); vm.upd { it.copy(teamChat = emptyList()) } }
        // The switch fixes, with the live list: -Pshots=sw_home,sw_enh,sw_note,sw_feat,sw_works,sw_src,sw_ask
        shot("sw_home") { vm.selectedApp = null; vm.overlays.clear(); vm.set { it.copy(theme = "light") }; vm.navTo(Tab.ANDROID); vm.restoreBrowse() }
        shot("sw_enh") { vm.filterCategory("Enhanced") }
        fun page(name: String, at: Int, installed: Boolean = false) {
            vm.overlays.clear(); val a = vm.allApps().first { it.name == name }; vm.selectApp(a); pump(700)
            if (installed) vm.set { it.copy(installedVersions = it.installedVersions + (a.id to a.version)) }
            pump(300); val lists = rule.onAllNodes(hasScrollToIndexAction()); repeat(lists.fetchSemanticsNodes().size) { i -> runCatching { lists[i].performScrollToIndex(at) } }
        }
        shot("sw_note") { vm.restoreBrowse(); page("Telegram", 3) }
        shot("sw_feat") { page("Laya", 4) }
        shot("sw_works") { page("YouTube Morphe", 5, installed = true) }
        shot("sw_src") { page("YouTube Morphe", 8, installed = true) }
        shot("sw_ask") { vm.selectedApp = null; pump(400); vm.open(Overlay.AI) }
        // Downloads: a waiting file for an app already on the phone says Update, a new one says Install: -Pshots=sw_queue
        shot("sw_queue") {
            vm.selectedApp = null; vm.overlays.clear(); val two = vm.allApps().filter { it.name == "BitChord" || it.name == "YTDLnis" }
            vm.set { it.copy(theme = "light", installedVersions = it.installedVersions + (two[0].id to "1.0")) }
            vm.upd { st -> st.copy(readyToInstall = two.associate { it.id to "${it.id}.apk" }) }; pump(400); vm.open(Overlay.DOWNLOADS)
        }
        shot("maint") { vm.selectedApp = null; vm.overlays.clear(); vm.set { it.copy(theme = "light", localMaintenanceMode = true) } }
        shot("badges") {
            vm.set { it.copy(localMaintenanceMode = false, adWatchCount = 37, dinoHighScore = 450, unlockedBadges = listOf("Dino Rookie")) }; pump(1500)
            vm.openProfileStats(); pump(2500); rule.onAllNodesWithText("Badge collection").onFirst().performClick()
        }
        shot("guardian") { vm.overlays.clear(); pump(1000); vm.openSettings("installer"); pump(2500); rule.onAllNodesWithText("Guardian").onFirst().performClick() }
        shot("silver") { vm.overlays.clear(); vm.set { it.copy(adWatchCount = 150) }; pump(1000); vm.openProfileStats() }
        shot("gold") { vm.overlays.clear(); vm.set { it.copy(adWatchCount = 400) }; pump(1000); vm.openProfileStats() }
        shot("devsettings") { vm.overlays.clear(); vm.set { it.copy(isDevUnlocked = true) }; pump(1000); vm.openSettings("developer"); pump(1500); end(last = true) }
        shot("sign") {
            vm.overlays.clear(); vm.set { it.copy(signatureInk = 1, pilotSignature = "0.10,0.60 0.20,0.30 0.30,0.70 0.40,0.35 0.50,0.65|0.55,0.60 0.70,0.40 0.85,0.62") }; pump(800)
            vm.openProfileStats(); pump(2500); rule.onAllNodesWithText("ORION PILOT", substring = true).onFirst().performClick()
        }
        shot("connect") { vm.overlays.clear(); vm.set { it.copy(localMaintenanceMode = false) }; vm.navTo(Tab.ABOUT); pump(1500); pump(1500); rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).filter(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).onFirst().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1100f) } }
        shot("welcome") { vm.overlays.clear(); vm.set { it.copy(localMaintenanceMode = false, seenNativeWelcome = false) }; vm.migratedFromWeb = true }
        shot("ignored") { vm.set { it.copy(seenNativeWelcome = true, ignoredUpdates = vm.allApps().take(2).associate { a -> a.id to com.orion.store.data.IgnoredUpdate("never") }) }; pump(1000); vm.navTo(Tab.MYAPPS) }
        shot("quest") { vm.overlays.clear(); vm.set { it.copy(adWatchCount = 25) }; pump(1000); vm.open(Overlay.AD_DONATION) }
        shot("compact") { vm.overlays.clear(); vm.tour = false; vm.navTo(Tab.ANDROID); vm.set { it.copy(storeLayout = "classic", compactMode = true, adWatchCount = 0) } }
        shot("ai") { vm.set { it.copy(storeLayout = "modern", compactMode = false) }; pump(1000); vm.open(Overlay.AI) }
        shot("aihero") { vm.set { it.copy(aiKeys = mapOf("gemini" to "k")) } }
        shot("aichat") {
            vm.overlays.remove(Overlay.TUTORIAL)
            val apps = vm.allApps().filter { it.category.contains("Music", true) }.take(3)
            vm.ai.messages += com.orion.store.ui.AiMsg(true, "I want an app to listen to music for free")
            vm.ai.messages += com.orion.store.ui.AiMsg(false, "Here are great free music apps from the catalog. All of them stream without ads.", apps)
        }
        shot("maker") { vm.overlays.clear(); vm.ai.clear(); pump(800); vm.openSettings("visuals"); pump(2500); rule.onAllNodesWithText("Make").onFirst().performScrollTo().performClick() }
        shot("aisettings") { vm.overlays.clear(); vm.set { it.copy(storeLayout = "modern", compactMode = false) }; pump(800); vm.openSettings("interface"); pump(2500)
            rule.onAllNodesWithText("Provider and key").onFirst().performScrollTo().performClick() }
        shot("guidechips") { vm.overlays.clear(); pump(800); vm.open(Overlay.GUIDE); pump(2500); end() }
        shot("doubledock") {
            vm.overlays.clear(); vm.tour = false
            vm.set { it.copy(storeLayout = "modern", dock2Enabled = true, navDock = "pill") }
            vm.openSettings("visuals"); pump(2000)
            rule.onAllNodesWithText("Arrange docks").onFirst().performScrollTo().performClick()
            pump(1500)
        }
        shot("relay") {
            vm.overlays.clear(); vm.tour = false
            vm.set { it.copy(navDock = "pill") }
            vm.shizuCache = com.orion.store.data.ShizuCache(
                fetchedAt = System.currentTimeMillis(),
                apps = listOf(
                    com.orion.store.data.ShizuAppSummary(slug = "hail", name = "Hail", description = "Freeze Android apps via Shizuku or Dhizuku", license = "GPL-3.0", isRecommended = true, dhizukuDeclared = true, packageName = "com.aistra.hail", versionName = "1.8.0", categorySlug = "apps/app-managers", authorName = "aistra0528", stars = 4200),
                    com.orion.store.data.ShizuAppSummary(slug = "installwithoptions", name = "InstallWithOptions", description = "Install APKs using Shizuku with advanced flags", license = "GPL-3.0", isRecommended = true, packageName = "dev.zwander.installwithoptions", versionName = "0.7.0", categorySlug = "apps/app-managers", authorName = "zacharee", stars = 1850),
                ),
                categories = listOf(com.orion.store.data.ShizuCategoryNode(slug = "apps/app-managers", name = "App Managers", appCount = 2)),
                trending = listOf(com.orion.store.data.ShizuTrendingItem(slug = "hail", installs = 1200, delta = 120)),
            )
            vm.navTo(Tab.SHIZU)
        }
        shot("magisk") {
            vm.overlays.clear(); vm.tour = false
            vm.set { it.copy(navDock = "pill") }
            vm.magiskCache = com.orion.store.data.MagiskCache(
                fetchedAt = System.currentTimeMillis(),
                modules = listOf(
                    com.orion.store.data.MagiskModule(id = "zygisk_lsposed", name = "LSPosed", version = "v1.9.3", versionCode = 7024, author = "LSPosed", description = "Zygisk ART hooking framework for Android", minApi = 27, verified = true, stars = 980, size = 2400000L, sourceUrl = "https://github.com/JingMatrix/LSPosed", zipUrl = "https://github.com/JingMatrix/LSPosed/releases/download/v1.9.3/LSPosed.zip"),
                    com.orion.store.data.MagiskModule(id = "playintegrityfix", name = "Play Integrity Fix", version = "v18.0", versionCode = 18000, author = "chiteroman", description = "Pass Play Integrity basic and device verdicts", minApi = 26, verified = true, stars = 2100, size = 512000L),
                ),
            )
            vm.navTo(Tab.MAGISK)
        }
    }

    /** Small phone with a bigger font, like budget HiOS phones: -Pshots=smallcompact */
    @Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi", fontScale = 1.15f)
    @Test fun smallcompact() {
        assumeTrue("smallcompact" in want)
        val vm = boot(); vm.tour = false
        vm.navTo(Tab.ANDROID); vm.set { it.copy(storeLayout = "classic", compactMode = true) }; pump(3500); captureScreenRoboImage("build/shots/smallcompact.png", roborazziOptions = opts)
    }

    /** Android TV in landscape: -Pshots=tvland */
    @Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
    @Test fun tvland() {
        assumeTrue("tvland" in want)
        val vm = boot()
        vm.navTo(Tab.TV); pump(3500); captureScreenRoboImage("build/shots/tvland.png", roborazziOptions = opts)
    }
}
