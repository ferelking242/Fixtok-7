package com.fixtok.tv

import java.util.Locale

/**
 * Pure navigation and layout rules. No Android framework dependencies are
 * required for the logic itself, so it stays unit-testable.
 */
object Policy {

    const val START_URL = "https://www.tiktok.com/"
    const val SIGN_IN_URL = "https://www.tiktok.com/login"
    const val EMAIL_SIGN_IN_URL = "https://www.tiktok.com/login/phone-or-email/email"

    const val MIN_SCALE_PERCENT = 50
    const val MAX_SCALE_PERCENT = 200

    /** Desktop Chrome UA: TikTok only serves its full desktop layout to it. */
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/132.0.0.0 Safari/537.36"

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

    fun isLoginPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val normalized = path.trim().trimEnd('/')
        return normalized == "/login"
    }

    fun isHttpScheme(scheme: String?): Boolean =
        scheme != null && scheme.lowercase(Locale.ROOT) in HTTP_SCHEMES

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
     * Runs before any page script and removes the traces Chrome-on-desktop does
     * not have: WebView's client-hint brands and the missing `window.chrome`
     * object. Google's account page refuses embedded browsers that expose them
     * ("This browser or app may not be secure").
     */
    val BROWSER_PATCH_JS: String = """
        (function () {
          try {
            var brands = [
              { brand: "Chromium", version: "132" },
              { brand: "Google Chrome", version: "132" },
              { brand: "Not?A_Brand", version: "24" }
            ];
            var meta = {
              brands: brands,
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
            };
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
}
