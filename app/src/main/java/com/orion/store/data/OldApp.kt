package com.orion.store.data

/**
 * What the AppStoops app people had before this one kept on the phone (its preferences, by their old names), and how it
 * maps onto this app's settings. Used once, on the first start after this app replaces the old one, so nobody has to
 * sign in again or loses their favorites, ratings and choices. No Android here: the caller hands in the values.
 */
object OldApp {
    /** The old app's preference file. */
    const val PREFS = "appstoops"

    class Carried(val settings: Settings, val favorites: List<String>, val carried: Boolean)

    /**
     * [old] is the old preference file as it is; [refresh] is the long-lived sign-in token already opened by the caller
     * ("" when there is none or it cannot be read) and [seal] closes it again for this app.
     */
    fun carry(old: Map<String, Any?>, s: Settings, favorites: List<String>, refresh: String, seal: (String) -> String): Carried {
        if (old.isEmpty()) return Carried(s.copy(oldAppCarried = true), favorites, false)
        fun str(k: String) = old[k] as? String ?: ""
        fun flag(k: String, d: Boolean) = old[k] as? Boolean ?: d
        fun named(prefix: String) = old.filterKeys { it.startsWith(prefix) }.mapKeys { AppStoops.idOf(it.key.removePrefix(prefix)) }.filterKeys { it.isNotEmpty() }
        val ratings = named("rate:").mapNotNull { (id, v) -> (v as? Int)?.takeIf { it in 1..5 }?.let { id to it } }.toMap()
        val favs = named("fav:").filterValues { it == true }.keys
        val phone = str("dev_id")
        val next = s.copy(
            oldAppCarried = true,
            // the account: the same sign-in goes on
            authRefresh = if (refresh.isNotEmpty() && s.authRefresh.isEmpty()) seal(refresh) else s.authRefresh,
            authEmail = s.authEmail.ifEmpty { if (refresh.isNotEmpty()) str("auth_email") else "" },
            authName = s.authName.ifEmpty { if (refresh.isNotEmpty()) str("auth_name") else "" },
            authUid = s.authUid.ifEmpty { if (refresh.isNotEmpty()) str("auth_uid") else "" },
            // the same thread with the team and the same phone for ratings, so nothing is counted twice
            pushDev = if (AccountRules.okPhoneId(phone)) phone else s.pushDev,
            chatSeen = maxOf(s.chatSeen, (old["chat_seen"] as? Long) ?: 0),
            rateId = str("rid").ifEmpty { s.rateId },
            myRatings = ratings + s.myRatings,
            testCode = s.testCode.ifEmpty { str("beta_code") },
            // choices
            theme = when (str("theme")) { "dark" -> "dark"; "light" -> "light"; else -> s.theme },
            wifiOnly = flag("wifi_only", s.wifiOnly),
            notifyUpdates = flag("notify", s.notifyUpdates), notifyNewApps = flag("notify_new", s.notifyNewApps), notifyNews = flag("notify_say", s.notifyNews),
            notifyOnlyMine = if (old.containsKey("notify_any")) !flag("notify_any", true) else s.notifyOnlyMine,
            autoUpdateEnabled = if (old.containsKey("auto")) str("auto").let { it.isNotEmpty() && it != "off" } else s.autoUpdateEnabled,
        )
        return Carried(next, (favorites + favs).distinct(), true)
    }
}
