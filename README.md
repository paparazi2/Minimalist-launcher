<p align="center">
  <img src="banner.png" alt="Still — minimalist launcher" width="100%">
</p>

<h1 align="center">Still — Minimalist Launcher</h1>

<p align="center">
  <b>Your phone, minus the noise.</b><br>
  A distraction-free Android launcher with a pure black, text-only home screen —<br>
  no icons, no widgets, no badges, no wallpaper. Just the time and the apps that matter.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/version-2.5-f59e0b?style=for-the-badge" alt="Version 2.5">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/APK%20size-69%20KB-111111?style=for-the-badge" alt="69 KB">
  <img src="https://img.shields.io/badge/offline-no%20internet%20permission-334155?style=for-the-badge" alt="Offline">
</p>

<p align="center">
  <a href="still-launcher.apk"><b>⬇️ Download the APK (v2.5)</b></a>
  &nbsp;·&nbsp;
  <a href="still-status-video.mp4"><b>🎬 Watch the 30-sec promo video</b></a>
  &nbsp;·&nbsp;
  <a href="#-features">Features</a>
  &nbsp;·&nbsp;
  <a href="#-focus--protection">Focus & Protection</a>
  &nbsp;·&nbsp;
  <a href="#build-from-source">Build it yourself</a>
</p>

---

## 🌑 Why Still?

Modern phones are slot machines. Still turns yours back into a tool:

- 🏠 **Text-only home** — clock, date, and at most **4 pinned apps**. Nothing else.
- 🔍 **Swipe sideways** — full alphabetical app list with instant search.
- 🔔 **Swipe down** — Still's own minimalist notification shade, plain text only.
- 🎯 **Focus mode** — Pomodoro & timers with a Strict Mode you cannot escape early.
- 🛡️ **Protection Lock** — block Reels, Shorts and adult content for up to **7 days**, no off switch.
- 📊 **Screen time, daily limits, streaks** — see where your day actually goes.
- 🪶 **69 KB, fully offline** — no internet permission, no tracking, no ads. Ever.

> Built by [Aditya Yadav](https://github.com/paparazi2) for his Moto Edge 60 Pro.
> Works on any Android 8.0+ phone.

---


## Features

- **Text-only home screen** — clock, date and at most four pinned apps, nothing else
- **Swipe sideways** for the full alphabetical app list with instant search
- **Swipe down** for Still's own minimalist notification shade — plain-text
  notifications with text toggles (Torch, Wi-Fi, Bluetooth, Do Not Disturb).
  Android does not let a launcher replace the system shade, so swiping from
  the very top edge still opens the system one; swipe down anywhere else on
  the home screen for Still's shade. Grant notification access when asked.
- **Recently installed** section at the top of the drawer (apps installed in
  the last 14 days, up to five), then folders, then the alphabetical list
- **Long-press any app** for a menu: In-app time reminder (notification after
  15 minutes in that app), Add/Remove from favorites (maximum four on the
  home screen), Block/Unblock, Rename, Hide/Unhide, Move to folder,
  Uninstall, App info
- **Folders** appear as expandable text rows in the drawer; tap to open/close
- **Hidden apps** disappear from the drawer and home; long-press the
  "Settings" text at the drawer bottom to show them again (labelled hidden)
- **Blocked apps** stay visible but tapping them only shows "Blocked"
- Works on any Android phone running **Android 8.0 (API 26) or newer**
- Tiny APK, no internet access, no tracking
- **Focus (Regain-style)** — tap the clock or "Focus" on the home screen:
  - Timer presets 25/45/60/90 min, Pomodoro (25 focus / 5 break cycles),
    and a count-up Stopwatch; countdown shows on the home screen,
    notification when a phase ends
  - **Strict Mode**: session cannot be paused or ended early; apps marked
    distracting (long-press menu or Focus screen picker) and blocked apps
    cannot open from the launcher until it finishes — your 4 home apps
    still work. Safety caps: timer max 90 min, strict Pomodoro auto-ends
    after 4 cycles, Strict not available for Stopwatch
  - **Daily app limits** (long-press → Set daily limit: 15/30/60/120 min);
    needs usage access (Still prompts to grant it); launch is refused once
    today's usage reaches the limit
  - **Screen time**: today's total under the date on home, per-app usage
    next to names in the drawer, top apps on the Focus screen
    (all need usage access)
  - **Streak**: consecutive days with a completed focus session,
    shown on the Focus screen
  - **Daily schedule**: one repeating focus reminder (time + duration)
    set on the Focus screen
  - **Locked during focus**: while any session runs, distracting-app
    selection and all Focus settings are hidden/locked, and the long-press
    menu cannot change Block/Hide/daily-limit/distracting. In Strict Mode
    there are no pause/end controls at all, Back does nothing on the Focus
    screen, favourites/uninstall/app-info menu items are locked, and
    distracting/blocked/social apps show "🔒 locked" in the drawer
  - **Calm focus screen**: gradient background, breathing circle, large
    countdown, progress bar, and your allowed (favourite) apps tappable
    right there
  - **Content blocker** (best effort): enable Still's accessibility
    service ("Still content blocker") in Android Settings. Toggles in
    Focus: Reels/Shorts blocker (presses Back on the Instagram Reels /
    YouTube Shorts player) and Block adult content, on by default
    (presses Back on adult sites in browsers via domain/keyword match,
    sends adult apps home). During Strict focus it also sends
    distracting and default social apps (Instagram, YouTube, Facebook,
    Snapchat, TikTok, X, Reddit) home however they were opened —
    notifications and recents included — unless favourited. Heuristic
    detection — app updates may break it, keyword matching can miss or
    false-positive, and the service/admin can still be turned off in
    Android Settings: friction, not an absolute lock
  - **Admin protection** (optional): grant Device Admin on the Focus screen
    and Android prevents uninstalling Still until you deactivate it in
    Settings, so Strict focus cannot be escaped by uninstalling. Minimal
    policy only; Still never locks or wipes the phone. Settings itself is
    deliberately not blocked, so you are never locked out

- **Permission Guardian** (v1.5): Focus screen has a **Permissions**
  section listing Notifications, Usage access, Accessibility content
  blocker, Device Admin, Notification access (shade), Display over other
  apps and Battery optimization exemption, each Granted/Missing; tap a
  row for its Settings screen, or **Grant all** to walk through the
  missing ones one by one. First run shows a "Set up protection
  permissions" banner on home. **Strict focus will not start** until the
  Accessibility blocker and Device Admin are granted (non-strict works
  without). Android always lets the user revoke these in Settings — no
  app can hide or lock the toggles without Device Owner — so Still
  remembers what was granted: if a permission is removed, home shows a
  persistent "⚠ Protection off: … removed · tap to fix" banner plus a
  notification until it is granted again; during Strict focus the
  warning repeats every minute. Battery exemption keeps focus alarms
  and the blocker from being killed

- **Break-only end + auto-lock + record** (v1.6):
  - **Pomodoro can only be ended during the break** — in the focus
    phase there is no Pause and no End button at all, Strict or not,
    and Back does nothing ("End option break mein milega"). The break
    screen shows **End session** (also in Strict). Timer: Strict still
    has no end; non-Strict timer end asks for confirmation and records
    the minutes actually focused. Stopwatch end records its minutes
  - **Auto-locked focus interface**: starting focus (or returning to
    the launcher during a focus phase) goes straight to the locked
    bubble focus screen; settings stay hidden and only
    **non-distracted selected apps** show — home favourites plus apps
    chosen in Focus → "Choose allowed apps" (distracting/blocked/social
    apps can never be allowed)
  - **Break sound**: a chime + vibration plays when a break starts,
    when focus resumes, and when a session finishes. Silent ringer
    mode = vibration only
  - **Focus record**: every completed focus phase and partial session
    is logged by date. Focus screen shows **today's total, last
    7 days (week) total, and a per-day text-bar list** for the week,
    alongside the streak. History is kept ~60 days on-device



## Install

1. Download `still-launcher.apk` and install it (allow "install from unknown sources" if asked).
2. Press the Home button and choose **Still** as your default launcher
   (or go to Settings → Apps → Default apps → Home app → Still).
3. Long-press any app name for options (pin to home, block, hide, rename, folder…).

To go back, switch the default Home app to your previous launcher in Settings.

## Build from source

Requires a JDK 17 and the Android SDK (platform 34, build-tools 34).

```sh
./build.sh
```

This compiles the app with `aapt2`, `javac` and `d8`, then signs it with a
locally generated debug key, producing `still-launcher.apk`.
No Gradle needed — the whole app is one Java file.

## Design principles

- Black is the only background. White is the only colour.
- If it does not help you open an app or tell the time, it is not on screen.
- Your phone should be a tool, not a slot machine.

Built by Aditya Yadav.

## Protection Lock (v1.7)

Regain-style timed strict lock, independent of focus sessions. On the
Focus screen, **Lock protection** asks for how long: 1 / 3 / 6 / 12 /
24 hours, or custom hours (max 24 per lock, renewable). While locked:

- Reels/Shorts blocker and adult content blocker are forced ON
  (enforced in the accessibility service check, whatever the toggles say)
- Strict settings are frozen: blocker toggles, distracting apps, block
  list, daily limits, hide, allowed apps, favourites, schedule,
  uninstall and app info cannot change from any Still UI
- There is no early-off button anywhere; the end time is stored as a
  timestamp, so the lock survives reboot
- Home screen shows "🔒 Protection locked · Xh Ym left"

When the time ends, Still notifies and asks **"Protection time over.
Set again?"** with the same duration choices. "Not now" snoozes the
question for a day.

Honest limits: Android still lets the user revoke the accessibility
service or deactivate Device Admin in system Settings (admin
deactivation shows a warning with the remaining lock time, and the
Permission Guardian banner appears if a granted permission is
removed). It is strong friction, not device-owner/MDM control.

## All-apps content blocking (v1.8)

The content blocker now works in **any app**, during focus and off
focus, whenever its toggles are on (Focus screen → Content blocker) or
Protection Lock forces them on. Requires the **Still content blocker**
accessibility service enabled in Android Settings.

- **Short videos everywhere:** full-screen short players are detected
  by strong view-id/class markers (YouTube Shorts, Instagram/Facebook
  Reels, Snapchat Spotlight, generic short/vertical-video players in
  third-party apps) and sent Back. Short-video-only apps (TikTok, Moj,
  Josh, Chingari, ShareChat, Roposo, TakaTak, Likee, Kwai) are sent
  Home on sight. Normal feeds/search are not blocked: the word
  "reels" in text alone never triggers it.
- **Adult content everywhere:** known adult domains/brands match in
  any app (browsers, in-app WebViews, chat link previews); generic
  words only match in browsers or URL-like text. Adult apps go Home.
- Still itself, Settings, dialer and keyboards are never scanned.

Honest limits: heuristic detection — app updates can change view ids
and new adult sites can slip through; a page/chat merely naming an
adult brand can false-positive and get sent Back. Scan is budgeted
(300 nodes, 800 ms throttle) to limit battery use.

## Always-on blockers + YouTube adult scan (v1.9)

- Short-video and adult blockers have **no off toggle**. They are
  always on; tapping either row asks how long to strictly lock them
  (1/3/6/12 hours, **1/2/3/7 days**, or custom hours up to 168).
  During the lock nobody can turn them off or change strict settings.
  The **only** off switch is "Turn off blockers" in the expiry dialog
  after a lock has ended; starting a new lock turns them back on.
- Adult blocking now also scans **inside YouTube** (search box,
  results, video titles/descriptions) and browsers (including
  youtube.com search URLs) for adult keywords with word boundaries
  (porn, xxx, sex, nude, adult, erotic, hentai, brands, Hindi roman
  and Devanagari variants) and presses Back. Word boundaries mean
  "Essex" does not match "sex", but strict by design: even
  educational titles containing those words are blocked.

## Settings Guard + complete short blocking (v2.0)

- **Settings Guard:** while blockers are on, the accessibility service
  bounces (Home + "Locked by Still") Settings/installer pages that
  could switch Still off: its accessibility service page, device
  admin, usage/special/notification access for Still, its app-info /
  force-stop / uninstall screens. During Protection Lock, the whole
  category pages (Installed services, Device admin apps, Usage
  access, Special app access, Notification access) are bounced too.
  General Settings (Wi-Fi, display, etc.) stays usable.
- **Granting still works:** when Still itself sends you to Settings
  to *grant* a missing permission (Grant all, Open Accessibility
  settings, admin/usage prompts), it opens a 2-minute window during
  which the guard stands down. During Protection Lock, tapping an
  already-granted permission does not open Settings at all — it
  shows "Locked by Still". To change permissions legitimately, wait
  for the lock to expire, then use Still's own grant flow.
- **Short videos, every format:** detection markers expanded
  (shelves, tabs, vertical pagers, short-form/mini/micro-video
  players) plus selected Shorts/Reels/Clips/Spotlight tab detection,
  on top of the v1.8 all-apps player detection and short-video-only
  apps sent Home.

Honest limits: the guard runs inside the accessibility service, so
if that service is somehow already off, the guard cannot run — that
is unavoidable without Device Owner/MDM. Detection is text-based
and OEM Settings skins vary, so a page may occasionally slip
through or (rarely) a harmless page mentioning Still may bounce.
Android Settings revocation remains possible in principle; this
makes it slow, visible and deliberate rather than one tap.

## No Settings button once granted (v2.1)

- Once the accessibility blocker is on, the Focus screen shows
  "Accessibility blocker: On 🔒" as plain text — the
  "Open Accessibility settings" button is gone. It only appears
  when the service is missing, to grant it.
- Same for every permission: granted rows in the Permissions
  section are non-tappable locked text ("Granted 🔒"), and no
  code path opens Settings (or the guard's 2-minute window) for
  an already-granted permission, Protection Lock or not. The
  window opens only to grant a *missing* permission, and closes
  as soon as you return to Still.
- Settings Guard strengthened: the category pages (Installed
  services, Device admin apps, Usage access, Special app
  access, Notification access) are now bounced always, not only
  during Protection Lock.

## v2.2 — YouTube Shorts aggressive + PiP/split guard
- YouTube Shorts player detected from visible text combos ("Search
  related content" bar, Subscribe + like/comment/share rail, reel/
  shorts view ids, Shorts tab tap) -> Back, then Home if YouTube/PiP
  remains (Back alone can spawn PiP).
- PiP/floating overlay windows from social/video apps (incl. over
  Still home) -> Home. Split screen with distracting/social app
  during Strict focus or Protection Lock -> Home.
- Accessibility config now retrieves interactive windows + view ids.
- Limitation: other apps' PiP/overlay permission cannot be revoked
  by Still; detection + Home is the enforcement. Heuristic text
  matching can miss if YouTube changes its UI labels.

## v2.5 — clean version (AI removed)
- AI Coach, floating bubble, Gemini connection and spoken TTS
  announcements removed at user request. INTERNET, RECORD_AUDIO and
  SET_ALARM permissions removed. Everything else unchanged: focus/
  Pomodoro/Strict, Protection Lock, always-on short-video + adult
  blocker, Settings Guard, PiP/split guard, Permission Guardian,
  folders/hide/block/limits, notification shade, recently installed.
  Break/finish alerts are chime + vibration + notification only.

## Download

Latest APK: `still-launcher.apk` in this repository (v2.5, ~69 KB).
Install it, then set Still as your default home app:
Settings → Apps → Default apps → Home app → Still.

## Build from source

No Gradle needed. You need JDK 17 and the Android SDK
(platform 34 + build-tools 34):

```bash
ANDROID_HOME=~/android-sdk JAVA_HOME=~/jdk17 ./build.sh
```

This produces `still-launcher.apk`, signed with a debug keystore
(generated on first build if missing).

## Version

**v2.5** — clean build: focus timer/Pomodoro with Strict Mode,
Protection Lock (up to 7 days), always-on Reels/Shorts and
adult-content blocking, Settings/PiP/split-screen guards,
Permission Guardian, daily limits, focus records and streaks,
minimalist notification shade. Fully offline, no internet permission.

Made by Aditya Yadav for his Moto Edge 60 Pro; works on any
Android 8.0+ phone.
