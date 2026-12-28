package com.aditya.stilllauncher;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.ProgressBar;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Focus screen (Regain-style): timer presets, Pomodoro, stopwatch,
 * Strict Mode, distracting-app picker, daily schedule, streak,
 * screen time today, and the Reels/Shorts blocker toggle.
 * Black, text-only, like the rest of Still.
 */
public class FocusActivity extends Activity {

    private LinearLayout root;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView countdownView;
    private TextView guardianView;
    // "Grant all" walkthrough: queue of missing permission ids
    private final java.util.List<String> grantQueue = new ArrayList<>();
    private boolean grantWalkActive = false;
    private TextView statusView;
    private TextView protectionView;
    private boolean protectionAskShown = false;
    private ProgressBar progressView;
    private View breathingView;
    private ObjectAnimator breathingAnim;

    // Choices for a new session
    private int chosenMinutes = 25;
    private String chosenMode = "timer"; // timer|pomodoro|stopwatch
    private boolean chosenStrict = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (Focus.checkProtectionExpiry(FocusActivity.this)) {
                rebuild();
            } else if (protectionView != null
                    && Focus.protectionLocked(FocusActivity.this)) {
                protectionView.setText(Focus.protectionText(FocusActivity.this)
                        + " — reels/adult block ON, settings frozen. "
                        + "No way to turn off early.");
            }
            if (Focus.checkPhaseEnd(FocusActivity.this)) {
                rebuild();
            } else if (countdownView != null && Focus.isActive(FocusActivity.this)) {
                long ms = Focus.mode(FocusActivity.this).equals("stopwatch")
                        ? Focus.stopwatchMs(FocusActivity.this)
                        : Focus.remainingMs(FocusActivity.this);
                countdownView.setText(Focus.formatClock(ms));
                if (statusView != null) statusView.setText(Focus.statusText(FocusActivity.this));
                if (progressView != null) {
                    progressView.setProgress(
                            Math.round(Focus.phaseProgress(FocusActivity.this) * 1000));
                }
                if (guardianView != null) {
                    String banner = Permissions.guardianBanner(FocusActivity.this);
                    guardianView.setText(banner);
                    guardianView.setVisibility(
                            banner.isEmpty() ? View.GONE : View.VISIBLE);
                }
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.rgb(10, 18, 32), Color.rgb(8, 26, 24),
                        Color.BLACK});
        scroll.setBackground(bg);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(32), dp(56), dp(32), dp(32));
        scroll.addView(root);
        setContentView(scroll);
        rebuild();
    }

    @Override protected void onResume() {
        super.onResume();
        // Back in Still: the grant window's job is done. Closing it
        // here means it cannot be reused to browse Settings freely;
        // the grant walk reopens it only for the next MISSING perm.
        if (!grantWalkActive) Focus.closeSettingsWindow(this);
        hideSystemBars();
        Permissions.guardianBanner(this);
        rebuild();
        if (!protectionAskShown && !Focus.isActive(this)
                && Focus.protectionAskDue(this)) {
            protectionAskShown = true;
            Focus.clearProtectionAsk(this);
            ProtectionDialog.askDuration(this, true, this::rebuild);
        }
        handler.post(tick);
        if (grantWalkActive) {
            // Returned from a Settings screen: open the next missing one.
            handler.postDelayed(this::nextGrantStep, 600);
        }
    }

    /** Grant-all walkthrough: open each missing permission in turn. */
    private void startGrantWalk(java.util.List<String> ids) {
        grantQueue.clear();
        grantQueue.addAll(ids);
        grantWalkActive = true;
        Focus.prefs(this).edit().putBoolean("perm_setup_done", true).apply();
        nextGrantStep();
    }

    private void nextGrantStep() {
        while (!grantQueue.isEmpty()) {
            String id = grantQueue.remove(0);
            if (!Permissions.isGranted(this, id)) {
                Toast.makeText(this, "Grant: " + Permissions.label(id),
                        Toast.LENGTH_LONG).show();
                Permissions.openSettings(this, id);
                return;
            }
        }
        grantWalkActive = false;
        rebuild();
        java.util.List<String> still = Permissions.missing(this);
        Toast.makeText(this, still.isEmpty()
                        ? "All permissions granted. Protection is on."
                        : still.size() + " permission(s) still missing",
                Toast.LENGTH_LONG).show();
    }

    @Override public void onBackPressed() {
        // Auto-locked interface: during a focus phase there is no way
        // back. Break phase (and stopwatch) can leave this screen.
        if (Focus.isActive(this) && Focus.phase(this).equals("focus")
                && !Focus.mode(this).equals("stopwatch")) {
            Toast.makeText(this, "Focus locked · "
                            + Focus.formatClock(Focus.remainingMs(this))
                            + " left. End option break mein milega.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        super.onBackPressed();
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---------- UI building ----------

    private void rebuild() {
        root.removeAllViews();
        countdownView = null;
        guardianView = null;
        statusView = null;
        protectionView = null;
        progressView = null;
        breathingView = null;
        if (breathingAnim != null) { breathingAnim.cancel(); breathingAnim = null; }

        addText("Focus", 40, Color.WHITE, true);
        int streak = Focus.streak(this);
        addText(streak > 0 ? "Streak: " + streak + (streak == 1 ? " day" : " days")
                        : "No streak yet — finish a session today",
                14, Color.rgb(150, 150, 150), false);
        addSpace(20);

        if (Focus.isActive(this)) {
            // Locked: while a session runs, no settings can be changed —
            // no selecting/deselecting distracting apps, no toggles.
            // End the session first (non-strict) to change anything.
            buildActiveSession();
            return;
        }
        buildNewSession();
        buildProtectionSection();
        buildPermissionsSection();

        buildStatsSection();

        addSpace(28);
        addSection("Allowed apps during focus");
        Set<String> allowedSel = Focus.stringSet(this, Focus.K_ALLOWED);
        addText("Home favourites hamesha allowed hain. Inke alawa jo "
                        + "non-distracting apps chahiye, yahan select karo — "
                        + "focus screen par sirf yahi dikhenge. ("
                        + allowedSel.size() + " selected)",
                14, Color.rgb(150, 150, 150), false);
        addLink("Choose allowed apps", v -> { if (!guardProtection()) showAllowedPicker(); });

        addSpace(28);
        addSection("Distracting apps");
        Set<String> distracting = Focus.stringSet(this, Focus.K_DISTRACTING);
        addText(distracting.isEmpty()
                        ? "None chosen. In Strict Mode these cannot open."
                        : distracting.size() + " app(s) blocked in Strict Mode.",
                14, Color.rgb(150, 150, 150), false);
        addLink("Choose distracting apps", v -> { if (!guardProtection()) showDistractingPicker(); });

        addSpace(24);
        addSection("Daily schedule");
        addText(Focus.scheduleText(this), 14, Color.rgb(150, 150, 150), false);
        addLink("Set schedule", v -> { if (!guardProtection()) showSchedulePicker(); });
        if (Focus.prefs(this).getBoolean(Focus.K_SCHED_ON, false)) {
            addLink("Cancel schedule", v -> { if (!guardProtection()) { Focus.cancelSchedule(this); rebuild(); } });
        }

        addSpace(24);
        addSection("Screen time today");
        if (Focus.hasUsageAccess(this)) {
            addText(Focus.formatDuration(Focus.totalScreenMsToday(this)),
                    20, Color.WHITE, false);
            addTopApps();
        } else {
            addText("Grant usage access to see screen time and use daily limits.",
                    14, Color.rgb(150, 150, 150), false);
            addLink("Grant usage access", v -> openUsageAccessSettings());
        }

        addSpace(24);
        addSection("Admin protection");
        boolean admin = isAdminActive();
        addText(admin
                        ? "On. Still cannot be uninstalled until you turn this off "
                                + "in Settings, so Strict focus cannot be escaped "
                                + "by uninstalling."
                        : "Optional. If granted, Android prevents uninstalling "
                                + "Still until admin is turned off in Settings — "
                                + "Strict focus cannot be escaped by uninstalling.",
                14, Color.rgb(150, 150, 150), false);
        if (!admin) {
            addLink("Enable admin protection", v -> requestAdmin());
        }

        addSpace(24);
        addSection("Content blocker");
        boolean reels = Focus.reelsBlockOn(this);
        boolean adult = Focus.adultBlockOn(this);
        addText("Needs Still's accessibility service enabled. Works in "
                        + "ANY app, during focus and off focus: short-video "
                        + "players (YouTube Shorts, Instagram/Facebook Reels, "
                        + "Snapchat Spotlight, TikTok/Moj/Josh/Chingari/"
                        + "ShareChat apps), and adult content in browsers, "
                        + "in-app webviews and other apps. During Strict "
                        + "focus, distracting/social apps are also sent "
                        + "home however they were opened.",
                14, Color.rgb(150, 150, 150), false);
        // v1.9: no off toggle. Blockers are always on; tapping asks
        // how many hours/days to strictly lock them. Turning off is
        // only possible in the expiry dialog after a lock ends.
        boolean protLocked = Focus.protectionLocked(this);
        String state = Focus.blockersOff(this)
                ? "Off · tap to turn on & lock"
                : protLocked
                        ? "Always on 🔒 locked until "
                                + Focus.protectionUntilText(this)
                        : "Always on · tap to lock for hours/days";
        addLink("Short videos (all apps) blocker: " + state, v -> {
            if (guardProtection()) return;
            ProtectionDialog.askDuration(this, false, this::rebuild);
        });
        addLink("Block adult content (all apps): " + state, v -> {
            if (guardProtection()) return;
            ProtectionDialog.askDuration(this, false, this::rebuild);
        });
        // v2.1: once the blocker is on there is no button into
        // Accessibility settings at all — just locked status text.
        // The button exists only to grant it when it is missing.
        if (Permissions.isAccessibilityEnabled(this)) {
            addText("Accessibility blocker: On 🔒", 19,
                    Color.rgb(170, 220, 200), false);
            // v2.2: PiP/floating windows and split screen with
            // social/video apps are bounced Home by the blocker.
            // Other apps' overlay/PiP permission cannot be revoked
            // by Still; detection + Home is the enforcement.
            addText("Floating video (PiP/overlay) + split screen: "
                    + "blocked 🔒", 15, Color.rgb(150, 150, 150), false);
        } else {
            addLink("Open Accessibility settings", v -> {
                if (Permissions.isAccessibilityEnabled(this)) { rebuild(); return; }
                Focus.openSettingsWindow(this);
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                catch (Exception e) {
                    Focus.closeSettingsWindow(this);
                    Toast.makeText(this, "Could not open settings", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    /** True (with toast) when Protection Lock freezes settings. */
    private boolean guardProtection() {
        if (!Focus.protectionLocked(this)) return false;
        Toast.makeText(this, Focus.protectionText(this)
                        + " — settings cannot change until it ends",
                Toast.LENGTH_LONG).show();
        return true;
    }

    /**
     * Protection Lock (Regain-style): pick 1/3/6/12/24h or custom.
     * Reels block + adult block forced ON, strict settings frozen,
     * no early off from any UI. On expiry the user is asked again.
     */
    private void buildProtectionSection() {
        addSpace(28);
        addSection("Lock protection");
        if (Focus.protectionLocked(this)) {
            protectionView = addText(Focus.protectionText(this)
                            + " — reels/adult block ON, settings frozen. "
                            + "No way to turn off early.",
                    17, Color.rgb(255, 190, 150), false);
            addText("Distracting apps, block list, daily limits, hide, "
                            + "allowed apps and blocker toggles cannot "
                            + "change until the time ends. You will be "
                            + "asked to set it again after that.",
                    14, Color.rgb(150, 150, 150), false);
        } else {
            addText("Strictly lock Reels block + adult content block + "
                            + "all strict settings for a set time. During "
                            + "that time nobody can turn them off or "
                            + "change them — like Regain. Up to 7 days; "
                            + "when time is over, Still asks again.",
                    14, Color.rgb(150, 150, 150), false);
            addLink("Lock protection…", v ->
                    ProtectionDialog.askDuration(this, false, this::rebuild));
        }
    }

    /**
     * Permission Guardian: every permission Still uses, Granted/Missing,
     * tap a row to open its Settings screen, or Grant all to walk through
     * the missing ones one by one. Android always lets the user revoke
     * these in Settings — Still cannot hide or lock the toggles — so if a
     * granted permission is removed, home shows a warning banner and a
     * notification until it is granted again.
     */
    private void buildPermissionsSection() {
        addSpace(28);
        addSection("Permissions");
        String banner = Permissions.guardianBanner(this);
        if (!banner.isEmpty()) {
            TextView warn = addText(banner, 15, Color.rgb(255, 170, 120), false);
            warn.setPadding(0, dp(8), 0, dp(8));
        }
        java.util.List<String> missing = Permissions.missing(this);
        addText(missing.isEmpty()
                        ? "All granted. Protection is fully on."
                        : missing.size() + " missing. Strict focus needs the "
                                + "Accessibility blocker + Device Admin.",
                14, Color.rgb(150, 150, 150), false);
        for (String id : Permissions.ALL) {
            final String permId = id;
            boolean granted = Permissions.isGranted(this, id);
            TextView row = addText(
                    (granted ? "✓ " : "✗ ") + Permissions.label(id)
                            + (granted ? " · Granted 🔒" : " · Missing"),
                    17, granted ? Color.rgb(170, 220, 200)
                            : Color.rgb(255, 190, 150), false);
            row.setPadding(0, dp(7), 0, dp(2));
            // v2.1: granted rows are plain locked text, not tappable —
            // no path from here into Settings to revoke anything.
            if (!granted) {
                row.setOnClickListener(v -> {
                    Focus.prefs(this).edit()
                            .putBoolean("perm_setup_done", true).apply();
                    Permissions.openSettings(this, permId);
                });
            }
            addText(Permissions.why(id), 12, Color.rgb(120, 120, 120), false);
        }
        if (!missing.isEmpty()) {
            addLink("Grant all (" + missing.size() + ")", v -> startGrantWalk(
                    new ArrayList<>(Permissions.missing(this))));
        }
        addText("Note: Android always lets you turn these off in Settings; "
                        + "no app can hide or lock them. If one is removed "
                        + "after being granted, Still warns on the home "
                        + "screen and by notification until it is back.",
                12, Color.rgb(120, 120, 120), false);
    }

    private void buildActiveSession() {
        boolean strict = Focus.isStrict(this);
        boolean breakPhase = Focus.phase(this).equals("break");
        statusView = addText(Focus.statusText(this), 15,
                Color.rgb(150, 190, 180), false);
        statusView.setGravity(Gravity.CENTER);
        guardianView = addText(Permissions.guardianBanner(this), 15,
                Color.rgb(255, 170, 120), false);
        guardianView.setGravity(Gravity.CENTER);
        guardianView.setVisibility(guardianView.getText().length() == 0
                ? View.GONE : View.VISIBLE);

        // Breathing circle: slow scale + fade, calm focal point.
        breathingView = new View(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColors(new int[]{Color.rgb(46, 110, 100),
                Color.rgb(16, 40, 52)});
        circle.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        circle.setGradientRadius(dp(90));
        breathingView.setBackground(circle);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(150), dp(150));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(8);
        root.addView(breathingView, lp);
        breathingAnim = ObjectAnimator.ofFloat(breathingView, "scaleX", 0.82f, 1f);
        breathingAnim.setDuration(4000);
        breathingAnim.setRepeatMode(ValueAnimator.REVERSE);
        breathingAnim.setRepeatCount(ValueAnimator.INFINITE);
        breathingAnim.start();
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(
                breathingView, "scaleY", 0.82f, 1f);
        scaleY.setDuration(4000);
        scaleY.setRepeatMode(ValueAnimator.REVERSE);
        scaleY.setRepeatCount(ValueAnimator.INFINITE);
        scaleY.start();
        ObjectAnimator fade = ObjectAnimator.ofFloat(
                breathingView, "alpha", 0.55f, 0.95f);
        fade.setDuration(4000);
        fade.setRepeatMode(ValueAnimator.REVERSE);
        fade.setRepeatCount(ValueAnimator.INFINITE);
        fade.start();
        addText(breakPhase ? "breathe out · rest" : "breathe in · focus",
                13, Color.rgb(120, 160, 150), false).setGravity(Gravity.CENTER);

        long ms = Focus.mode(this).equals("stopwatch")
                ? Focus.stopwatchMs(this) : Focus.remainingMs(this);
        countdownView = addText(Focus.formatClock(ms), 84, Color.WHITE, true);
        countdownView.setGravity(Gravity.CENTER);

        progressView = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressView.setMax(1000);
        progressView.setProgress(Math.round(Focus.phaseProgress(this) * 1000));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        plp.topMargin = dp(10);
        plp.bottomMargin = dp(18);
        root.addView(progressView, plp);

        String mode = Focus.mode(this);
        if (mode.equals("pomodoro") && breakPhase) {
            // The ONLY place a Pomodoro session can be ended: the break.
            addText("Break. Focus khatm karna hai to yahin se end karo — "
                            + "focus phase mein end option nahi milega.",
                    14, Color.rgb(150, 190, 180), false)
                    .setGravity(Gravity.CENTER);
            addLink("End session", v -> { Focus.endEarly(this); rebuild(); });
            if (!strict) {
                if (Focus.isPaused(this)) {
                    addLink("Resume", v -> { Focus.resume(this); rebuild(); });
                } else {
                    addLink("Pause", v -> { Focus.pause(this); rebuild(); });
                }
            }
        } else if (mode.equals("pomodoro")) {
            // Focus phase: no pause, no end — strict or not.
            addText("Locked. Focus ke beech mein pause/end nahi hoga. "
                            + "Break aane par hi end kar sakte ho.",
                    14, Color.rgb(150, 150, 150), false)
                    .setGravity(Gravity.CENTER);
        } else if (strict) {
            addText("Locked. This session cannot be paused, ended "
                            + "or changed. Distracting, social and "
                            + "adult content stay blocked however "
                            + "they are opened.",
                    14, Color.rgb(150, 150, 150), false)
                    .setGravity(Gravity.CENTER);
        } else {
            if (Focus.isPaused(this)) {
                addLink("Resume", v -> { Focus.resume(this); rebuild(); });
            } else {
                addLink("Pause", v -> { Focus.pause(this); rebuild(); });
            }
            addLink("End session", v -> confirmEnd());
            addText("Settings are locked while a session runs. "
                            + "End it to change distracting apps or toggles.",
                    13, Color.rgb(130, 130, 130), false);
        }

        addAllowedApps();
    }

    /** Distraction-less apps (home favourites) usable during focus. */
    private void addAllowedApps() {
        addSpace(26);
        addSection("Allowed apps");
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.Map<String, ResolveInfo> byKey = new java.util.HashMap<>();
        for (ResolveInfo info : pm.queryIntentActivities(intent, 0)) {
            byKey.put(info.activityInfo.packageName + "/" + info.activityInfo.name,
                    info);
        }
        Set<String> allowedPkgs = Focus.allowedPackages(this);
        boolean any = false;
        for (Map.Entry<String, ResolveInfo> entry : byKey.entrySet()) {
            ResolveInfo info = entry.getValue();
            if (!allowedPkgs.contains(info.activityInfo.packageName)) continue;
            any = true;
            final String pkg = info.activityInfo.packageName;
            final String cls = info.activityInfo.name;
            final String label = info.loadLabel(pm).toString();
            TextView tv = addText(label, 22, Color.rgb(220, 240, 235), false);
            tv.setPadding(0, dp(10), 0, dp(10));
            tv.setOnClickListener(v -> {
                String reason = Focus.launchBlockReason(this, pkg, true);
                if (reason != null) {
                    Toast.makeText(this, reason, Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    Intent launch = new Intent(Intent.ACTION_MAIN);
                    launch.addCategory(Intent.CATEGORY_LAUNCHER);
                    launch.setComponent(new ComponentName(pkg, cls));
                    launch.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    startActivity(launch);
                } catch (Exception e) {
                    Toast.makeText(this, "Could not open " + label,
                            Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (!any) {
            addText("Your home favourites and selected allowed apps "
                            + "will appear here.",
                    14, Color.rgb(150, 150, 150), false);
        }
    }

    private void confirmEnd() {
        new AlertDialog.Builder(this,
                android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("End session?")
                .setMessage("Abhi tak ka focus time record ho jayega.")
                .setPositiveButton("End", (d, w) -> {
                    Focus.endEarly(this); rebuild();
                })
                .setNegativeButton("Continue focus", null)
                .show();
    }

    private void buildNewSession() {
        addSection("Mode");
        addLink(choice("Timer", chosenMode.equals("timer")),
                v -> { chosenMode = "timer"; rebuild(); });
        addLink(choice("Pomodoro · 25 focus / 5 break", chosenMode.equals("pomodoro")),
                v -> { chosenMode = "pomodoro"; rebuild(); });
        addLink(choice("Stopwatch", chosenMode.equals("stopwatch")),
                v -> { chosenMode = "stopwatch"; rebuild(); });

        if (chosenMode.equals("timer")) {
            addSpace(16);
            addSection("Duration");
            int[] presets = {25, 45, 60, 90};
            for (int m : presets) {
                final int minutes = m;
                addLink(choice(m + " minutes", chosenMinutes == m),
                        v -> { chosenMinutes = minutes; rebuild(); });
            }
        }

        addSpace(16);
        addSection("Strict Mode");
        addText("No early end. Distracting + blocked apps cannot open "
                        + "(home apps still work). Timer max 90 min; "
                        + "Pomodoro auto-ends after 4 cycles.",
                14, Color.rgb(150, 150, 150), false);
        boolean strictAllowed = !chosenMode.equals("stopwatch");
        addLink("Strict: " + (chosenStrict && strictAllowed ? "On" : "Off"), v -> {
            if (!strictAllowed) {
                Toast.makeText(this, "Strict Mode needs Timer or Pomodoro",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            chosenStrict = !chosenStrict;
            rebuild();
        });

        addSpace(24);
        TextView start = addText("Start focus", 26, Color.WHITE, false);
        start.setOnClickListener(v -> {
            boolean strict = chosenStrict && !chosenMode.equals("stopwatch");
            if (strict) {
                java.util.List<String> need = Permissions.strictMissing(this);
                if (!need.isEmpty()) {
                    StringBuilder names = new StringBuilder();
                    for (String id : need) {
                        if (names.length() > 0) names.append(" and ");
                        names.append(Permissions.label(id));
                    }
                    new AlertDialog.Builder(this,
                            android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Strict focus needs protection")
                            .setMessage("Grant " + names + " first, otherwise "
                                    + "Strict focus cannot block apps or stop "
                                    + "uninstalling. Non-strict focus works "
                                    + "without them.")
                            .setPositiveButton("Grant now",
                                    (d, w) -> startGrantWalk(need))
                            .setNegativeButton("Cancel", null)
                            .show();
                    return;
                }
            }
            if (chosenMode.equals("timer")) {
                Focus.startTimer(this, chosenMinutes, chosenStrict);
            } else if (chosenMode.equals("pomodoro")) {
                Focus.startPomodoro(this, chosenStrict);
            } else {
                Focus.startStopwatch(this);
            }
            rebuild();
        });
    }

    private String choice(String label, boolean selected) {
        return (selected ? "● " : "○ ") + label;
    }

    private void addTopApps() {
        Map<String, Long> usage = Focus.usageMapToday(this);
        List<Map.Entry<String, Long>> entries = new ArrayList<>(usage.entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        PackageManager pm = getPackageManager();
        int shown = 0;
        for (Map.Entry<String, Long> e : entries) {
            if (shown >= 5 || e.getValue() < 60_000) break;
            String label = e.getKey();
            try {
                label = pm.getApplicationLabel(
                        pm.getApplicationInfo(e.getKey(), 0)).toString();
            } catch (Exception ignored) {}
            addText(label + "  ·  " + Focus.formatDuration(e.getValue()),
                    15, Color.rgb(190, 190, 190), false);
            shown++;
        }
    }

    // ---------- pickers ----------

    /** Focus record: today, last 7 days total, per-day text bars. */
    private void buildStatsSection() {
        addSpace(28);
        addSection("Focus record");
        int today = Focus.focusMinutesToday(this);
        int week = Focus.focusMinutesWeek(this);
        addText("Aaj (today): " + Focus.formatDuration(today * 60000L)
                        + "   ·   Pichhle 7 din (week): "
                        + Focus.formatDuration(week * 60000L),
                17, Color.rgb(220, 240, 235), false);
        int[] days = Focus.last7DaysMinutes(this);
        int max = 1;
        for (int m : days) max = Math.max(max, m);
        java.text.SimpleDateFormat dayFmt =
                new java.text.SimpleDateFormat("EEE", Locale.US);
        for (int i = 0; i < 7; i++) {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.add(java.util.Calendar.DAY_OF_YEAR, -(6 - i));
            StringBuilder bar = new StringBuilder();
            int blocks = Math.round(16f * days[i] / max);
            for (int b = 0; b < blocks; b++) bar.append('█');
            if (days[i] == 0) bar.append('·');
            addText(dayFmt.format(cal.getTime())
                            + (i == 6 ? " (aaj)" : "") + "  " + bar
                            + "  " + Focus.formatDuration(days[i] * 60000L),
                    14, i == 6 ? Color.WHITE : Color.rgb(160, 160, 160), false);
        }
    }

    private void showAllowedPicker() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
        Set<String> distracting = Focus.stringSet(this, Focus.K_DISTRACTING);
        Set<String> blocked = Focus.stringSet(this, Focus.K_BLOCKED);
        final List<String> labels = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (ResolveInfo info : resolved) {
            String pkg = info.activityInfo.packageName;
            // Only non-distracted apps can be allowed.
            if (pkg.equals(getPackageName()) || !seen.add(pkg)
                    || distracting.contains(pkg) || blocked.contains(pkg)
                    || Focus.DEFAULT_DISTRACTING.contains(pkg)) continue;
            labels.add(info.loadLabel(pm).toString());
            pkgs.add(pkg);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) order.add(i);
        Collections.sort(order, (a, b) -> labels.get(a).compareToIgnoreCase(labels.get(b)));
        final String[] labelArr = new String[labels.size()];
        final String[] pkgArr = new String[pkgs.size()];
        for (int i = 0; i < order.size(); i++) {
            labelArr[i] = labels.get(order.get(i));
            pkgArr[i] = pkgs.get(order.get(i));
        }
        final Set<String> chosen = Focus.stringSet(this, Focus.K_ALLOWED);
        boolean[] checked = new boolean[pkgArr.length];
        for (int i = 0; i < pkgArr.length; i++) checked[i] = chosen.contains(pkgArr[i]);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Allowed during focus")
                .setMultiChoiceItems(labelArr, checked, (d, which, isChecked) -> {
                    if (isChecked) chosen.add(pkgArr[which]);
                    else chosen.remove(pkgArr[which]);
                })
                .setPositiveButton("Save", (d, w) -> {
                    Focus.saveSet(this, Focus.K_ALLOWED, chosen);
                    rebuild();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showDistractingPicker() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
        final List<String> labels = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (ResolveInfo info : resolved) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            labels.add(info.loadLabel(pm).toString());
            pkgs.add(pkg);
        }
        // Sort by label, keeping pkgs aligned.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) order.add(i);
        Collections.sort(order, (a, b) -> labels.get(a).compareToIgnoreCase(labels.get(b)));
        final String[] labelArr = new String[labels.size()];
        final String[] pkgArr = new String[pkgs.size()];
        for (int i = 0; i < order.size(); i++) {
            labelArr[i] = labels.get(order.get(i));
            pkgArr[i] = pkgs.get(order.get(i));
        }
        final Set<String> chosen = Focus.stringSet(this, Focus.K_DISTRACTING);
        boolean[] checked = new boolean[pkgArr.length];
        for (int i = 0; i < pkgArr.length; i++) checked[i] = chosen.contains(pkgArr[i]);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Distracting apps")
                .setMultiChoiceItems(labelArr, checked, (d, which, isChecked) -> {
                    if (isChecked) chosen.add(pkgArr[which]);
                    else chosen.remove(pkgArr[which]);
                })
                .setPositiveButton("Save", (d, w) -> {
                    Focus.saveSet(this, Focus.K_DISTRACTING, chosen);
                    rebuild();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSchedulePicker() {
        SharedPreferences p = Focus.prefs(this);
        int hour = p.getInt(Focus.K_SCHED_HOUR, 9);
        int minute = p.getInt(Focus.K_SCHED_MIN, 0);
        new TimePickerDialog(this, (view, h, m) -> {
            final int[] durations = {25, 45, 60, 90};
            String[] labels = {"25 minutes", "45 minutes", "60 minutes", "90 minutes"};
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Focus duration")
                    .setItems(labels, (d, which) -> {
                        Focus.setSchedule(this, h, m, durations[which]);
                        Toast.makeText(this, String.format(Locale.US,
                                "Daily focus reminder at %02d:%02d", h, m),
                                Toast.LENGTH_SHORT).show();
                        rebuild();
                    })
                    .show();
        }, hour, minute, false).show();
    }

    private ComponentName adminComponent() {
        return new ComponentName(this, StillAdminReceiver.class);
    }

    private boolean isAdminActive() {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager)
                    getSystemService(Context.DEVICE_POLICY_SERVICE);
            return dpm != null && dpm.isAdminActive(adminComponent());
        } catch (Exception e) {
            return false;
        }
    }

    private void requestAdmin() {
        if (isAdminActive()) {
            Toast.makeText(this, "Admin protection: On 🔒", Toast.LENGTH_SHORT).show();
            return;
        }
        Focus.openSettingsWindow(this);
        try {
            Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent());
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Prevents uninstalling Still during Strict focus. "
                            + "Turn off anytime in Settings > Security > Device admin apps.");
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open admin settings",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void openUsageAccessSettings() {
        if (Focus.hasUsageAccess(this)) { rebuild(); return; }
        Focus.openSettingsWindow(this);
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Could not open usage access settings",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- small view helpers ----------

    private TextView addText(String text, int sizeSp, int color, boolean thin) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(sizeSp);
        tv.setTypeface(Typeface.create(
                thin ? "sans-serif-thin" : "sans-serif-light", Typeface.NORMAL));
        tv.setPadding(0, dp(4), 0, dp(4));
        root.addView(tv);
        return tv;
    }

    private void addSection(String text) {
        TextView tv = addText(text.toUpperCase(Locale.US), 12, Color.rgb(110, 110, 110), false);
        tv.setLetterSpacing(0.15f);
    }

    private void addLink(String text, View.OnClickListener listener) {
        TextView tv = addText(text, 19, Color.rgb(225, 225, 225), false);
        tv.setPadding(0, dp(9), 0, dp(9));
        tv.setOnClickListener(listener);
    }

    private void addSpace(int dpValue) {
        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(dpValue)));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
