package com.orion.store.data

import kotlinx.serialization.Serializable

/**
 * One kept notification. Everything AppStoops shows in the shade is also kept here, so nothing is lost when it is swiped away.
 * [target] says where a tap leads: "app:NAME" opens that app's page, anything else shows the text.
 */
@Serializable data class InboxItem(
    val id: String, val kind: String, val title: String, val text: String,
    val target: String = "", val at: Long = 0, val read: Boolean = false, val nid: Int = 0,
)

/** The notification inbox as plain list operations (newest first, capped), so the rules can be tested without a phone. */
object Inbox {
    const val MAX = 100
    const val KIND_NEWS = "news"; const val KIND_UPDATE = "update"; const val KIND_NEW = "new"
    private const val WEEK = 7L * 24 * 3600 * 1000

    /** Adds one on top. The same thing twice within a minute is kept once. */
    fun add(list: List<InboxItem>, item: InboxItem): List<InboxItem> =
        if (list.any { item.at - it.at in 0 until 60_000 && it.kind == item.kind && it.title == item.title && it.text == item.text }) list
        else (listOf(item) + list).take(MAX)

    fun unread(list: List<InboxItem>) = list.count { !it.read }
    fun mark(list: List<InboxItem>, id: String, read: Boolean) = list.map { if (it.id == id) it.copy(read = read) else it }
    fun markAll(list: List<InboxItem>) = list.map { if (it.read) it else it.copy(read = true) }
    fun delete(list: List<InboxItem>, id: String) = list.filterNot { it.id == id }
    fun thisWeek(item: InboxItem, now: Long) = now - item.at < WEEK

    /** The catalog id a target points at, or null when it does not name an app. */
    fun appId(target: String): String? = target.takeIf { it.startsWith("app:") }?.substring(4)?.trim()?.ifEmpty { null }?.let(AppStoops::idOf)
}

/** What a push message from the site asks this phone to show. */
sealed interface PushNotice {
    /** An app got a new version. [mine] says it is installed here. */
    data class Updated(val app: String, val version: String, val mine: Boolean) : PushNotice
    data class NewApp(val app: String) : PushNotice
    data class News(val id: String, val title: String, val text: String, val target: String) : PushNotice
    /** The team answered this phone's message. The words never travel in the push: the thread is read from the site. */
    data object Reply : PushNotice
}

/**
 * Reads a push message the way the AppStoops site sends it (`t` = "upd" or "say") and decides, from the person's switches and
 * what this phone already said, whether there is something to show. Returns the notice (or null) and the settings to keep.
 */
object PushRules {
    const val SELF = "AppStoops"

    fun read(d: Map<String, String>, s: Settings): Pair<PushNotice?, Settings> = when (d["t"]) {
        "upd" -> updated(d, s)
        "say" -> say(d, s)
        "msg" -> PushNotice.Reply to s
        else -> null to s
    }

    /** True when the message asks the phone to look at the catalog again. */
    fun refresh(d: Map<String, String>) = d["t"] == "upd"

    private fun updated(d: Map<String, String>, s: Settings): Pair<PushNotice?, Settings> {
        val app = d["app"].orEmpty().trim(); val v = d["v"].orEmpty().trim()
        if (app.isEmpty() || v.isEmpty()) return null to s          // "several apps changed": only a look at the catalog
        val id = AppStoops.idOf(app)
        if (d["n"] == "1") {                                        // a brand-new app: once per app
            if (!s.notifyNewApps || app.equals(SELF, true) || s.pushTold["new:$id"] != null) return null to s
            return PushNotice.NewApp(app) to s.copy(pushTold = s.pushTold + ("new:$id" to "1"))
        }
        val mine = id in s.installedVersions
        if (!s.notifyUpdates || (s.notifyOnlyMine && !mine)) return null to s
        if (s.pushTold[id] == v) return null to s                   // once per version
        return PushNotice.Updated(app, v, mine) to s.copy(pushTold = s.pushTold + (id to v))
    }

    private fun say(d: Map<String, String>, s: Settings): Pair<PushNotice?, Settings> {
        if (!s.notifyNews) return null to s
        val id = d["id"].orEmpty(); val title = d["ti"].orEmpty().trim(); val text = d["tx"].orEmpty().trim()
        if (title.isEmpty() || text.isEmpty()) return null to s
        if (id.isNotEmpty() && id == s.pushSaid) return null to s   // the same message twice
        val go = d["go"].orEmpty().trim()
        // "New on AppStoops: X" after this phone already said so from the publish itself
        val fresh = if (d["k"] == "new") Inbox.appId(go) else null
        if (fresh != null && s.pushTold["new:$fresh"] != null) return null to s
        val told = if (fresh != null) s.pushTold + ("new:$fresh" to "1") else s.pushTold
        return PushNotice.News(id, title, text, go) to s.copy(pushSaid = id, pushTold = told)
    }
}
