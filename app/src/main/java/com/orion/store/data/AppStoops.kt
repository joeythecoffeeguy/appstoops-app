package com.orion.store.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * AppStoops catalog adapter (added for the AppStoops build, not part of upstream Orion Store).
 * Reads the list appstoops.com serves and reshapes every entry into the app shape the rest of the store expects,
 * so the store runs on the AppStoops catalog alone: no Orion-Data config, mirror or stars are fetched.
 */
object AppStoops {
    const val SITE = "https://appstoops.com"
    const val CATALOG = "$SITE/apps.json"
    /** The site hides apps that come in pieces from app versions that cannot install them; this build can. */
    val HEADERS: Map<String, String> get() = headers(com.orion.store.BuildConfig.VERSION_NAME, runCatching { com.orion.store.ui.Store.settings.value.pushDev }.getOrDefault(""),
        "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim())

    /**
     * What every request to the site carries: the app's version, and the phone's random id and model so the owner's
     * "which versions are out there" count includes this app (the old app sent the same three).
     * A tester build's "0.1.0-test" would read as too old for apps in pieces, so anything under 1.20.1 says 1.20.1.
     */
    fun headers(version: String, phone: String, model: String): Map<String, String> = buildMap {
        val m = Regex("""^(\d+)\.(\d+)""").find(version)
        val real = m != null && (m.groupValues[1].toInt() > 1 || (m.groupValues[1].toInt() == 1 && m.groupValues[2].toInt() > 20))
        put("x-appstoops-ver", if (real) version.take(20) else "1.20.1")
        if (AccountRules.okPhoneId(phone)) { put("x-appstoops-dev", phone); put("x-appstoops-model", model.filter { it.code in 32..126 }.take(50)) }
    }
    const val SOURCE_LABEL = "AppStoops"
    /**
     * Orbit (following any app straight from its source) is not offered to people in AppStoops: the store's own list is
     * what they get, and new sources are handled in the admin app. Off hides the tab, its settings, guide chapter, menu
     * rows and links, and stops its background reads. The release reader underneath stays: store apps that follow a
     * project use it.
     */
    const val ORBIT = false
    /** Tag on an app whose version here is a test build, seen only with the test code. */
    const val TEST_TAG = "Test build"
    /** Where this build's source lives; shown on the About page next to the Orion Store credit. */
    const val UPSTREAM = "https://github.com/RookieEnough/Orion-Store"

    /** This build's own source, as the GPL asks. */
    /** The site's categories are typed by hand, so "tools" and "Tools" both exist: one spelling, first letter upper case. */
    fun category(raw: String): String = raw.trim().replace(Regex("\\s+"), " ").ifEmpty { "Utility" }.replaceFirstChar { it.uppercase() }

    const val SOURCE = "https://github.com/joeythecoffeeguy/appstoops-app"
    const val LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
    /** Screens that belong to Orion's own developer (ads, app submissions to Orion's catalog, Orion's release notes). They never open here. */
    val OFF = setOf(com.orion.store.ui.Overlay.SUBMISSION, com.orion.store.ui.Overlay.AD_DONATION, com.orion.store.ui.Overlay.RELEASE_NOTES)

    /** Ids of apps the site marks as needing microG, refreshed on every catalog load. */
    @Volatile var microG: Set<String> = emptySet()

    private fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.trim().orEmpty()
    private fun JsonObject.l(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
    private fun JsonObject.b(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull == "true"
    private fun JsonObject.strings(k: String) = (get(k) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null } }

    fun abs(path: String): String = when {
        path.isBlank() -> ""
        path.startsWith("https://") -> path
        path.startsWith("/") -> SITE + path
        else -> ""
    }

    fun idOf(name: String): String = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /** Untouched apps are uploaded with "Patched with" left blank, or starting "original" / "no patch". */
    fun isOriginal(patchedWith: String): Boolean = patchedWith.isBlank() || patchedWith.lowercase().let { it.startsWith("original") || it.startsWith("no patch") }

    private val KINDS = listOf("New" to Regex("""^(new|add(ed)?|feat(ure)?)\b""", RegexOption.IGNORE_CASE), "Fixed" to Regex("""^(fix(ed|es)?|bug)\b""", RegexOption.IGNORE_CASE),
        "Improved" to Regex("""^(improve[ds]?|change[ds]?|update[ds]?|perf|refactor|better)\b""", RegexOption.IGNORE_CASE))

    /**
     * "New: x" / "Fix [y]: z" lines grouped under plain New / Improved / Fixed headings (as the old app showed them);
     * lines that say neither stay a plain list on top.
     */
    fun notes(changes: List<String>): String {
        val groups = LinkedHashMap<String, MutableList<String>>()
        for (c in changes) {
            val kind = KINDS.firstOrNull { it.second.containsMatchIn(c) }?.first.orEmpty()
            val text = if (kind.isEmpty()) c else c.replaceFirst(Regex("""^\w+\s*:\s*"""), "").replaceFirst(Regex("""^\w+\s+(?=\[)"""), "")
            groups.getOrPut(kind) { ArrayList() } += text.ifBlank { c }
        }
        if (groups.keys.all { it.isEmpty() }) return changes.joinToString("\n") { "- $it" }
        return listOf("", "New", "Improved", "Fixed").mapNotNull { k -> groups[k]?.let { l -> (if (k.isEmpty()) "" else "### $k\n") + l.joinToString("\n") { "- $it" } } }.joinToString("\n\n")
    }

    /** The store's own microG entry: an app named exactly "MicroG" whose package ends ".gms". Patched Google apps need that one. */
    fun microGApp(apps: List<AppItem>): AppItem? = apps.firstOrNull { it.name.equals("MicroG", ignoreCase = true) && it.packageName.orEmpty().endsWith(".gms") }

    /** The SHA-256 the site lists for a file address, if it is one of the site's files. */
    fun sumOf(url: String, apps: List<AppItem>): String? = if (!url.startsWith("$SITE/")) null else apps.firstNotNullOfOrNull { it.site?.sums?.get(url) }

    /** A file per chip from the site's `variants`; the name Orion's own picker understands. One file for several chips is "Universal". */
    fun archOf(abis: List<String>): String = when {
        abis.size != 1 -> "Universal"
        else -> when (abis[0]) { "arm64-v8a" -> "ARMv8a"; "armeabi-v7a" -> "ARMv7a"; "x86_64" -> "x86_64"; "x86" -> "x86"; else -> "Universal" }
    }

    /** Days an app counts as new after it first went up. */
    const val NEW_DAYS = 7
    const val NEW_TAG = "New"

    /** Newest first: by the day this copy went up, then by when the app was first added; apps the site says nothing about keep their place at the end. */
    fun latest(apps: List<AppItem>): List<AppItem> = apps.reversed().sortedWith(
        compareByDescending<AppItem> { a -> a.variants.maxOfOrNull { it.date.take(10) }.orEmpty() }.thenByDescending { it.site?.added ?: 0L })

    /** The owner's bundles ("name" + app names) as the store's bundle row; null when the site has none. */
    fun bundles(r: JsonObject): List<ModuleConfig>? {
        val list = (r["bundles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { b ->
            val ids = b.strings("apps").map(::idOf).filter { it.isNotEmpty() }
            if (b.s("name").isEmpty() || ids.size < 2) null else ModuleBundleConfig("site-${idOf(b.s("name"))}", b.s("name"), b.s("desc").ifEmpty { null }, ids)
        }
        return if (list.isEmpty()) null else listOf(ModuleConfig("site_bundles", "recommendation_bundles", "Bundles", "Several apps in one go", insertAfterCategory = 1.0, bundles = list))
    }

    /** The app's page on the site; the app opens it too. */
    fun webLink(id: String) = "$SITE/#app-$id"

    /** The app a site link points at ("/#app-<id>" or "/<id>"), "" for the front page, null for a link the app does not show (a file, the admin page). */
    fun linkId(path: String?, fragment: String?): String? {
        val p = path.orEmpty().trim('/'); val f = fragment.orEmpty()
        if (f.startsWith("app-")) return f.removePrefix("app-")
        if (p.isEmpty() || p == "whats-new") return ""
        if ("/" in p || "." in p || p in setOf("admin", "api", "files", "icons", "tg")) return null
        return p
    }

    fun config(): StoreConfig = StoreConfig(appsJsonUrl = CATALOG, enableRebuildDateCheck = true, storeBeta = StoreBetaConfig(enabled = false))

    /** The package this build is installed as. The catalog entry with the same package is the store itself. */
    val SELF_PKG: String get() = com.orion.store.BuildConfig.APPLICATION_ID
    /** The name of the store's own entry on the site (the app people have today). It is never listed as an app to install. */
    const val STORE_NAME = "AppStoops"

    /** The list address; with a test code the site adds the test builds that code unlocks. */
    fun catalogUrl(testCode: String): String = testCode.trim().let { if (it.isEmpty()) CATALOG else "$CATALOG?beta=${java.net.URLEncoder.encode(it, "UTF-8")}" }

    private fun isStore(o: JsonObject) = o.s("pkg") == SELF_PKG || o.s("name").equals(STORE_NAME, ignoreCase = true)

    /**
     * What the site says about the store itself, in the shape Orion's own gates read:
     * a paused site is maintenance mode, the owner's banner is the announcement, and the catalog entry with this build's
     * package is the newest store version with its download (Orion's store-update flow takes it from there).
     * [testBuilds] is true when the site accepted the test code.
     */
    fun config(root: JsonElement): StoreConfig {
        val r = root as? JsonObject ?: return config()
        val self = (r["apps"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.firstOrNull { it.s("pkg") == SELF_PKG && it.s("file").isNotEmpty() }
        return config().copy(
            maintenanceMode = r.b("paused"), maintenanceMessage = r.s("message").ifEmpty { null },
            announcement = (r["announcement"] as? JsonObject)?.s("text")?.ifEmpty { null },
            latestStoreVersion = self?.let { it.s("vname").ifEmpty { it.s("version") } }?.ifEmpty { null },
            storeDownloadUrl = self?.let { abs(it.s("file")) }?.ifEmpty { null },
            testBuilds = r.b("betaOk"),
            storefrontModules = bundles(r),
        )
    }

    /** True when the site answered "paused": an empty list is then the right answer, not a failed load. */
    fun paused(root: JsonElement) = (root as? JsonObject)?.b("paused") == true

    private val LINK_KEYS = listOf("githubRepo", "gitlabRepo", "gitlabDomain", "codebergRepo", "repoUrl")

    /**
     * Where the store looks for newer versions of an app by itself (GitHub, GitLab or Codeberg releases), if anywhere.
     * The site's own link fields win. Without them an untouched app whose source link is a repository follows that repository:
     * its releases are the developer's own files, so they carry the same signature as the copy on AppStoops.
     * A changed (enhanced) app never follows its source link: that would be the original app, signed by someone else.
     * `"follow": false` on the site switches this off for one app.
     */
    fun link(o: JsonObject, original: Boolean): Map<String, String> {
        if ((o["follow"] as? JsonPrimitive)?.contentOrNull == "false") return emptyMap()
        val own = LINK_KEYS.mapNotNull { k -> o.s(k).ifEmpty { null }?.let { k to it } }.toMap()
        val kw = o.s("releaseKeyword").ifEmpty { null }
        if (own.isNotEmpty()) return if (kw == null) own else own + ("releaseKeyword" to kw)
        if (!original) return emptyMap()
        val r = parseRepoSource(o.s("source")) ?: return emptyMap()
        val base = "https://${r.domain?.ifBlank { null } ?: when (r.provider) { "github" -> "github.com"; "gitlab" -> "gitlab.com"; else -> "codeberg.org" }}/${r.repoPath}"
        return if (kw == null) mapOf("repoUrl" to base) else mapOf("repoUrl" to base, "releaseKeyword" to kw)
    }

    /**
     * Background pass: the newest release of every installed app that follows a repository, read from the repository itself.
     * An app whose repository cannot be read keeps what the site lists.
     */
    suspend fun followLive(apps: List<AppItem>, installed: Set<String>, tokens: HostTokens): List<AppItem> = apps.map { app ->
        val r = if (app.id in installed) appRepo(app) else null
        if (r == null) app else runCatching {
            val url = "https://${r.domain?.ifBlank { null } ?: when (r.provider) { "github" -> "github.com"; "gitlab" -> "gitlab.com"; else -> "codeberg.org" }}/${r.repoPath}"
            val live = Orbit.fetchRawReleases(OrbitApp(id = app.id, url = url, packageName = app.packageName, apkFilter = app.releaseKeyword.orEmpty(), includePre = true), tokens)
            if (live.isEmpty()) app
            else CatalogProcessor.processItem(app, (CatalogProcessor.mirrorKeys(app) + r.repoPath.lowercase()).distinct().associateWith { live })
        }.getOrDefault(app)
    }

    /** The site's `{apps: [...]}` as the array of store apps. Entries without a name or a file are dropped. */
    /** True for an app whose file comes from appstoops.com: that list is always read live, never from a mirror. */
    fun hosts(app: AppItem): Boolean = app.downloadUrl.startsWith("$SITE/")
    /** An enhanced AppStoops app: it can be made again with newer patches without its version number changing. */
    fun remade(app: AppItem): Boolean = hosts(app) && app.tags.any { it == "Enhanced" }

    /** [top] is the site's "most downloaded lately" list (app id to count); those apps carry it as their download count. */
    fun convert(root: JsonElement, top: Map<String, Long> = emptyMap(), now: Long = System.currentTimeMillis()): JsonArray {
        val apps = ((root as? JsonObject)?.get("apps") as? JsonArray).orEmpty()
        val needMicroG = HashSet<String>()
        val out = buildJsonArray {
            for (e in apps) {
                val o = e as? JsonObject ?: continue
                if (isStore(o)) continue   // the store itself: offered by the store-update flow, not as an app
                val name = o.s("name"); val file = abs(o.s("file"))
                if (name.isEmpty() || file.isEmpty()) continue
                val id = idOf(name).ifEmpty { continue }
                if (o.b("microg")) needMicroG += id
                val version = o.s("vname").ifEmpty { o.s("version") }.ifEmpty { "Latest" }
                val patchedWith = o.s("patchedWith"); val original = isOriginal(patchedWith)
                val about = o.s("about"); val short = o.s("description")
                add(buildJsonObject {
                    put("id", id); put("name", name)
                    put("description", listOf(short, about).filter { it.isNotEmpty() }.joinToString("\n\n"))
                    put("icon", abs(o.s("icon")))
                    put("version", version); put("latestVersion", version)
                    // The day this copy went up. A patched app made again with newer patches keeps its version number, so the day is
                    // what tells a newer copy from the one on the phone (Orion's own same-version check reads it from here).
                    val day = o.s("date").takeIf { it.length >= 10 }
                    // A file per chip where the site has them (the picker takes the phone's own, one file for all chips last)
                    val perChip = (o["variants"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { abs(it.s("file")).isNotEmpty() }
                    val sums = LinkedHashMap<String, String>()
                    o.s("sha256").takeIf { it.length == 64 }?.let { sums[file] = it.lowercase() }
                    perChip.forEach { v -> v.s("sha256").takeIf { it.length == 64 }?.let { sums[abs(v.s("file"))] = it.lowercase() } }
                    if (perChip.size > 1) putJsonArray("variants") {
                        perChip.sortedBy { if (archOf(it.strings("abis")) == "Universal") 1 else 0 }.forEach { v ->
                            add(buildJsonObject { put("arch", archOf(v.strings("abis"))); put("url", abs(v.s("file"))); day?.let { put("date", it) }; v.l("bytes")?.takeIf { it > 0 }?.let { put("size", it) } })
                        }
                    } else if (day != null) putJsonArray("variants") { add(buildJsonObject { put("arch", "Universal"); put("url", file); put("date", day); o.l("bytes")?.takeIf { it > 0 }?.let { put("size", it) } }) }
                    val prev = (o["previous"] as? JsonObject)?.takeIf { abs(it.s("file")).isNotEmpty() && it.s("version").isNotEmpty() }
                    prev?.s("sha256")?.takeIf { it.length == 64 }?.let { sums[abs(prev.s("file"))] = it.lowercase() }
                    put("site", buildJsonObject {
                        put("sig", o.s("sig").lowercase()); put("microG", o.b("microg")); put("license", o.s("license")); put("note", o.s("note"))
                        put("version", o.s("version")); put("name", name)
                        put("added", o.l("added") ?: 0)
                        (o["works"] as? JsonObject)?.let { w -> put("worksYes", w.l("yes") ?: 0); put("worksNo", w.l("no") ?: 0) }
                        put("sums", buildJsonObject { sums.forEach { (k, v) -> put(k, v) } })
                        putJsonArray("features") {
                            (o["features"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.forEach { g ->
                                val items = g.strings("items"); if (items.isNotEmpty()) add(buildJsonObject { put("title", g.s("h")); putJsonArray("items") { items.forEach { add(JsonPrimitive(it)) } } })
                            }
                        }
                        prev?.let { p -> put("previous", buildJsonObject { put("version", p.s("version")); put("date", p.s("date")); put("url", abs(p.s("file"))); p.l("bytes")?.takeIf { it > 0 }?.let { put("size", it) } }) }
                    })
                    put("downloadUrl", file) // a set of pieces is stored under a name ending .apk; the installer reads the file itself to tell
                    o.s("pkg").ifEmpty { null }?.let { put("packageName", it) }
                    put("category", category(o.s("category")))
                    val fresh = (o.l("added") ?: 0).let { it > 0 && now - it < NEW_DAYS * 86_400_000L }
                    putJsonArray("tags") { add(JsonPrimitive(if (original) "Original" else "Enhanced")); if (fresh) add(JsonPrimitive(NEW_TAG)); if (o.b("isBeta")) add(JsonPrimitive(TEST_TAG)) }
                    put("platform", Platform.ANDROID)
                    put("size", CatalogProcessor.formatSize(o.l("bytes")))
                    // a test build says so wherever the app's maker is shown (list rows and the app page)
                    put("author", (if (original) "Original" else patchedWith).let { if (o.b("isBeta")) "$TEST_TAG · $it" else it })
                    putJsonArray("screenshots") { o.strings("screenshots").map(::abs).filter { it.isNotEmpty() }.forEach { add(JsonPrimitive(it)) } }
                    o.s("source").takeIf { it.startsWith("https://") }?.let { put("officialSite", it) }
                    link(o, original).forEach { (k, v) -> put(k, v) }
                    notes(o.strings("changes")).ifEmpty { null }?.let { put("releaseNotes", it) }
                    (o["rating"] as? JsonObject)?.let { r ->
                        val n = r.l("n")?.toInt() ?: 0; val avg = r.s("avg").toDoubleOrNull()
                        if (n > 0 && avg != null && avg in 1.0..5.0) { put("rating", avg); put("ratingCount", n) }
                    }
                    top[id]?.let { put("downloadCount", it) }
                })
            }
        }
        microG = needMicroG
        return out
    }
}
