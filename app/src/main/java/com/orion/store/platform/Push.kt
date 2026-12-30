package com.orion.store.platform

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.orion.store.AutoUpdate
import com.orion.store.OrionActivity
import com.orion.store.R
import com.orion.store.data.AppStoops
import com.orion.store.data.Inbox
import com.orion.store.data.InboxItem
import com.orion.store.data.Net
import com.orion.store.data.PushNotice
import com.orion.store.data.PushRules
import com.orion.store.ui.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import kotlin.math.abs

/**
 * Shows a notice from the site in Android's shade and keeps it in the inbox (the bell), so swiping it away loses nothing.
 * A tap opens the store on the app it names, or on the inbox.
 */
object Notices {
    const val NEWS = "appstoops_news"
    private const val UPDATES = "orion_updates"

    fun show(ctx: Context, n: PushNotice): InboxItem? {
        val (kind, title, text) = when (n) {
            is PushNotice.News -> Triple(Inbox.KIND_NEWS, n.title, n.text)
            PushNotice.Reply -> Triple(Inbox.KIND_NEWS, ctx.getString(R.string.chat_reply_title), ctx.getString(R.string.chat_reply_text))
            is PushNotice.NewApp -> Triple(Inbox.KIND_NEW, ctx.getString(R.string.inbox_new_app, n.app), ctx.getString(R.string.inbox_new_app_text))
            is PushNotice.Updated -> Triple(Inbox.KIND_UPDATE, ctx.getString(R.string.inbox_updated, n.app), ctx.getString(if (n.mine) R.string.inbox_updated_text_mine else R.string.inbox_updated_text, n.version))
        }
        val target = when (n) { PushNotice.Reply -> "chat"; is PushNotice.News -> n.target; is PushNotice.NewApp -> "app:${n.app}"; is PushNotice.Updated -> "app:${n.app}" }
        val now = System.currentTimeMillis()
        // One slot per subject: a newer notice about the same app replaces the older one in the shade
        val nid = 9000 + abs((kind + (Inbox.appId(target) ?: title)).hashCode() % 900)
        val item = InboxItem("$now-${UUID.randomUUID().toString().take(6)}", kind, title, text, target, now, false, nid)
        var kept = false
        Store.data.update { d -> Inbox.add(d.inbox, item).let { l -> kept = l.firstOrNull()?.id == item.id; d.copy(inbox = l) } }
        if (!kept) return null
        Store.data.save()   // a push can arrive with the store closed: the process may be gone before the delayed write
        runCatching {
            val nm = NotificationManagerCompat.from(ctx)
            val channel = if (n is PushNotice.News || n is PushNotice.Reply) NEWS else UPDATES
            nm.createNotificationChannel(NotificationChannelCompat.Builder(channel, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(ctx.getString(if (channel == NEWS) R.string.inbox_news_channel else R.string.autoupdate_orion_updates)).build())
            val i = Intent(ctx, OrionActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("inbox", item.id)
            Inbox.appId(target)?.let { i.putExtra("appId", it) }
            nm.notify(nid, NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(ctx, nid, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
        }
        return item
    }
}

/**
 * Push messages. Google gives this phone an address; the site keeps it and sends a small message when an app is published
 * or the owner sends news. Without Google services nothing here runs and the timed check in [AutoUpdate] is all there is.
 */
object Push {
    private const val EVERY = 3L * 24 * 3600 * 1000
    /** Counts up each time the site says the catalog changed; the open store reloads on it. */
    val pokes = MutableStateFlow(0)

    private fun version(ctx: Context) = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()

    /** Asks Google for this phone's address and tells the site when it is new, changed, or has not been told lately. */
    fun ensure(ctx: Context) {
        runCatching {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
                val tok = runCatching { if (t.isSuccessful) t.result else null }.getOrNull().orEmpty()
                val s = Store.settings.value
                if (tok.isNotEmpty() && (tok != s.pushToken || s.pushVer != version(ctx) || s.pushBeta != s.testCode.isNotBlank() || !com.orion.store.data.AccountRules.okPhoneId(s.pushDev) || System.currentTimeMillis() - s.pushAt > EVERY))
                    Thread { register(ctx, tok) }.start()
            }
        }
    }

    /** Blocking: call it off the main thread. */
    fun register(ctx: Context, token: String) {
        runCatching {
            Store.init(ctx)
            // The same id files this phone's messages to the team, so a reply's notice finds it
            if (!com.orion.store.data.AccountRules.okPhoneId(Store.settings.value.pushDev)) Store.settings.update { it.copy(pushDev = com.orion.store.data.AccountRules.phoneId()) }
            val ver = version(ctx); val beta = Store.settings.value.testCode.isNotBlank()
            val body = buildJsonObject { put("token", token); put("beta", beta); put("dev", Store.settings.value.pushDev); put("ver", ver) }.toString()
            Net.client.newCall(Request.Builder().url("${AppStoops.SITE}/api/push/register").post(body.toRequestBody("application/json".toMediaType())).build()).execute().use { r ->
                if (r.isSuccessful) { Store.settings.update { it.copy(pushToken = token, pushVer = ver, pushBeta = beta, pushAt = System.currentTimeMillis()) }; Store.settings.save() }
            }
        }
    }

    /** One message from the site. Safe to call with the store closed. */
    fun handle(ctx: Context, d: Map<String, String>) {
        Store.init(ctx)
        var notice: PushNotice? = null
        Store.settings.update { s -> PushRules.read(d, s).let { (n, next) -> notice = n; next } }
        Store.settings.save()
        if (PushRules.refresh(d)) { pokes.value++; AutoUpdate.kick(ctx) }
        notice?.let { Notices.show(ctx, it) }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) = Push.register(applicationContext, token)   // already on a worker thread
    override fun onMessageReceived(m: RemoteMessage) { runCatching { Push.handle(applicationContext, m.data) } }
}
