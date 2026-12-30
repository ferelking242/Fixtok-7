package com.fixtok.tv

import java.net.URI
import java.util.Locale

/**
 * Pure navigation and layout rules. No Android framework dependencies are
 * required for the logic itself, so it stays unit-testable.
 */
object Policy {

    const val START_URL = "https://www.tiktok.com/"
    const val EXPLORE_URL = "https://www.tiktok.com/explore"
    const val SEARCH_URL = "https://www.tiktok.com/search"
    const val PROFILE_URL = "https://www.tiktok.com/profile"
    const val SIGN_IN_URL = "https://www.tiktok.com/login"
    const val EMAIL_SIGN_IN_URL = "https://www.tiktok.com/login/phone-or-email/email"

    const val MIN_SCALE_PERCENT = 50
    const val MAX_SCALE_PERCENT = 200

    /** Desktop Chrome UA: used for the desktop site and for the sign-in window. */
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"

    /** Mobile Chrome UA: TikTok then serves its app-like vertical feed. */
    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/132.0.0.0 Mobile Safari/537.36"

    private const val REFERENCE_WIDTH_DP = 1280f

    /**
     * Hosts loaded inside the app. Google/Apple/Facebook are here because they
     * are the identity providers of TikTok's own sign-in flow.
     */
    private val IN_APP_HOSTS = setOf(
        "tiktok.com",
        "accounts.google.com",
        "appleid.apple.com",
        "m.facebook.com",
        "www.facebook.com",
    )

    /** Extra hosts the OAuth handshake redirects through before coming back. */
    private val AUTH_HOSTS = setOf(
        "google.com",
        "www.google.com",
        "googleapis.com",
        "gstatic.com",
        "googleusercontent.com",
        "accounts.youtube.com",
        "facebook.com",
        "apple.com",
        "idmsa.apple.com",
    )

    /** Routes that need the keyboard and the page's own focus handling. */
    private val PAGE_PATHS = listOf(
        "/login",
        "/search",
        "/setting",
        "/settings",
        "/upload",
        "/messages",
        "/inbox",
    )

    private val SESSION_COOKIE_NAMES = setOf(
        "sessionid",
        "sessionid_ss",
        "sid_tt",
        "sid_guard",
        "uid_tt",
    )

    private val HTTP_SCHEMES = setOf("http", "https")

    fun isInAppHost(host: String?): Boolean = matchesAny(host, IN_APP_HOSTS)

    fun isAuthHost(host: String?): Boolean = matchesAny(host, AUTH_HOSTS)

    /** True when [host] is one of [candidates] or a subdomain of one. */
    private fun matchesAny(host: String?, candidates: Set<String>): Boolean {
        val normalized = normalizeHost(host) ?: return false
        return candidates.any { normalized == it || normalized.endsWith(".$it") }
    }

    private fun normalizeHost(host: String?): String? {
        if (host.isNullOrBlank()) return null
        val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
        if (normalized.isEmpty()) return null
        if (normalized.startsWith('.') || normalized.contains("..")) return null
        val valid = normalized.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
        return if (valid) normalized else null
    }

    private fun parse(url: String?): URI? {
        if (url.isNullOrBlank()) return null
        return runCatching { URI(url) }.getOrNull()
    }

    private fun route(uri: URI): String = uri.path.orEmpty().ifEmpty { "/" }

    fun isLoginPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val normalized = path.trim().trimEnd('/')
        return normalized == "/login" || normalized.startsWith("/login/")
    }

    fun isHttpScheme(scheme: String?): Boolean =
        scheme != null && scheme.lowercase(Locale.ROOT) in HTTP_SCHEMES

    /**
     * Pages where the D-pad belongs to the native player instead of the page:
     * the feed, a video, a profile. Login, search and settings keep the page's
     * own focus handling so text fields stay usable.
     */
    fun isFeedPage(url: String?): Boolean {
        val uri = parse(url) ?: return false
        if (!isHttpScheme(uri.scheme)) return false
        val host = uri.host ?: return false
        if (!isInAppHost(host) || isAuthHost(host)) return false
        val route = route(uri)
        if (PAGE_PATHS.any { route == it || route.startsWith("$it/") }) return false
        return true
    }

    /** URLs that must stay in the sign-in window instead of the main feed. */
    fun staysInSignInWindow(url: String?): Boolean {
        val uri = parse(url) ?: return false
        if (isAuthHost(uri.host)) return true
        return isInAppHost(uri.host) && isLoginPath(route(uri))
    }

    /**
     * Zoom that makes the 1280 CSS-pixel desktop layout fill the screen width.
     * A 1080p TV at density 2 exposes 960 dp, so the page is drawn at 75 %.
     */
    fun scalePercent(widthPx: Int, density: Float): Int {
        if (widthPx <= 0 || density <= 0f) return 100
        val widthDp = widthPx / density
        val percent = Math.round(widthDp / REFERENCE_WIDTH_DP * 100f)
        return percent.coerceIn(MIN_SCALE_PERCENT, MAX_SCALE_PERCENT)
    }

    /**
     * Width of the phone-shaped stage that holds the mobile feed. The feed is a
     * 9:16 vertical player, so the stage keeps that ratio and stays centred.
     */
    fun stageWidthPx(screenWidthPx: Int, screenHeightPx: Int): Int {
        if (screenWidthPx <= 0 || screenHeightPx <= 0) return screenWidthPx
        return (screenHeightPx.toLong() * 9 / 16).toInt().coerceAtMost(screenWidthPx)
    }

    /** Reads a Cookie header and reports whether TikTok issued a session cookie. */
    fun hasSessionCookie(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        return cookieHeader.split(';').any { pair ->
            val name = pair.substringBefore('=').trim()
            val value = pair.substringAfter('=', "").trim()
            name in SESSION_COOKIE_NAMES && value.isNotEmpty()
        }
    }

    /**
     * Runs before any page script and removes the traces Chrome does not have:
     * WebView's client-hint brands and the missing `window.chrome` object.
     * Google's account page refuses embedded browsers that expose them
     * ("This browser or app may not be secure").
     */
    fun browserPatchJs(mobile: Boolean): String {
        val meta = if (mobile) {
            """
            {
              brands: [
                { brand: "Chromium", version: "132" },
                { brand: "Google Chrome", version: "132" },
                { brand: "Not?A_Brand", version: "24" }
              ],
              mobile: true,
              platform: "Android",
              fullVersionList: [
                { brand: "Chromium", version: "132.0.6834.83" },
                { brand: "Google Chrome", version: "132.0.6834.83" },
                { brand: "Not?A_Brand", version: "24.0.0.0" }
              ],
              platformVersion: "13.0.0",
              architecture: "",
              bitness: "",
              model: "Pixel 7",
              uaFullVersion: "132.0.6834.83",
              wow64: false
            }
            """.trimIndent()
        } else {
            """
            {
              brands: [
                { brand: "Chromium", version: "132" },
                { brand: "Google Chrome", version: "132" },
                { brand: "Not?A_Brand", version: "24" }
              ],
              mobile: false,
              platform: "Windows",
              fullVersionList: [
                { brand: "Chromium", version: "132.0.6834.83" },
                { brand: "Google Chrome", version: "132.0.6834.83" },
                { brand: "Not?A_Brand", version: "24.0.0.0" }
              ],
              platformVersion: "10.0.0",
              architecture: "x86",
              bitness: "64",
              model: "",
              uaFullVersion: "132.0.6834.83",
              wow64: false
            }
            """.trimIndent()
        }
        return """
            (function () {
              try {
                var meta = $meta;
                var source = navigator.userAgentData;
                if (source && Object.getPrototypeOf(source)) {
                  var proto = Object.getPrototypeOf(source);
                  ["brands", "mobile", "platform", "fullVersionList", "platformVersion",
                   "architecture", "bitness", "model", "uaFullVersion", "wow64"].forEach(function (key) {
                    try {
                      Object.defineProperty(proto, key, {
                        get: function () { return meta[key]; },
                        configurable: true
                      });
                    } catch (e) {}
                  });
                } else {
                  try {
                    Object.defineProperty(navigator, "userAgentData", {
                      get: function () { return meta; },
                      configurable: true
                    });
                  } catch (e) {}
                }
              } catch (e) {}
              try {
                if (!window.chrome) {
                  window.chrome = {
                    app: { isInstalled: false, InstallState: { DISABLED: "disabled" }, RunningState: { CANNOT_RUN: "cannot_run" } },
                    runtime: {},
                    loadTimes: function () { return {}; },
                    csi: function () { return {}; }
                  };
                }
              } catch (e) {}
            })();
        """.trimIndent()
    }

    /** Detects Google's "browser or app may not be secure" interstitial. */
    val GOOGLE_BLOCK_PROBE_JS: String = """
        (function () {
          var text = ((document.body && document.body.innerText) || "").toLowerCase();
          var needles = [
            "browser or app may not be secure",
            "couldn't sign you in",
            "navigateur ou cette application",
            "navegador o aplicación"
          ];
          for (var i = 0; i < needles.length; i++) {
            if (text.indexOf(needles[i]) >= 0) return "1";
          }
          return "0";
        })();
    """.trimIndent()

    /** Play/pause every <video> on the page, report whether one was found. */
    val PLAY_PAUSE_JS: String = """
        (function () {
          var videos = document.querySelectorAll("video");
          var played = false;
          for (var i = 0; i < videos.length; i++) {
            var video = videos[i];
            if (video.paused) { video.play(); played = true; } else { video.pause(); played = true; }
          }
          return played ? "true" : "false";
        })();
    """.trimIndent()

    /**
     * Scrolls the vertical feed by one item. TikTok virtualises the feed, so the
     * scrollable element is found from the playing video instead of being
     * hard-coded to the document.
     */
    fun feedScrollJs(direction: Int): String = """
        (function (dir) {
          function scroller() {
            var node = document.querySelector("video");
            while (node && node !== document.body && node !== document.documentElement) {
              var style = getComputedStyle(node);
              if (/(auto|scroll)/.test(style.overflowY) && node.scrollHeight > node.clientHeight + 8) {
                return node;
              }
              node = node.parentElement;
            }
            return document.scrollingElement || document.documentElement;
          }
          try {
            var target = scroller();
            target.scrollBy({ top: dir * target.clientHeight * 0.92, behavior: "smooth" });
            return "true";
          } catch (e) {
            return "false";
          }
        })($direction)
    """.trimIndent()

    /** Seeks the playing video by [seconds], negative to go back. */
    fun seekJs(seconds: Int): String = """
        (function (delta) {
          var video = document.querySelector("video");
          if (!video || !isFinite(video.duration)) return "false";
          video.currentTime = Math.max(0, Math.min(video.duration, video.currentTime + delta));
          return "true";
        })($seconds)
    """.trimIndent()

    /**
     * Hides TikTok's own chrome (header, tab bar, side rails, app banners) so
     * only the video feed is left and the native controls do the navigating.
     */
    private val FEED_ONLY_CSS = """
        header, [role="banner"], [data-e2e="top-header"], [data-e2e="nav-bar"],
        [data-e2e="bottom-nav"], [data-e2e="desktop-nav"], [data-e2e="sidebar"],
        [data-e2e="cookie-banner"], [data-e2e="app-banner"], [data-e2e="download-app"],
        [data-e2e="gnav"], [data-e2e="header-container"], [class*="HeaderContainer"],
        [class*="BottomNav"], [class*="SideNav"], [class*="DownloadApp"] {
          display: none !important;
        }
        html, body { padding-bottom: 0 !important; }
    """.trimIndent()

    private fun jsString(value: String): String =
        "\"" + value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n") + "\""

    fun feedOnlyJs(enabled: Boolean): String = """
        (function (enabled) {
          var id = "fixtok-feed-css";
          var existing = document.getElementById(id);
          if (!enabled) {
            if (existing) existing.remove();
            return;
          }
          if (existing) return;
          var style = document.createElement("style");
          style.id = id;
          style.textContent = ${jsString(FEED_ONLY_CSS)};
          (document.head || document.documentElement).appendChild(style);
        })($enabled)
    """.trimIndent()
}
