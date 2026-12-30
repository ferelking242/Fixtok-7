# FixTok 7

FixTok is an unofficial TikTok client for Android TV / Google TV. TikTok only
supplies the videos: the feed is played on a phone-shaped stage, TikTok's own
header, tab bar and side rails are hidden, and the navigation, player controls,
menu, splash, errors and dialogs are native Android TV UI.

````
FixTok 7 · Android TV · armeabi-v7a only
````

## Features

- 📱 Mobile TikTok feed on a 9:16 stage: the app-like feed with the mini-drama
  and shopping entries the desktop site no longer has
- 🧭 Native feed player: OK play/pause, Up/Down next/previous video, Left/Right
  seek 10 s, Menu for the panel - TikTok's own UI is hidden
- 🖥️ Desktop site still one menu entry away, auto-zoomed to the TV width
- 🔁 No reload on resume: last page, history and cookies are kept between
  launches, and the activity restores its WebView state
- 🎮 D-pad, OK, Back, Menu and Play/Pause handling with a native menu
- 🖱️ Optional on-screen pointer for pages that need a mouse
- 🔐 Sign-in on TikTok's own pages in a dedicated desktop window; no password
  ever sees the app
- 🍪 Session kept between launches; "Sign out and clear data" wipes it
- 🎬 HTML5 fullscreen video, popup windows (Google/Facebook sign-in), crash recovery
- 🚀 Native splash and native error card with automatic retry

## Sign-in

TikTok offers Google, Apple, Facebook, email and QR sign-in.

Sign-in always opens in a dedicated desktop-Chrome window, so the feed itself
can keep the mobile layout.

Google blocks its own account pages inside embedded browsers ("This browser or
app may not be secure"). FixTok 7 removes every signal Google uses for that
check: the window presents a desktop Chrome user agent, overrides
`navigator.userAgentData` client hints before page scripts run, adds the
`window.chrome` object, accepts third-party cookies, and loads OAuth popups in a
real WebView window. If Google still refuses, the app detects the interstitial
and offers TikTok's email/password form (or scan the QR code with the TikTok app
on your phone).

## Remote control

Feed mode (default):

| Remote button | Action |
|---|---|
| OK | Play / pause the video |
| Up / Down | Previous / next video in the feed |
| Left / Right | Seek 10 s back / forward |
| Menu / Info | Open the native control panel |
| Back | Go back, press twice to exit |

Desktop mode, login, search and settings pages keep the normal page navigation:
D-pad moves the focus inside TikTok, OK clicks. The pointer is available in both
modes and takes over the D-pad while it is on.

## Control panel

Reload home, For You, Explore, Search, My profile, Previous/next video, Refresh,
Back, Forward, pointer toggle, Play/pause, Feed mode on/off (hide TikTok's UI),
mobile/desktop layout, Sign in, Sign out and clear data, Close. Everything is
keyboard-focusable with a visible focus ring, and the panel is a native overlay,
not a web page.

## Package

`com.fixtok.tv7` (versionCode 8, versionName 7.1). The id is intentionally
different from the original FixTok, so both apps install side by side on the
same TV with their own cookies and sessions.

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

### 7.1
- Mobile feed on a 9:16 stage: TikTok's app-like layout with the entries the
  desktop site dropped (mini dramas, shop).
- Native feed player: OK play/pause, Up/Down next/previous, Left/Right seek,
  and TikTok's own header/tab bar hidden behind a toggleable feed mode.
- Last page, history and WebView state survive restarts; no reload on resume.
- Sign-in moved to a desktop-Chrome window so Google keeps working while the
  feed stays mobile.
- Menu gains For You, Explore, Search, Profile, previous/next video and the two
  layout switches.

### 7.0
- Restored the missing Kotlin sources; the project compiles again.
- Google sign-in unblocked (desktop UA, client-hint and `window.chrome`
  patching, third-party cookies, popup windows) with an email/QR fallback.
- Native TV menu, focus ring, splash, progress bar, error card, renderer
  crash recovery and popup sign-in windows.
- armv7-only CI build (`assembleRelease` + unit tests in one Gradle run).
- Fixed corrupted PNG icons/banner and stopped committing `app/build/`.
