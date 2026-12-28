package com.aditya.stilllauncher;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.util.List;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.HashSet;
import java.util.Set;

/**
 * Still content blocker (best effort, Regain-style) — v1.8: works in ANY
 * app, during focus AND off focus, whenever the toggles are on (or
 * Protection Lock forces them on).
 *
 *  - Short-video player in any app -> Back. Detection needs STRONG
 *    markers only: view ids / class names of a full-screen short player
 *    (shorts_player, reel_viewer, clips_viewer, spotlight, short_video,
 *    vertical_video, ...), never just the word "reels" in text, so normal
 *    feeds/search are not blocked. Known short-video-only apps (TikTok,
 *    Moj, Josh, Chingari, ShareChat, Roposo, TakaTak) -> Home on sight.
 *  - Adult content in any app -> Back (adult app package -> Home).
 *    Brand/domain keywords match anywhere (browser, in-app WebView,
 *    chat previews); generic words ("porn", "xxx") only match in a
 *    browser or URL-like text, to limit false positives in chats.
 *  - v1.9: adult KEYWORD scan inside YouTube (search box, results,
 *    video titles/descriptions) and browsers (incl. youtube.com
 *    search URLs) with word boundaries, so "Essex" never matches
 *    "sex" but a search/title containing porn/xxx/nude/sex/erotic/
 *    hentai/Hindi variants is sent Back. Strict by design: even
 *    educational titles with those words are blocked.
 *  - During Strict focus, distracting/default-social foreground -> Home
 *    (favourites exempt), closing notification/recents loophole.
 *
 * v2.0 Settings Guard: Settings pages that could switch Still off
 * (its accessibility service, device admin, usage access, special
 * access, notification access, app info / uninstall) are bounced
 * Home whenever blockers are on, except during the 2-minute window
 * Still itself opens when sending the user to GRANT a permission.
 * General Settings (Wi-Fi, display, ...) stays usable.
 *
 * Skipped entirely: Still itself, dialer/telecom, keyboards,
 * SystemUI. Heuristic by nature: app updates can change ids, keyword
 * matching can miss or false-positive, and the user can always disable
 * the accessibility service in Settings. Friction, not a lock.
 * Defensive: failures swallowed; scan is depth/node budgeted and
 * throttled. Nothing is read, stored or sent anywhere.
 */
public class ReelsBlockerService extends AccessibilityService {

    /** Live instance for Home/Back actions. */
    private static volatile ReelsBlockerService instance;

    public static boolean goHome() {
        ReelsBlockerService svc = instance;
        if (svc == null) return false;
        try { return svc.performGlobalAction(GLOBAL_ACTION_HOME); }
        catch (Exception e) { return false; }
    }

    public static boolean goBack() {
        ReelsBlockerService svc = instance;
        if (svc == null) return false;
        try { return svc.performGlobalAction(GLOBAL_ACTION_BACK); }
        catch (Exception e) { return false; }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        if (instance == this) instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    private long lastActionAt = 0;
    private long lastScanAt = 0;
    private long lastWindowCheckAt = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private static final Set<String> BROWSERS = new HashSet<>(Arrays.asList(
            "com.android.chrome", "com.chrome.beta", "com.chrome.dev",
            "org.mozilla.firefox", "org.mozilla.firefox_beta",
            "com.opera.browser", "com.opera.mini.native",
            "com.brave.browser", "com.microsoft.emmx",
            "com.sec.android.app.sbrowser", "com.duckduckgo.mobile.android",
            "com.vivaldi.browser", "com.kiwibrowser.browser",
            "org.torproject.torbrowser", "com.UCMobile.intl",
            "com.mi.globalbrowser", "com.heytap.browser"));

    /** Never scanned/blocked: system surfaces the user must reach. */
    private static final Set<String> SKIP_PACKAGES = new HashSet<>(Arrays.asList(
            "com.android.systemui",
            "com.google.android.dialer", "com.android.dialer",
            "com.android.server.telecom", "com.android.incallui",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.microsoft.swiftkey", "com.touchtype.swiftkey"));

    /** Short-video-only apps: Home on sight when short block is on. */
    private static final Set<String> SHORT_VIDEO_APPS = new HashSet<>(Arrays.asList(
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
            "com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.lite",
            "in.mohalla.video", "com.mohalla.sharechat",
            "com.josh", "com.eterno.josh", "io.chingari.app",
            "com.roposo.android", "com.mxtech.takatak",
            "com.like", "video.like", "com.kwai.video",
            "com.zili", "com.triller.droid"));

    /** Strong adult brand/domain keywords: match in any app. */
    private static final String[] ADULT_STRONG = {
            "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn",
            "brazzers", "onlyfans", "fansly", "spankbang", "tube8",
            "porntrex", "eporner", "hqporner", "beeg", "motherless",
            "chaturbate", "stripchat", "livejasmin", "cam4", "myfreecams",
            "bongacams", "rule34", "nhentai", "hentai", "javhd", "javlibrary",
            "adultfriendfinder", "ashleymadison", "fapello", "thothub",
            "simpcity", "coomer", "kemono", "erome", "redgifs",
            "sex.com", "porn.com", "xxx.com", "adult.com", "xnxx.com",
            "xvideos.com", "pornhub.com", "onlyfans.com"
    };

    /** Generic words: only in browsers or URL-like text. */
    private static final String[] ADULT_GENERIC = {
            "porn", "xxx", "sex video", "adult video", "nude video",
            "hot video", "desi mms", "mms leak"
    };

    private static final Set<String> YOUTUBE = new HashSet<>(Arrays.asList(
            "com.google.android.youtube", "com.google.android.apps.youtube.kids",
            "app.revanced.android.youtube", "com.google.android.youtube.tv"));

    /** Adult words, word-boundary matched (v1.9 YouTube/browser scan). */
    private static final Pattern ADULT_WORDS = Pattern.compile(
            "\\b(porn|porno|pornography|xxx|sex|sexy|nude|nudes|nudity|"
            + "adult|erotic|erotica|hentai|brazzers|onlyfans|pornhub|"
            + "xvideos|xnxx|xhamster|redtube|youporn|spankbang|"
            + "chaturbate|stripchat|fap|masturbat\\w*|orgasm|"
            + "desi mms|mms leak|blue film|hot girl|hot girls|"
            + "gandi video|ganda video|ashleel|nanga|nangi|chudai)\\b"
            + "|पोर्न|सेक्स|नग्न|अश्लील|गंदी वीडियो",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Set<String> ADULT_PACKAGES = new HashSet<>(Arrays.asList(
            "com.pornhub", "com.xvideos", "com.xnxx", "com.xhamster",
            "com.onlyfans", "com.chaturbate", "com.stripchat"));

    /** Strong short-player markers in view ids (lowercase substrings). */
    private static final String[] SHORT_ID_MARKERS = {
            "shorts_player", "shorts_recycler", "shorts_container",
            "shorts_viewer", "reel_viewer", "reels_viewer", "reel_recycler",
            "reels_recycler", "reels_player", "reel_player", "reels_container",
            "clips_viewer", "clips_recycler", "clips_container", "clips_player",
            "spotlight_player", "spotlight_viewer", "spotlight_container",
            "short_video_player", "short_video_recycler", "shortvideo",
            "vertical_video_player", "verticalvideo", "vertical_video_recycler",
            "watch_shorts", "video_shorts_player", "shorts_pager",
            "reels_pager", "clips_pager", "shorts_shelf", "reels_shelf",
            "clips_shelf", "spotlight_shelf", "shorts_tab", "reels_tab",
            "clips_tab", "spotlight_tab", "vertical_pager",
            "shorts_view_pager", "reel_view_pager", "clips_view_pager",
            "short_form_video", "shortform_video", "mini_video_player",
            "micro_video_player", "snap_spotlight", "shorts_feed",
            "reels_feed", "clips_feed", "vertical_feed", "shorts_grid"
    };

    /** Settings / installer packages the Settings Guard watches. */
    private static boolean isSettingsPackage(String pkg) {
        return pkg.equals("com.android.settings")
                || pkg.contains(".settings")
                || pkg.equals("com.miui.securitycenter")
                || pkg.equals("com.samsung.android.lool");
    }

    private static boolean isInstallerPackage(String pkg) {
        return pkg.contains("packageinstaller")
                || pkg.equals("com.google.android.packageinstaller");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            if (event == null) return;
            CharSequence pkgCs = event.getPackageName();
            if (pkgCs == null) return;
            String pkg = pkgCs.toString();
            if (SKIP_PACKAGES.contains(pkg)
                    || pkg.contains("inputmethod")) return;
            if (pkg.equals(getPackageName())) {
                // Still in front: only the PiP/overlay/split guard
                // runs, so a floating Shorts window over the home
                // screen is bounced too.
                long nowS = System.currentTimeMillis();
                if (Focus.reelsBlockOn(this)
                        && nowS - lastWindowCheckAt >= 800
                        && nowS - lastActionAt >= 800) {
                    lastWindowCheckAt = nowS;
                    checkWindows(Focus.isStrictFocusPhase(this));
                }
                return;
            }

            long now0 = System.currentTimeMillis();
            // 0. Settings Guard (v2.0): bounce pages that can switch
            // Still off, unless Still opened Settings to grant (window)
            // or blockers were deliberately turned off after expiry.
            if ((isSettingsPackage(pkg) || isInstallerPackage(pkg))
                    && !Focus.blockersOff(this)
                    && !Focus.settingsWindowOpen(this)
                    && now0 - lastActionAt >= 800) {
                if (isDangerousSettingsPage(event)) {
                    act(now0, GLOBAL_ACTION_HOME, "Locked by Still");
                }
                return; // never content-scan Settings/installer
            }
            if (isSettingsPackage(pkg) || isInstallerPackage(pkg)) return;

            boolean reelsOn = Focus.reelsBlockOn(this);
            boolean adultOn = Focus.adultBlockOn(this);
            boolean strict = Focus.isStrictFocusPhase(this);
            if (!reelsOn && !adultOn && !strict) return;

            long now = System.currentTimeMillis();

            // 0b. PiP / overlay / split-screen guard (v2.2): a floating
            // Shorts/Reels window over the launcher, or a distracting
            // app in split screen during Strict/Lock, -> Home. Runs
            // even when the foreground app is Still itself is handled
            // by window events from other packages; checked here on
            // any event, throttled to 800ms.
            if ((reelsOn || adultOn || strict)
                    && now - lastWindowCheckAt >= 800
                    && now - lastActionAt >= 800) {
                lastWindowCheckAt = now;
                if (checkWindows(strict)) return;
            }

            // 0c. YouTube Shorts fast path (v2.2): the full-screen
            // Shorts player often exposes no strong view ids, so for
            // YouTube specifically use visible-text combinations:
            // "Search related content" bar, selected Shorts tab, or
            // Subscribe + like/comment/share side rail. Back, and if
            // YouTube/PiP is still around shortly after, Home (Back
            // alone can spawn PiP instead of closing the player).
            if (reelsOn && YOUTUBE.contains(pkg)
                    && now - lastActionAt >= 800) {
                if (isYouTubeShorts(event)) {
                    act(now, GLOBAL_ACTION_BACK,
                            "Shorts blocked by Still");
                    handler.postDelayed(() -> {
                        try {
                            if (Focus.reelsBlockOn(this)
                                    && (youtubeForegroundOrPip())) {
                                act(System.currentTimeMillis(),
                                        GLOBAL_ACTION_HOME,
                                        "Shorts blocked by Still");
                            }
                        } catch (Exception ignored) {}
                    }, 700);
                    return;
                }
            }

            if (now - lastActionAt < 1500) return;

            // 1. Strict focus: distracting/default-social foreground -> Home.
            if (strict && !Focus.favouritePackages(this).contains(pkg)
                    && (Focus.isDistracting(this, pkg)
                            || Focus.stringSet(this, Focus.K_BLOCKED).contains(pkg)
                            || Focus.DEFAULT_DISTRACTING.contains(pkg))) {
                act(now, GLOBAL_ACTION_HOME, "Strict focus · "
                        + Focus.formatClock(Focus.remainingMs(this)) + " left");
                return;
            }

            // 2. Adult app package -> Home.
            if (adultOn && (ADULT_PACKAGES.contains(pkg)
                    || containsAny(pkg.toLowerCase(), ADULT_STRONG))) {
                act(now, GLOBAL_ACTION_HOME, "Blocked by Still");
                return;
            }

            // 3. Short-video-only app -> Home.
            if (reelsOn && SHORT_VIDEO_APPS.contains(pkg)) {
                act(now, GLOBAL_ACTION_HOME, "Short videos blocked by Still");
                return;
            }

            if (!reelsOn && !adultOn) return;
            if (now - lastScanAt < 800) return;
            lastScanAt = now;

            // 4. One budgeted scan for both adult + short-player markers.
            boolean shortHit = false;
            CharSequence cls = event.getClassName();
            if (reelsOn && cls != null) {
                shortHit = isShortPlayerClass(cls.toString().toLowerCase());
            }
            boolean adultHit = false;
            AccessibilityNodeInfo root = null;
            try { root = getRootInActiveWindow(); } catch (Exception ignored) {}
            if (root != null) {
                boolean[] hits = new boolean[3];
                boolean keywordScan = YOUTUBE.contains(pkg)
                        || BROWSERS.contains(pkg);
                scan(root, 0, new int[]{300}, BROWSERS.contains(pkg),
                        keywordScan, reelsOn, adultOn, hits);
                shortHit = shortHit || hits[0];
                adultHit = hits[1];
                try { root.recycle(); } catch (Exception ignored) {}
            }
            if (adultHit) {
                act(now, GLOBAL_ACTION_BACK, "Blocked by Still");
            } else if (shortHit) {
                act(now, GLOBAL_ACTION_BACK, "Short videos blocked by Still");
                // Back can minimise the player into PiP instead of
                // closing it; if a PiP window remains, go Home.
                handler.postDelayed(() -> {
                    try {
                        if (Focus.reelsBlockOn(this) && pipWindowPresent()) {
                            act(System.currentTimeMillis(),
                                    GLOBAL_ACTION_HOME,
                                    "Short videos blocked by Still");
                        }
                    } catch (Exception ignored) {}
                }, 700);
            }
        } catch (Exception ignored) {
            // Never crash because of the blocker.
        }
    }

    private void act(long now, int action, String msg) {
        lastActionAt = now;
        performGlobalAction(action);
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private boolean containsAny(String s, String[] keys) {
        for (String k : keys) if (s.contains(k)) return true;
        return false;
    }

    /** Class-name marker: needs player/activity/fragment/viewer context. */
    private boolean isShortPlayerClass(String c) {
        boolean topic = c.contains("shorts") || c.contains("reels")
                || c.contains("clips") || c.contains("spotlight")
                || c.contains("shortvideo") || c.contains("verticalvideo")
                || c.contains("shortform") || c.contains("minivideo")
                || c.contains("microvideo");
        boolean ctx = c.contains("player") || c.contains("activity")
                || c.contains("fragment") || c.contains("viewer")
                || c.contains("pager") || c.contains("recycler");
        return topic && ctx;
    }

    private boolean adultTextHit(String raw, boolean inBrowser,
                                 boolean keywordScan) {
        if (raw == null) return false;
        String s = raw.toLowerCase();
        if (containsAny(s, ADULT_STRONG)) return true;
        // YouTube app / browser: search text, results and titles.
        // Also catches youtube.com/results?search_query=porn URLs.
        if (keywordScan && ADULT_WORDS.matcher(raw).find()) return true;
        boolean urlLike = inBrowser || s.contains("http") || s.contains("www.")
                || s.contains(".com") || s.contains(".net") || s.contains(".org")
                || s.contains(".in/") || s.contains(".xyz") || s.contains(".top");
        return urlLike && containsAny(s, ADULT_GENERIC);
    }

    /**
     * Single depth/node-budgeted traversal. hits[0]=short player,
     * hits[1]=adult. Stops early once both needed hits found.
     */
    private void scan(AccessibilityNodeInfo node, int depth, int[] budget,
                      boolean inBrowser, boolean keywordScan,
                      boolean wantShort, boolean wantAdult, boolean[] hits) {
        if (node == null || depth > 10 || budget[0]-- <= 0) return;
        if ((!wantShort || hits[0]) && (!wantAdult || hits[1])) return;
        try {
            if (wantShort && !hits[0]) {
                String id = node.getViewIdResourceName();
                if (id != null && containsAny(id.toLowerCase(), SHORT_ID_MARKERS)) {
                    hits[0] = true;
                } else {
                    CharSequence cn = node.getClassName();
                    if (cn != null && isShortPlayerClass(cn.toString().toLowerCase())) {
                        hits[0] = true;
                    }
                }
            }
            if (wantShort && !hits[0]) {
                // Selected Shorts/Reels/Clips/Spotlight tab = inside it.
                CharSequence t = node.getText();
                CharSequence d = node.getContentDescription();
                String label = t != null ? t.toString().trim().toLowerCase()
                        : d != null ? d.toString().trim().toLowerCase() : "";
                if (node.isSelected() && (label.equals("shorts")
                        || label.equals("reels") || label.equals("clips")
                        || label.equals("spotlight"))) {
                    hits[0] = true;
                }
            }
            if (wantAdult && !hits[1]) {
                CharSequence t = node.getText();
                if (t != null && adultTextHit(t.toString(), inBrowser, keywordScan)) hits[1] = true;
                if (!hits[1]) {
                    CharSequence d = node.getContentDescription();
                    if (d != null && adultTextHit(d.toString(), inBrowser, keywordScan)) hits[1] = true;
                }
            }
            int count = Math.min(node.getChildCount(), 40);
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo child = null;
                try { child = node.getChild(i); } catch (Exception ignored) {}
                if (child != null) {
                    scan(child, depth + 1, budget, inBrowser, keywordScan, wantShort, wantAdult, hits);
                    try { child.recycle(); } catch (Exception ignored) {}
                }
                if ((!wantShort || hits[0]) && (!wantAdult || hits[1])) return;
            }
        } catch (Exception ignored) {}
    }


    /** Social/video packages whose PiP/overlay windows are bounced. */
    private static final Set<String> PIP_PACKAGES = new HashSet<>(Arrays.asList(
            "com.google.android.youtube", "app.revanced.android.youtube",
            "com.instagram.android", "com.facebook.katana",
            "com.facebook.lite", "com.snapchat.android",
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
            "in.mohalla.video", "com.mohalla.sharechat", "com.josh",
            "com.eterno.josh", "io.chingari.app", "com.roposo.android",
            "com.twitter.android", "com.reddit.frontpage"));

    private String windowPackage(AccessibilityWindowInfo w) {
        try {
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null) return null;
            CharSequence p = r.getPackageName();
            try { r.recycle(); } catch (Exception ignored) {}
            return p == null ? null : p.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean pipWindowPresent() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return false;
            for (AccessibilityWindowInfo w : windows) {
                try {
                    if (w.isInPictureInPictureMode()) return true;
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean youtubeForegroundOrPip() {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null) return false;
            for (AccessibilityWindowInfo w : windows) {
                String p = windowPackage(w);
                if (p != null && YOUTUBE.contains(p)
                        && (w.isActive() || w.isInPictureInPictureMode())) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * PiP/overlay/split guard. Returns true if it acted.
     * - PiP window from a social/video app -> Home (kills PiP).
     * - Small floating application window (overlay-style, not full
     *   screen) from those apps -> Home.
     * - Split screen (divider present, or 2+ app windows) with a
     *   distracting/social app while Strict focus or Protection
     *   Lock is on -> Home.
     */
    private boolean checkWindows(boolean strict) {
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows == null || windows.isEmpty()) return false;
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int screenH = getResources().getDisplayMetrics().heightPixels;
            boolean split = false;
            int appWindows = 0;
            String splitBadPkg = null;
            for (AccessibilityWindowInfo w : windows) {
                try {
                    int type = w.getType();
                    if (type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER) {
                        split = true;
                        continue;
                    }
                    if (type != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                    appWindows++;
                    String p = windowPackage(w);
                    if (p == null || p.equals(getPackageName())) continue;
                    if (w.isInPictureInPictureMode()
                            && PIP_PACKAGES.contains(p)) {
                        act(System.currentTimeMillis(), GLOBAL_ACTION_HOME,
                                "Floating video blocked by Still");
                        return true;
                    }
                    // Floating overlay-style window: much smaller than
                    // the screen in both dimensions.
                    Rect b = new Rect();
                    w.getBoundsInScreen(b);
                    if (PIP_PACKAGES.contains(p)
                            && b.width() > 0 && b.height() > 0
                            && b.width() < screenW * 0.85
                            && b.height() < screenH * 0.6) {
                        act(System.currentTimeMillis(), GLOBAL_ACTION_HOME,
                                "Floating video blocked by Still");
                        return true;
                    }
                    if (Focus.isDistracting(this, p)
                            || Focus.DEFAULT_DISTRACTING.contains(p)
                            || PIP_PACKAGES.contains(p)) {
                        splitBadPkg = p;
                    }
                } catch (Exception ignored) {}
            }
            if ((split || appWindows >= 2) && splitBadPkg != null
                    && (strict || Focus.protectionLocked(this))) {
                act(System.currentTimeMillis(), GLOBAL_ACTION_HOME,
                        "Split screen blocked by Still");
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * YouTube Shorts player detection from visible text/descriptions.
     * The player shows a "Search related content" bar on top, a
     * Subscribe button and a like/comment/share side rail, with the
     * Shorts bottom-nav tab selected. Any strong combo counts.
     */
    private boolean isYouTubeShorts(AccessibilityEvent event) {
        try {
            // Tap on the Shorts tab itself.
            if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                CharSequence d = event.getContentDescription();
                if (d != null && d.toString().trim().equalsIgnoreCase("Shorts")) {
                    return true;
                }
                if (event.getText() != null) {
                    for (CharSequence t : event.getText()) {
                        if (t != null && t.toString().trim()
                                .equalsIgnoreCase("Shorts")) return true;
                    }
                }
            }
            AccessibilityNodeInfo root = null;
            try { root = getRootInActiveWindow(); } catch (Exception ignored) {}
            if (root == null) return false;
            StringBuilder sb = new StringBuilder();
            collectText(root, 0, new int[]{350}, sb);
            // Also collect view ids for reel/shorts markers.
            StringBuilder ids = new StringBuilder();
            collectIds(root, 0, new int[]{350}, ids);
            try { root.recycle(); } catch (Exception ignored) {}
            String s = sb.toString().toLowerCase();
            String idStr = ids.toString().toLowerCase();
            if (s.contains("search related content")) return true;
            if (idStr.contains("reel") || idStr.contains("shorts")) return true;
            boolean subscribe = s.contains("subscribe");
            boolean rail = (s.contains("like") && s.contains("share"))
                    || s.contains("comments") || s.contains("remix");
            boolean shortsWord = s.contains("shorts");
            // Player combo: subscribe + side rail, or shorts + rail.
            if (subscribe && rail) return true;
            if (shortsWord && rail && subscribe) return true;
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private void collectIds(AccessibilityNodeInfo node, int depth,
                            int[] budget, StringBuilder sb) {
        if (node == null || depth > 10 || budget[0]-- <= 0) return;
        try {
            String id = node.getViewIdResourceName();
            if (id != null) sb.append(id).append(' ');
            int count = Math.min(node.getChildCount(), 40);
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo child = null;
                try { child = node.getChild(i); } catch (Exception ignored) {}
                if (child != null) {
                    collectIds(child, depth + 1, budget, sb);
                    try { child.recycle(); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }

    /**
     * True when the current Settings/installer window is a page that
     * could disable Still: its accessibility service, device admin,
     * usage/special/notification access, app info, force stop or
     * uninstall. Text-based, best effort across OEM Settings skins.
     */
    private boolean isDangerousSettingsPage(AccessibilityEvent event) {
        try {
            StringBuilder sb = new StringBuilder();
            CharSequence cls = event.getClassName();
            if (cls != null) sb.append(cls).append(' ');
            if (event.getText() != null) {
                for (CharSequence t : event.getText()) {
                    if (t != null) sb.append(t).append(' ');
                }
            }
            if (event.getContentDescription() != null) {
                sb.append(event.getContentDescription()).append(' ');
            }
            AccessibilityNodeInfo root = null;
            try { root = getRootInActiveWindow(); } catch (Exception ignored) {}
            if (root != null) {
                collectText(root, 0, new int[]{250}, sb);
                try { root.recycle(); } catch (Exception ignored) {}
            }
            String s = sb.toString().toLowerCase();
            if (s.isEmpty()) return false;
            boolean still = s.contains("still content blocker")
                    || s.contains("still launcher")
                    || s.contains("com.aditya.stilllauncher")
                    || (s.contains("still") && (s.contains("accessibility")
                            || s.contains("device admin")
                            || s.contains("usage access")
                            || s.contains("special app access")
                            || s.contains("notification access")
                            || s.contains("display over")
                            || s.contains("force stop")
                            || s.contains("uninstall")));
            if (still) return true;
            // Category pages where one tap reaches Still's toggle.
            // v2.1: bounced ALWAYS (not only during Protection Lock)
            // whenever blockers are on — the only way in is Still's
            // own grant window for a missing permission.
            boolean category = s.contains("installed apps")
                    && s.contains("accessibility")
                    || s.contains("installed services")
                    || s.contains("device admin apps")
                    || s.contains("usage access")
                    || s.contains("special app access")
                    || s.contains("notification access")
                    || s.contains("accessibilitysettings")
                    || s.contains("deviceadminsettings")
                    || s.contains("usageaccesssettings")
                    || s.contains("notificationaccesssettings")
                    || s.contains("specialaccesssettings");
            return category;
        } catch (Exception e) {
            return false;
        }
    }

    private void collectText(AccessibilityNodeInfo node, int depth,
                             int[] budget, StringBuilder sb) {
        if (node == null || depth > 10 || budget[0]-- <= 0) return;
        try {
            CharSequence t = node.getText();
            if (t != null) sb.append(t).append(' ');
            CharSequence d = node.getContentDescription();
            if (d != null) sb.append(d).append(' ');
            int count = Math.min(node.getChildCount(), 40);
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo child = null;
                try { child = node.getChild(i); } catch (Exception ignored) {}
                if (child != null) {
                    collectText(child, depth + 1, budget, sb);
                    try { child.recycle(); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onInterrupt() {}
}
