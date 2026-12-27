package com.fixtok.tv

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView

/** Wipes everything TikTok stored for this app (sign-out). */
object SiteData {

    fun clear(webView: WebView?) {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        webView?.apply {
            clearHistory()
            clearCache(true)
            clearFormData()
            clearSslPreferences()
        }
    }
}
