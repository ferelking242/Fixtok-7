# FixTok 7

FixTok is an unofficial TikTok client for Android TV / Google TV. TikTok's own
web app runs in a hardened WebView; everything around it (menu, errors, splash,
progress, dialogs) is native Android TV UI.

````
FixTok 7 · Android TV · armeabi-v7a only
````

## Features

- 🖥️ Desktop TikTok layout, auto-zoomed to the TV screen width
- 🎮 D-pad, OK, Back, Menu and Play/Pause handling with a native menu
- 🖱️ Optional on-screen pointer for pages that need a mouse
- 🔐 Sign-in on TikTok's own pages; no password ever sees the app
- 🍪 Session kept between launches; "Sign out and clear data" wipes it
- 🎬 HTML5 fullscreen video, popup windows (Google/Facebook sign-in), crash recovery
- 🚀 Native splash and native error card with automatic retry

## Sign-in

TikTok offers Google, Apple, Facebook, email and QR sign-in.

Google blocks its own account pages inside embedded browsers ("This browser or
app may not be secure"). FixTok 7 removes every signal Google uses for that
check: it presents a desktop Chrome user agent, overrides
`navigator.userAgentData` client hints before page scripts run, adds the
`window.chrome` object, accepts third-party cookies, and loads OAuth popups in a
real WebView window. If Google still refuses, the app detects the interstitial
and offers TikTok's email/password form (or scan the QR code with the TikTok app
on your phone).

## Remote control

| Remote button | Action |
|---|---|
| D-pad / OK | Move focus and click inside TikTok (pointer when it is on) |
| Back | Close fullscreen/popup/menu, go back, press twice to exit |
| Menu / Info | Open the native control panel |
| Play / Pause | Play or pause the most visible video |

## Control panel

TikTok home, Refresh, Back, Forward, pointer toggle, Play/pause, Sign in,
Sign out and clear data, Close. Everything is keyboard-focusable with a visible
focus ring, and the panel is a native overlay, not a web page.

## Security

- Only TikTok and the sign-in providers it uses (Google, Apple, Facebook) load
  inside the app; other links open in the device's browser.
- Host checks use the parsed URI host, never substring matching.
- TLS certificate errors abort the load.
- Camera, microphone and location requests from pages are denied.
- Safe Browsing stays enabled; file and content access are off.
- No JavaScript bridge; no secrets in URLs or logs.

## Build

CI builds a single armv7 release APK on every push to `main`:
`.github/workflows/build.yml` → artifact `FixTok-7-tv-armv7`
(`FixTok-7-tv-armv7.apk` + `SHA256SUMS.txt`).

Locally:

```bash
./gradlew :app:assembleRelease :app:testReleaseUnitTest
adb install -r app/build/outputs/apk/release/app-armeabi-v7a-release.apk
```

## Architecture

```text
FixTok
  ├── MainActivity     — native screen, remote keys, menu, error card, splash
  ├── TikTokClients    — WebView client (navigation policy, errors, SSL),
  │                      chrome client (fullscreen, popups, permissions),
  │                      WebViews factory (desktop settings + UA patches)
  ├── VirtualPointer   — optional pointer driven by the D-pad
  ├── SiteData         — clears cookies, storage and cache on sign-out
  └── Policy           — pure rules (domains, user agent, scale, session), unit-tested
```

## Support

Donations (USDT): `0xf3582caCE9450d8A9d9291D359Af75c89FC86C75`

Thank you for supporting FixTok! ❤️

## Changelog

### 7.0
- Restored the missing Kotlin sources; the project compiles again.
- Google sign-in unblocked (desktop UA, client-hint and `window.chrome`
  patching, third-party cookies, popup windows) with an email/QR fallback.
- Native TV menu, focus ring, splash, progress bar, error card, renderer
  crash recovery and popup sign-in windows.
- armv7-only CI build (`assembleRelease` + unit tests in one Gradle run).
- Fixed corrupted PNG icons/banner and stopped committing `app/build/`.
