package com.orion.store.platform

import android.content.Context
import android.util.Base64
import com.orion.store.data.OldApp
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Reads what the previous AppStoops app left on the phone. Its sign-in token was encrypted with the same Keystore key this app uses. */
object OldAppRead {
    fun prefs(ctx: Context): Map<String, Any?> = runCatching { ctx.getSharedPreferences(OldApp.PREFS, 0).all }.getOrDefault(emptyMap())

    /** The old app wrote "v1:<iv>:<text>" (or "p:<text>" where there was no Keystore). "" when it cannot be opened. */
    fun refresh(sealed: String): String = runCatching {
        if (sealed.startsWith("p:")) return sealed.drop(2)
        if (!sealed.startsWith("v1:")) return ""
        val p = sealed.split(":")
        val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey("appstoops_auth_v1", null) as SecretKey
        String(Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(p[1], Base64.NO_WRAP))) }.doFinal(Base64.decode(p[2], Base64.NO_WRAP)))
    }.getOrDefault("")
}
