package com.fixtok.tv

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.fixtok.tv.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity(), FixTokHost {

    private lateinit var binding: ActivityMainBinding
    private lateinit var webView: WebView
    private var popupWebView: WebView? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private lateinit var pointer: VirtualPointer

    private val handler = Handler(Looper.getMainLooper())
    private var lastBackAt = 0L
    private var splashHidden = false
    private var failures = 0
    private var googleDialogShown = false
    private var lastUrl = Policy.START_URL
    private var webViewUnavailable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        if (BuildConfig.DEBUG) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        val step = 24 * resources.displayMetrics.density
        pointer = VirtualPointer(binding.pointer, binding.webContainer, step * 2f)

        wireMenu()
        installWebView(Policy.START_URL)
        handler.postDelayed({ hideSplash() }, SPLASH_TIMEOUT_MS)
    }

    // region WebView lifecycle

    private fun installWebView(url: String) {
        val view = try {
            WebViews.create(this)
        } catch (t: Throwable) {
            webViewUnavailable = true
            showError(getString(R.string.error_webview_missing))
            return
        }
        view.webViewClient = FixTokWebViewClient(this)
        view.webChromeClient = FixTokChromeClient(this)
        applyScale(view)

        binding.webContainer.removeAllViews()
        binding.webContainer.addView(view)
        webView = view
        lastUrl = url
        view.loadUrl(url)
        view.requestFocus()
    }

    private fun applyScale(view: WebView) {
        val metrics = resources.displayMetrics
        view.setInitialScale(Policy.scalePercent(metrics.widthPixels, metrics.density))
    }

    private fun currentWebView(): WebView = popupWebView ?: webView

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        popupWebView?.let { destroy(it) }
        popupWebView = null
        if (::webView.isInitialized) destroy(webView)
        super.onDestroy()
    }

    private fun destroy(view: WebView) {
        (view.parent as? ViewGroup)?.removeView(view)
        runCatching { view.destroy() }
    }

    private fun recreateAfterCrash(dead: WebView) {
        if (dead === popupWebView) {
            closePopup(dead, restoreFocus = true)
            return
        }
        destroy(dead)
        installWebView(lastUrl)
        showToast(getString(R.string.toast_render_crash))
    }

    // endregion

    // region FixTokHost

    override fun onExternalLink(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
            closeMenu()
        } catch (e: ActivityNotFoundException) {
            showToast(getString(R.string.toast_no_browser))
        }
    }

    override fun onPageStarted(url: String?) {
        if (url != null && Policy.isHttpScheme(Uri.parse(url).scheme)) lastUrl = url
        binding.loading.visibility = View.VISIBLE
        binding.loading.progress = 0
        binding.errorCard.visibility = View.GONE
    }

    override fun onPageFinished(url: String?) {
        failures = 0
        binding.loading.visibility = View.GONE
        hideSplash()
        updateSessionStatus()
        if (url?.contains("accounts.google.com") == true && !googleDialogShown) {
            probeGoogleBlock()
        }
    }

    override fun onProgressChanged(percent: Int) {
        binding.loading.progress = percent
        binding.loading.visibility = if (percent in 1..99) View.VISIBLE else View.GONE
    }

    override fun onLoadError(description: String, code: Int) {
        val reason = description.ifBlank { getString(R.string.error_unknown) }
        failures++
        if (failures == 1 && isRecoverable(code)) {
            scheduleAutoRetry(reason)
        } else {
            showError(getString(R.string.error_final, reason))
        }
    }

    override fun onSslError() {
        showError(getString(R.string.error_ssl))
    }

    override fun onRendererGone(view: WebView) {
        recreateAfterCrash(view)
    }

    override fun onPopupRequest(
        transport: WebView.WebViewTransport,
        message: Message,
        userGesture: Boolean,
    ): Boolean {
        // Blocker first: a window opened without a click is almost always an ad.
        if (!userGesture) return false
        val popup = WebViews.create(this)
        popup.webViewClient = FixTokPopupClient(this) { url ->
            popup.post {
                closePopup(popup, restoreFocus = false)
                navigate(url)
            }
        }
        popup.webChromeClient = FixTokChromeClient(this)
        applyScale(popup)
        binding.popupContainer.addView(popup)
        binding.popupContainer.visibility = View.VISIBLE
        popupWebView = popup
        transport.webView = popup
        message.sendToTarget()
        return true
    }

    override fun onPopupClosed(view: WebView) = closePopup(view, restoreFocus = true)

    override fun onFullscreenRequested(view: View?, callback: WebChromeClient.CustomViewCallback?) {
        if (view == null) {
            hideFullscreen(notifyPage = false)
        } else {
            showFullscreen(view, callback)
        }
    }

    // endregion

    // region fullscreen and popups

    private fun showFullscreen(view: View, callback: WebChromeClient.CustomViewCallback?) {
        if (customView != null) {
            callback?.onCustomViewHidden()
            return
        }
        customView = view
        customViewCallback = callback
        binding.fullscreenContainer.addView(
            view,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        binding.fullscreenContainer.visibility = View.VISIBLE
        binding.webContainer.visibility = View.INVISIBLE
        view.requestFocus()
    }

    private fun hideFullscreen(notifyPage: Boolean) {
        val callback = customViewCallback
        customViewCallback = null
        customView = null
        binding.fullscreenContainer.removeAllViews()
        binding.fullscreenContainer.visibility = View.GONE
        binding.webContainer.visibility = View.VISIBLE
        if (notifyPage) callback?.onCustomViewHidden()
        currentWebView().requestFocus()
    }

    private fun closePopup(popup: WebView, restoreFocus: Boolean) {
        if (popupWebView !== popup) return
        popupWebView = null
        destroy(popup)
        binding.popupContainer.removeAllViews()
        binding.popupContainer.visibility = View.GONE
        if (restoreFocus) {
            webView.requestFocus()
            val signedIn = Policy.hasSessionCookie(CookieManager.getInstance().getCookie(Policy.START_URL))
            updateSessionStatus()
            // A sign-in popup cookie lands in the shared jar; pull it into the page.
            if (signedIn) webView.reload()
        }
    }

    // endregion

    // region keys

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (binding.menuPanel.visibility == View.VISIBLE) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BACK -> {
                        closeMenu()
                        return true
                    }
                }
            }
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> {
                    openMenu()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> return handleBack()
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK -> {
                    togglePlayback()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    if (pointer.isEnabled) {
                        pointer.click(currentWebView())
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> return movePointer(-1, 0)
                KeyEvent.KEYCODE_DPAD_RIGHT -> return movePointer(1, 0)
                KeyEvent.KEYCODE_DPAD_UP -> return movePointer(0, -1)
                KeyEvent.KEYCODE_DPAD_DOWN -> return movePointer(0, 1)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun movePointer(dx: Int, dy: Int): Boolean {
        if (!pointer.isEnabled) return false
        pointer.move(dx, dy)
        return true
    }

    private fun handleBack(): Boolean {
        if (webViewUnavailable) {
            finish()
            return true
        }
        if (customView != null) {
            hideFullscreen(notifyPage = true)
            return true
        }
        if (popupWebView != null) {
            closePopup(popupWebView!!, restoreFocus = true)
            return true
        }
        if (binding.errorCard.visibility == View.VISIBLE) {
            binding.errorCard.visibility = View.GONE
            return true
        }
        val web = currentWebView()
        if (web.canGoBack()) {
            web.goBack()
            return true
        }
        val now = System.currentTimeMillis()
        if (now - lastBackAt < DOUBLE_BACK_MS) {
            finish()
            return true
        }
        lastBackAt = now
        showToast(getString(R.string.toast_back_again))
        return true
    }

    // endregion

    // region menu

    private fun wireMenu() {
        binding.menuScrim.setOnClickListener { closeMenu() }
        binding.menuHome.setOnClickListener { navigate(Policy.START_URL); closeMenu() }
        binding.menuRefresh.setOnClickListener { currentWebView().reload(); closeMenu() }
        binding.menuBack.setOnClickListener { goBackFromMenu() }
        binding.menuForward.setOnClickListener { goForwardFromMenu() }
        binding.menuPointer.setOnClickListener { togglePointer() }
        binding.menuPlayPause.setOnClickListener { togglePlayback() }
        binding.menuSignIn.setOnClickListener {
            closeMenu()
            navigate(Policy.SIGN_IN_URL)
            showToast(getString(R.string.toast_sign_in_opened))
        }
        binding.menuSignOut.setOnClickListener { confirmSignOut() }
        binding.menuClose.setOnClickListener { closeMenu() }
        binding.retryButton.setOnClickListener { retryNow() }
    }

    private fun navigate(url: String) {
        lastUrl = url
        currentWebView().loadUrl(url)
    }

    private fun openMenu() {
        if (customView != null || webViewUnavailable) return
        updateSessionStatus()
        binding.menuPointer.setText(
            if (pointer.isEnabled) R.string.menu_pointer_off else R.string.menu_pointer_on,
        )
        setPageFocusable(false)
        binding.menuScrim.visibility = View.VISIBLE
        binding.menuPanel.visibility = View.VISIBLE
        binding.menuHome.requestFocus()
    }

    private fun closeMenu() {
        if (binding.menuScrim.visibility != View.VISIBLE) return
        binding.menuPanel.visibility = View.GONE
        binding.menuScrim.visibility = View.GONE
        setPageFocusable(true)
        if (::webView.isInitialized) currentWebView().requestFocus()
    }

    private fun goBackFromMenu() {
        closeMenu()
        val web = currentWebView()
        if (web.canGoBack()) web.goBack() else showToast(getString(R.string.toast_no_back))
    }

    private fun goForwardFromMenu() {
        closeMenu()
        val web = currentWebView()
        if (web.canGoForward()) web.goForward() else showToast(getString(R.string.toast_no_forward))
    }

    private fun togglePointer() {
        if (pointer.isEnabled) {
            pointer.disable()
            showToast(getString(R.string.toast_pointer_off))
        } else {
            pointer.enable()
            showToast(getString(R.string.toast_pointer_on))
        }
        closeMenu()
    }

    private fun confirmSignOut() {
        closeMenu()
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_clear_title)
            .setMessage(R.string.confirm_clear_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_clear) { _, _ -> signOut() }
            .show()
    }

    private fun signOut() {
        SiteData.clear(currentWebView())
        pointer.disable()
        navigate(Policy.START_URL)
        updateSessionStatus()
        showToast(getString(R.string.toast_cleared))
    }

    /** While the panel is open the page must not steal focus back. */
    private fun setPageFocusable(focusable: Boolean) {
        val mode = if (focusable) {
            ViewGroup.FOCUS_BEFORE_DESCENDANTS
        } else {
            ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        binding.webContainer.descendantFocusability = mode
        binding.errorCard.descendantFocusability = mode
        binding.popupContainer.descendantFocusability = mode
        binding.fullscreenContainer.descendantFocusability = mode
    }

    private fun updateSessionStatus() {
        val cookie = CookieManager.getInstance().getCookie(Policy.START_URL)
        val signedIn = Policy.hasSessionCookie(cookie)
        binding.menuStatus.setText(if (signedIn) R.string.status_signed_in else R.string.status_signed_out)
    }

    // endregion

    // region video, errors, helpers

    private fun togglePlayback() {
        currentWebView().evaluateJavascript(PLAY_PAUSE_JS) { result ->
            if (result != "true") showToast(getString(R.string.toast_no_video))
        }
    }

    private fun isRecoverable(code: Int): Boolean = code < 0 || code >= 500

    private fun scheduleAutoRetry(reason: String) {
        var seconds = 3
        val tick = object : Runnable {
            override fun run() {
                if (seconds > 0) {
                    showError(getString(R.string.error_retrying, reason, seconds))
                    seconds--
                    handler.postDelayed(this, 1000)
                } else {
                    binding.errorCard.visibility = View.GONE
                    navigate(lastUrl)
                }
            }
        }
        handler.post(tick)
    }

    private fun retryNow() {
        if (webViewUnavailable) {
            recreate()
            return
        }
        binding.errorCard.visibility = View.GONE
        failures = 0
        navigate(lastUrl)
    }

    private fun showError(message: String) {
        hideSplash()
        binding.loading.visibility = View.GONE
        binding.errorText.text = message
        binding.errorCard.visibility = View.VISIBLE
        binding.retryButton.requestFocus()
    }

    private fun hideSplash() {
        if (splashHidden) return
        splashHidden = true
        binding.splash.animate()
            .alpha(0f)
            .setDuration(SPLASH_FADE_MS)
            .withEndAction { binding.splash.visibility = View.GONE }
            .start()
        if (::webView.isInitialized) currentWebView().requestFocus()
    }

    private fun showToast(text: String) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun probeGoogleBlock() {
        googleDialogShown = true
        currentWebView().evaluateJavascript(Policy.GOOGLE_BLOCK_PROBE_JS) { result ->
            if (result?.contains("1") == true) showGoogleBlockedDialog()
        }
    }

    private fun showGoogleBlockedDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.google_block_title)
            .setMessage(R.string.google_block_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_email_login) { _, _ ->
                popupWebView?.let { closePopup(it, restoreFocus = false) }
                navigate(Policy.EMAIL_SIGN_IN_URL)
            }
            .show()
    }

    @SuppressLint("InlinedApi")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    override fun onStop() {
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    // endregion

    private companion object {
        const val SPLASH_TIMEOUT_MS = 8000L
        const val SPLASH_FADE_MS = 250L
        const val DOUBLE_BACK_MS = 2000L

        val PLAY_PAUSE_JS = """
            (function () {
              var videos = document.querySelectorAll('video');
              for (var i = 0; i < videos.length; i++) {
                var rect = videos[i].getBoundingClientRect();
                if (rect.width > 200 && rect.height > 200) {
                  if (videos[i].paused) { videos[i].play(); } else { videos[i].pause(); }
                  return true;
                }
              }
              return false;
            })();
        """.trimIndent()
    }
}
