package com.auralis.app

import android.webkit.CookieManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Google sign-in happens on Google's own page inside a WebView; Auralis never sees the password, it only notes that a session exists. */
object YTAuth {
    var signedIn by mutableStateOf(false); private set
    fun refresh() {
        val c = CookieManager.getInstance().getCookie("https://www.youtube.com") ?: ""
        val now = c.contains("SAPISID=") || c.contains("__Secure-3PAPISID=")
        if (now != signedIn) { signedIn = now; Resolver.reset() }
    }
    fun signOut() {
        CookieManager.getInstance().removeAllCookies { refresh() }
        CookieManager.getInstance().flush()
        signedIn = false; Resolver.reset()
    }
}
