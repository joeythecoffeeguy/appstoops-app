package com.orion.store.data

import androidx.annotation.StringRes
import com.orion.store.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false; isLenient = true; encodeDefaults = true }

object Platform { const val ANDROID = "Android"; const val PC = "PC"; const val TV = "TV" }

/** What this device runs, read once at process start before any screen or background job asks. */
/** [lowEnd]: a low-RAM phone, under 4 GB, where Orion starts in Lite performance mode. */
object Device { @Volatile var isTv = false; @Volatile var lowEnd = false }

/** Android apps install everywhere; TV apps install natively too when Orion runs on a TV (beta). */
fun AppItem.installsHere() = platform == Platform.ANDROID || (platform == Platform.TV && Device.isTv)

enum class SortOption(val label: String, @StringRes val labelRes: Int) {
    HOME("Home Page", R.string.sort_home_page), NEWEST("Recently Added", R.string.sort_recently_added), MOST_STARRED("Most Starred", R.string.sort_most_starred), TOP_RATED("Top Rated", R.string.sort_top_rated),
    MOST_DOWNLOADED("Most Downloaded", R.string.sort_most_downloaded), RECENTLY_UPDATED("Recently Updated", R.string.sort_recently_updated), NAME_ASC("Name (A-Z)", R.string.sort_name_az)
}

enum class OrbitSort(val label: String, @StringRes val labelRes: Int) {
    UPDATE_DATE("Update Date", R.string.orbit_sort_update_date), DATE_ADDED("Date Added", R.string.orbit_sort_date_added), NAME("By Name", R.string.orbit_sort_by_name)
}

enum class Tab(val platform: String?) { ANDROID(Platform.ANDROID), PC(Platform.PC), TV(Platform.TV), ORBIT(null), SHIZU(null), MAGISK(null), MYAPPS(null), ABOUT(null), UPDATES(null) }

val STREAMS = listOf("Stable", "Beta", "Alpha", "Nightly")

@Serializable data class AppVariant(
    val arch: String = "",
    val url: String = "",
    val size: Long? = null,
    val name: String = "",
    val date: String = "",
    val id: Long? = null,
)

/** [tag]: the release tag it came from, used to fetch its release notes. [notes]: cleaned release notes when already bundled with the feed. [secondaryVariants]: valid APKs filtered out by listing keywords so users can still reveal them manually. */
@Serializable data class VersionOption(
    val type: String = "Stable",
    val version: String = "",
    val date: String = "",
    val variants: List<AppVariant> = emptyList(),
    val tag: String = "",
    val notes: String = "",
    val id: Long? = null,
    val versionCode: Long? = null,
    val secondaryVariants: List<AppVariant> = emptyList(),
)

/** AppStoops: an older copy the site still keeps of an app, for going back one version. */
@Serializable data class SitePrev(val version: String = "", val date: String = "", val url: String = "", val size: Long? = null)
@Serializable data class FeatureGroup(val title: String = "", val items: List<String> = emptyList())
/**
 * AppStoops: what the site knows about its own copy of an app beyond Orion's fields.
 * [sig] is the SHA-256 of the certificate the file is signed with; [sums] maps each file address to its SHA-256.
 */
@Serializable data class SiteFacts(
    val sig: String = "", val sums: Map<String, String> = emptyMap(), val microG: Boolean = false,
    val license: String = "", val note: String = "", val features: List<FeatureGroup> = emptyList(),
    val worksYes: Int = 0, val worksNo: Int = 0, val added: Long = 0, val previous: SitePrev? = null,
    /** The version exactly as the site names it (what "works / doesn't work" is filed under). */
    val version: String = "", val name: String = "",
)

@Serializable data class AppItem(
    val id: String = "",
    val name: String = "Unknown App",
    val description: String = "",
    val icon: String = "",
    val version: String = "Latest",
    val latestVersion: String = "Latest",
    val downloadUrl: String = "#",
    val variants: List<AppVariant> = emptyList(),
    val availableVersions: List<VersionOption> = emptyList(),
    val repoUrl: String? = null,
    val githubRepo: String? = null,
    val gitlabRepo: String? = null,
    val codebergRepo: String? = null,
    val gitlabDomain: String? = null,
    val releaseKeyword: String? = null,
    val packageName: String? = null,
    val category: String = "Utility",
    val tags: List<String> = emptyList(),
    val platform: String = Platform.ANDROID,
    val size: String = "",
    val author: String = "Unknown",
    val screenshots: List<String> = emptyList(),
    val officialSite: String? = null,
    val patches: List<String> = emptyList(),
    /** GitHub stars from the data branch's stars.json, null when unknown. */
    val stars: Int? = null,
    /** Times the release files were downloaded, from the host, when it reports a count. */
    val downloadCount: Long? = null,
    /** AppStoops: average of the stars people gave (1 to 5) and how many rated; null when nobody did. */
    val rating: Double? = null,
    val ratingCount: Int? = null,
    val shizukuUsage: String? = null,
    val releaseNotes: String? = null,
    val site: SiteFacts? = null,
)

@Serializable data class SocialLinks(val github: String = "", val x: String = "", val discord: String = "", val coffee: String = "")
@Serializable data class DonationConfig(val kofiUrl: String? = null, val upiId: String? = null, val paypalUrl: String? = null)
@Serializable data class DevProfile(val name: String = "", val image: String? = null, val bio: String = "")
@Serializable data class FAQItem(val question: String = "", val answer: String = "", val icon: String = "")
@Serializable data class Notice(val id: String = "", val title: String = "", val message: String = "", val show: Boolean = false)
@Serializable data class PillConfig(val id: String? = null, val label: String? = null, val appId: String? = null, val tone: String? = null)
@Serializable data class ModuleBundleConfig(val id: String = "", val title: String = "", val description: String? = null, val appIds: List<String> = emptyList(), val color: String? = null, val badge: String? = null, val icon: String? = null, val monogram: String? = null)
@Serializable data class ModuleConfig(
    val id: String = "", val type: String = "", val title: String = "", val subtitle: String? = null, val platform: String? = null,
    val insertAfterCategory: Double? = null, val animation: String? = null, val appIds: List<String>? = null,
    val pills: List<PillConfig>? = null, val bundles: List<ModuleBundleConfig>? = null,
)

@Serializable data class StoreConfig(
    val appsJsonUrl: String = "",
    val mirrorJsonUrl: String? = null,
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String? = null,
    val announcement: String? = null,
    val notice: Notice? = null,
    val minStoreVersion: String? = null,
    val latestStoreVersion: String? = null,
    val storeDownloadUrl: String? = null,
    val socials: SocialLinks? = null,
    val donation: DonationConfig? = null,
    val devProfile: DevProfile? = null,
    val faqs: List<FAQItem>? = null,
    val supportEmail: String? = null,
    val easterEggUrl: String? = null,
    val leaderboardUrl: String? = null,
    val storefrontModules: List<ModuleConfig>? = null,
    /** Orion's own beta channel, published as GitHub pre-releases: same package, same signature, opt-in only. */
    val storeBeta: StoreBetaConfig? = null,
    val enableRebuildDateCheck: Boolean = true,
    /** AppStoops: the site accepted this phone's test code, so the list carries test builds. */
    val testBuilds: Boolean = false,
)

/** Beta build of Orion itself. `enabled = false` hides the toggle without shipping an app update. */
@Serializable data class StoreBetaConfig(
    val enabled: Boolean = true,
    val latestVersion: String = "",
    val downloadUrl: String = "",
    val notesUrl: String? = null,
)

@Serializable data class LeaderboardEntry(val username: String = "", val xp: Long = 0, val level: Int = 0, val title: String = "", val `class`: String = "Hybrid", val avatar_url: String = "", val rank: Int? = null)

data class BundleItem(val id: String, val title: String, val description: String, val appIds: List<String>, val apps: List<AppItem> = emptyList(), val color: String? = null, val badge: String? = null, val icon: String? = null, val monogram: String? = null)
data class CategoryCard(val id: String, val label: String, val icon: String, val count: Int, val accent: String, val gradient: List<String>)

enum class CollectionType { HERO, SWIMLANE, BUNDLE, RECOMMENDATION_BUNDLES, CATEGORY_CARDS, SORTED_GRID, RANKED }

data class StoreCollection(
    val id: String, val title: String, val type: CollectionType, val subtitle: String? = null, val filter: String? = null,
    val animation: String? = null, val apps: List<AppItem> = emptyList(), val bundles: List<BundleItem> = emptyList(),
    val categoryCards: List<CategoryCard> = emptyList(), val totalAppCount: Int? = null,
)

object Defaults {
    const val CACHE_VERSION = "v1_6"
    const val NETWORK_TIMEOUT_MS = 8000L
    const val RELEASES_API = "https://api.github.com/repos/RookieEnough/Orion-Store/releases?per_page=8"
    const val MIRROR_JSON = "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/mirror.json"
    /** owner/repo (lowercase) to GitHub stars, built by the mirror workflow so the app never spends API calls on it. */
    const val STARS_JSON = "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/stars.json"
    /** GitHub first, then GitLab, Codeberg, and JSDelivr mirrors for networks blocking or throttling a host. */
    val CONFIG_URLS = listOf(
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/main/config.json",
        "https://gitlab.com/Grininja/orion-data/-/raw/main/config.json",
        "https://codeberg.org/RookieZ/Orion-Data/raw/branch/main/config.json",
        "https://cdn.jsdelivr.net/gh/RookieEnough/Orion-Data@main/config.json",
    )
    /**
     * The tiered data plane. Release history is no longer one monolithic mirror.json:
     * it is one small bucket per repository, fetched on demand.
     */
    const val DATA_BASE = "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/"
    /**
     * apps.json as the build publishes it: `version` and `size` already resolved from the
     * release data, so a card is complete without downloading the mirror. Same JSON shape
     * as apps.json on `main`; that file stays the human-edited source.
     */
    val APPS_URLS = listOf(
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/apps.json",
        "https://gitlab.com/Grininja/orion-data/-/raw/data/apps.json",
        "https://codeberg.org/RookieZ/Orion-Data/raw/branch/data/apps.json",
        "https://cdn.jsdelivr.net/gh/RookieEnough/Orion-Data@data/apps.json",
    )
    val MIRROR_URLS = listOf(
        "https://raw.githubusercontent.com/RookieEnough/Orion-Data/data/mirror.json",
        "https://gitlab.com/Grininja/orion-data/-/raw/data/mirror.json",
        "https://codeberg.org/RookieZ/Orion-Data/raw/branch/data/mirror.json",
        "https://cdn.jsdelivr.net/gh/RookieEnough/Orion-Data@data/mirror.json",
    )
    val MIRROR_LABELS = listOf("GitHub", "GitLab", "Codeberg", "JSDelivr")
    val MICROG_DEPENDENT_APPS: Set<String> get() = AppStoops.microG
    const val MICROG_INFO_URL = "https://github.com/microg/GmsCore/wiki"
    val DEV_SOCIALS = SocialLinks("", "", "", "")
    val DONATION = DonationConfig()
    val DEV_PROFILE = DevProfile("AppStoops", null, "Apps checked and published by AppStoops.")
    const val SUPPORT_EMAIL = ""
    const val EASTER_EGG = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
    const val SELF_PACKAGE = com.orion.store.BuildConfig.APPLICATION_ID
    const val UNITY_GAME_ID = "5996387"
    val PACKAGE_SUFFIXES = listOf(
        ".preview", ".debug", ".test", ".beta", ".canary", ".dev", ".alpha", ".nightly", ".staging", ".release",
        ".prerelease", ".pre", ".rc", ".fdroid", ".foss", ".libre", ".github", ".insider", ".snapshot", ".next",
        ".edge", ".experimental", ".unstable",
    )
    val FONTS = listOf(
        "spaceGrotesk" to "Space Grotesk", "inter" to "Inter", "poppins" to "Poppins", "manrope" to "Manrope", "outfit" to "Outfit",
        "dmSans" to "DM Sans", "plusJakartaSans" to "Plus Jakarta Sans", "rubik" to "Rubik", "nunitoSans" to "Nunito Sans",
        "publicSans" to "Public Sans", "systemDefault" to "System Default",
    )
    val PTR_CHARACTERS = listOf("cat", "dog", "pokeball", "shield", "owl", "robot", "ghost", "kitty", "bunny", "batman")
    val FAQS = listOf(
        FAQItem("Is this safe?", "Enhanced apps are changed copies of popular apps. They do not go through Google Play\u2019s safety checks, so you are trusting the people who made them, and this store.\n\n\u2022 The changes are made with open tools, and the patches are published so other developers can read what they do.\n\u2022 Every file is checked against the store\u2019s own record before it is installed, and the app page shows who signed it and what it asks for.\n\u2022 Keep Play Protect on. It may warn about a changed app. That does not always mean something is wrong, but stop and think before you tap Install anyway.\n\u2022 Only get these apps from here, never a file with the same name from another website or message.\n\u2022 Turn on two-step login for the accounts you use in these apps.", "fa-shield-cat"),
        FAQItem("What do Enhanced and Original mean?", "Enhanced apps are changed copies (for example with ads or feeds removed). Original apps are untouched copies of the official app.", "fa-check-double"),
        FAQItem("Installation failed?", "An enhanced app cannot be installed over the official one, or over a copy signed by someone else. Uninstall the copy you have first, then install again.", "fa-file-signature"),
        FAQItem("What is this test build?", "It is AppStoops running on the open-source Orion Store code, for testers only. It can sit next to the normal AppStoops app. Things may break.", "fa-robot"),
        FAQItem("Who made this?", "The store code is Orion Store by RookieZ and its contributors, used and changed under the GNU GPL version 3. AppStoops supplies the apps.", "fa-heart"),
    )
}
