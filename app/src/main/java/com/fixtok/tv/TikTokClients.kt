package com.fixtok.tv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Callbacks the WebView clients need from the screen. */
interface FixTokHost {
    fun onExternalLink(uri: Uri)
    fun onPageStarted(url: String?)
    fun onPageFinished(url: String?)
    fun onProgressChanged(percent: Int)
    fun onLoadError(description: String, code: Int)
    fun onSslError()
    fun onRendererGone(view: WebView)
    fun onPopupRequest(transport: WebView.WebViewTransport, message: Message, userGesture: Boolean): Boolean
    fun onPopupClosed(view: WebView)
    fun onFullscreenRequested(view: View?, callback: WebChromeClient.CustomViewCallback?)
}

class FixTokWebViewClient(private val host: FixTokHost) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        handle(request.url)

    @Suppress("DEPRECATION")
    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = handle(Uri.parse(url))

    private fun handle(uri: Uri): Boolean {
        if (!Policy.isHttpScheme(uri.scheme)) {
            host.onExternalLink(uri)
            return true
        }
        if (Policy.isInAppHost(uri.host) || Policy.isAuthHost(uri.host)) return false
        host.onExternalLink(uri)
        return true
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        host.onPageStarted(url)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        host.onPageFinished(url)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) {
            host.onLoadError(error.description?.toString().orEmpty(), error.errorCode)
        }
    }

    @Suppress("DEPRECATION")
    override fun onReceivedError(view: WebView, errorCode: Int, description: String?, failingUrl: String?) {
        host.onLoadError(description.orEmpty(), errorCode)
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
        handler.cancel()
        host.onSslError()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        host.onRendererGone(view)
        return true
    }
}

/**
 * Popup window client: keeps the OAuth handshake inside the popup and sends
 * everything else back to the main window, so ad popups cannot take over.
 */
class FixTokPopupClient(
    private val host: FixTokHost,
    private val keepInPopup: (String) -> Boolean = { Policy.isAuthHost(Uri.parse(it).host) },
    private val forwardToMain: (String) -> Unit,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        handle(request.url)

    @Suppress("DEPRECATION")
    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = handle(Uri.parse(url))

    private fun handle(uri: Uri): Boolean {
        if (!Policy.isHttpScheme(uri.scheme)) {
            host.onExternalLink(uri)
            return true
        }
        if (keepInPopup(uri.toString())) return false
        forwardToMain(uri.toString())
        return true
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        val uri = url?.let { Uri.parse(it) } ?: return
        if (Policy.isHttpScheme(uri.scheme) && !keepInPopup(uri.toString())) {
            view.stopLoading()
            forwardToMain(uri.toString())
        }
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
        handler.cancel()
        host.onSslError()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        host.onRendererGone(view)
        return true
    }
}

class FixTokChromeClient(private val host: FixTokHost) : WebChromeClient() {

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        host.onProgressChanged(newProgress)
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        host.onFullscreenRequested(view, callback)
    }

    override fun onHideCustomView() {
        host.onFullscreenRequested(null, null)
    }

    override fun onCreateWindow(
        view: WebView,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message,
    ): Boolean {
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        return host.onPopupRequest(transport, resultMsg, isUserGesture)
    }

    override fun onCloseWindow(window: WebView) {
        host.onPopupClosed(window)
    }

    override fun onPermissionRequest(request: PermissionRequest) {
        request.deny()
    }

    override fun onGeolocationPermissionsShowPrompt(
        origin: String,
        callback: GeolocationPermissions.Callback,
    ) {
        callback.invoke(origin, false, false)
    }
}

/** One place for the settings that make the WebView behave like a real browser. */
object WebViews {

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context, desktop: Boolean): WebView {
        val webView = WebView(context)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        webView.setBackgroundColor(ContextCompat.getColor(context, R.color.fixtok_background))
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        webView.isLongClickable = false
        webView.isHapticFeedbackEnabled = false
        webView.setOnLongClickListener { true }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            saveFormData = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            userAgentString = if (desktop) Policy.DESKTOP_USER_AGENT else Policy.MOBILE_USER_AGENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
        }

        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        cookies.setAcceptThirdPartyCookies(webView, true)

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                Policy.browserPatchJs(mobile = !desktop),
                setOf("*"),
            )
        }
        return webView
    }
}
