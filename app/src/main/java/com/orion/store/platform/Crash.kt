package com.orion.store.platform

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.orion.store.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** AppStoops addition: keeps the last crash in a file and offers it on the next start, so a tester can send it. Nothing leaves the phone by itself. */
object Crash {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                file(app).writeText("AppStoops Next ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                    "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                    "Thread: ${t.name}\n\n" + sw.toString().take(60_000))
            }
            prev?.uncaughtException(t, e)
        }
    }

    /** Shows the saved crash once. */
    fun offer(a: Activity) {
        val f = file(a); if (!f.exists()) return
        val text = runCatching { f.readText() }.getOrDefault(""); f.delete()
        if (text.isBlank()) return
        runCatching {
            AlertDialog.Builder(a).setTitle("AppStoops closed by mistake last time")
                .setMessage("Please send this report so it can be fixed.\n\n" + text.take(1500))
                .setPositiveButton("Send") { _, _ ->
                    runCatching { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Send report")) }
                }
                .setNeutralButton("Copy") { _, _ ->
                    runCatching { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AppStoops crash", text)) }
                }
                .setNegativeButton("Close", null).show()
        }
    }
}
