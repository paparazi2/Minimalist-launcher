package com.aditya.stilllauncher;

import android.app.AlarmManager;
import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Regain-style focus features for Still: focus timer / Pomodoro / stopwatch,
 * Strict Mode (distracting + blocked apps cannot launch, no early end),
 * daily app limits + screen time (UsageStats, needs usage access),
 * streaks, and a daily focus schedule reminder.
 *
 * All state lives in the "still" SharedPreferences so the launcher, the
 * Focus screen and alarm receivers share one source of truth.
 */
public final class Focus {

    public static final String PREFS = "still";

    // Session state
    public static final String K_MODE = "focus_mode";            // timer|pomodoro|stopwatch|""
    public static final String K_PHASE = "focus_phase";          // focus|break
    public static final String K_END_AT = "focus_end_at";        // epoch ms, 0 when paused/none
    public static final String K_REMAINING = "focus_remaining";  // ms left when paused
    public static final String K_STRICT = "focus_strict";
    public static final String K_CYCLES = "focus_cycles";        // completed pomodoro focus phases
    public static final String K_SW_START = "focus_sw_start";    // stopwatch start epoch (0 paused)
    public static final String K_SW_ACCUM = "focus_sw_accum";    // stopwatch accumulated ms

    // Sets / limits / streak / schedule / reels
    public static final String K_DISTRACTING = "distracting";
    public static final String K_BLOCKED = "blocked";
    public static final String K_STREAK = "focus_streak";
    public static final String K_LAST_DAY = "focus_last_day";
    public static final String K_SCHED_ON = "focus_sched_on";
    public static final String K_SCHED_HOUR = "focus_sched_hour";
    public static final String K_SCHED_MIN = "focus_sched_min";
    public static final String K_SCHED_DUR = "focus_sched_dur";
    public static final String K_REELS = "reels_blocker_on";
    public static final String K_ADULT = "adult_blocker_on"; // default ON
    public static final String K_PHASE_TOTAL = "focus_phase_total"; // ms, for progress
    public static final String K_HISTORY = "focus_history"; // "yyyy-MM-dd:minutes;..."
    public static final String K_ALLOWED = "allowed_apps"; // extra non-distracting apps in focus
    // Protection Lock (Regain-style): reels/adult/strict settings frozen
    // for a chosen duration; no UI can cancel it early. End timestamp in
    // prefs, so it survives reboot. Max 7 days per lock, renewable.
    // v1.9: blockers have NO off toggle. They are always on; the only
    // way off is "Turn off blockers" in the expiry dialog after a lock
    // has ended. K_BLOCKERS_OFF records that deliberate choice.
    public static final String K_PROT_END = "protection_lock_end_at";
    public static final String K_PROT_ASK = "protection_lock_ask_again";
    public static final String K_PROT_SNOOZE = "protection_lock_snooze_until";
    public static final int PROTECTION_MAX_HOURS = 168; // 7 days
    public static final String K_BLOCKERS_OFF = "blockers_off_after_expiry";
    // v2.0 Settings Guard: when Still itself opens a Settings screen to
    // GRANT a permission, this timestamp opens a 2-minute window during
    // which the guard stands down. Outside it, the accessibility service
    // bounces Still's accessibility/admin/usage/app-info Settings pages.
    public static final String K_ALLOW_SETTINGS = "allow_settings_until";

    /** Social apps blocked by accessibility during Strict focus even if
     *  the user forgot to mark them distracting (unless favourited). */
    public static final java.util.Set<String> DEFAULT_DISTRACTING =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "com.instagram.android", "com.google.android.youtube",
                    "com.facebook.katana", "com.facebook.lite",
                    "com.snapchat.android", "com.zhiliaoapp.musically",
                    "com.ss.android.ugc.trill", "com.twitter.android",
                    "com.reddit.frontpage"));

    public static final int POMODORO_FOCUS_MIN = 25;
    public static final int POMODORO_BREAK_MIN = 5;
    public static final int POMODORO_MAX_CYCLES = 4; // strict safety cap

    private static final int REQ_SESSION = 9001;
    private static final int REQ_SCHEDULE = 9002;
    private static final int REQ_PROTECTION = 9003;
    private static final String CHANNEL = "still_focus";

    private Focus() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- session state ----------

    public static String mode(Context c) { return prefs(c).getString(K_MODE, ""); }
    public static boolean isActive(Context c) { return !mode(c).isEmpty(); }
    public static boolean isStrict(Context c) { return prefs(c).getBoolean(K_STRICT, false); }
    public static String phase(Context c) { return prefs(c).getString(K_PHASE, "focus"); }
    public static boolean isPaused(Context c) {
        return isActive(c) && prefs(c).getLong(K_END_AT, 0) == 0
                && prefs(c).getLong(K_SW_START, 0) == 0;
    }

    /** Milliseconds left in current timer/pomodoro phase (0 if none/paused handled). */
    public static long remainingMs(Context c) {
        SharedPreferences p = prefs(c);
        long end = p.getLong(K_END_AT, 0);
        if (end > 0) return Math.max(0, end - System.currentTimeMillis());
        return p.getLong(K_REMAINING, 0);
    }

    /** Stopwatch elapsed ms. */
    public static long stopwatchMs(Context c) {
        SharedPreferences p = prefs(c);
        long accum = p.getLong(K_SW_ACCUM, 0);
        long start = p.getLong(K_SW_START, 0);
        if (start > 0) accum += System.currentTimeMillis() - start;
        return accum;
    }

    public static String statusText(Context c) {
        if (!isActive(c)) return "";
        String m = mode(c);
        String label;
        long ms;
        if (m.equals("stopwatch")) {
            label = "Focus";
            ms = stopwatchMs(c);
        } else if (m.equals("pomodoro")) {
            label = phase(c).equals("break") ? "Break" : "Focus";
            ms = remainingMs(c);
        } else {
            label = "Focus";
            ms = remainingMs(c);
        }
        String s = label + "  " + formatClock(ms);
        if (isStrict(c)) s += "  ·  strict";
        if (isPaused(c)) s += "  ·  paused";
        return s;
    }

    public static String formatClock(long ms) {
        long totalSec = ms / 1000;
        long h = totalSec / 3600;
        long min = (totalSec % 3600) / 60;
        long sec = totalSec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, min, sec);
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }

    public static String formatDuration(long ms) {
        long min = ms / 60000;
        if (min < 1) return "<1m";
        if (min < 60) return min + "m";
        if (min < 1440) return (min / 60) + "h " + (min % 60) + "m";
        return (min / 1440) + "d " + ((min % 1440) / 60) + "h";
    }

    // ---------- starting / pausing / ending ----------

    public static void startTimer(Context c, int minutes, boolean strict) {
        long dur = minutes * 60_000L;
        prefs(c).edit()
                .putString(K_MODE, "timer").putString(K_PHASE, "focus")
                .putBoolean(K_STRICT, strict).putInt(K_CYCLES, 0)
                .putLong(K_END_AT, System.currentTimeMillis() + dur)
                .putLong(K_REMAINING, dur).putLong(K_PHASE_TOTAL, dur)
                .putLong(K_SW_START, 0).putLong(K_SW_ACCUM, 0)
                .apply();
        scheduleSessionAlarm(c, dur);
    }

    public static void startPomodoro(Context c, boolean strict) {
        long dur = POMODORO_FOCUS_MIN * 60_000L;
        prefs(c).edit()
                .putString(K_MODE, "pomodoro").putString(K_PHASE, "focus")
                .putBoolean(K_STRICT, strict).putInt(K_CYCLES, 0)
                .putLong(K_END_AT, System.currentTimeMillis() + dur)
                .putLong(K_REMAINING, dur).putLong(K_PHASE_TOTAL, dur)
                .putLong(K_SW_START, 0).putLong(K_SW_ACCUM, 0)
                .apply();
        scheduleSessionAlarm(c, dur);
    }

    public static void startStopwatch(Context c) {
        prefs(c).edit()
                .putString(K_MODE, "stopwatch").putString(K_PHASE, "focus")
                .putBoolean(K_STRICT, false).putInt(K_CYCLES, 0)
                .putLong(K_END_AT, 0).putLong(K_REMAINING, 0)
                .putLong(K_SW_START, System.currentTimeMillis())
                .putLong(K_SW_ACCUM, 0)
                .apply();
        cancelSessionAlarm(c);
    }

    public static void pause(Context c) {
        if (!isActive(c) || isStrict(c) || isPaused(c)) return;
        // Pomodoro focus phase cannot be paused either — wait for break.
        if (mode(c).equals("pomodoro") && phase(c).equals("focus")) return;
        SharedPreferences p = prefs(c);
        if (mode(c).equals("stopwatch")) {
            p.edit().putLong(K_SW_ACCUM, stopwatchMs(c)).putLong(K_SW_START, 0).apply();
        } else {
            p.edit().putLong(K_REMAINING, remainingMs(c)).putLong(K_END_AT, 0).apply();
            cancelSessionAlarm(c);
        }
    }

    public static void resume(Context c) {
        if (!isActive(c) || !isPaused(c)) return;
        SharedPreferences p = prefs(c);
        if (mode(c).equals("stopwatch")) {
            p.edit().putLong(K_SW_START, System.currentTimeMillis()).apply();
        } else {
            long rem = p.getLong(K_REMAINING, 0);
            p.edit().putLong(K_END_AT, System.currentTimeMillis() + rem).apply();
            scheduleSessionAlarm(c, rem);
        }
    }

    /**
     * End session. Pomodoro: only during break (caller enforces; focus
     * phases already logged). Timer non-strict / stopwatch: logs the
     * minutes actually focused. Stopwatch >=25m counts for streak.
     */
    public static void endEarly(Context c) {
        String m = mode(c);
        if (m.equals("stopwatch")) {
            logFocusMinutes(c, Math.round(stopwatchMs(c) / 60000f));
            if (stopwatchMs(c) >= 25 * 60_000L) recordCompletion(c);
        } else if (m.equals("timer") && phase(c).equals("focus")) {
            long total = prefs(c).getLong(K_PHASE_TOTAL, 0);
            long elapsed = Math.max(0, total - remainingMs(c));
            logFocusMinutes(c, Math.round(elapsed / 60000f));
            if (elapsed >= 25 * 60_000L) recordCompletion(c);
        }
        // Pomodoro ended in break: completed focus phases were logged
        // when each phase finished, nothing partial to add.
        clearSession(c);
    }

    /** True when End may be offered: Pomodoro break, stopwatch, non-strict timer. */
    public static boolean canEndNow(Context c) {
        if (!isActive(c)) return false;
        String m = mode(c);
        if (m.equals("pomodoro")) return phase(c).equals("break");
        if (m.equals("stopwatch")) return true;
        return !isStrict(c); // timer
    }

    // ---------- focus history (today / week record) ----------

    public static void logFocusMinutes(Context c, int minutes) {
        if (minutes <= 0) return;
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(new java.util.Date());
        SharedPreferences p = prefs(c);
        String hist = p.getString(K_HISTORY, "");
        // Prune entries older than 60 days while appending.
        Calendar cutoff = Calendar.getInstance();
        cutoff.add(Calendar.DAY_OF_YEAR, -60);
        String cutoffStr = new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(cutoff.getTime());
        StringBuilder sb = new StringBuilder();
        if (!hist.isEmpty()) {
            for (String e : hist.split(";")) {
                if (e.length() >= 10 && e.substring(0, 10).compareTo(cutoffStr) >= 0) {
                    if (sb.length() > 0) sb.append(';');
                    sb.append(e);
                }
            }
        }
        if (sb.length() > 0) sb.append(';');
        sb.append(today).append(':').append(minutes);
        p.edit().putString(K_HISTORY, sb.toString()).apply();
    }

    /** Focus minutes logged on a yyyy-MM-dd date. */
    public static int focusMinutesOn(Context c, String date) {
        String hist = prefs(c).getString(K_HISTORY, "");
        int total = 0;
        if (!hist.isEmpty()) {
            for (String e : hist.split(";")) {
                int colon = e.indexOf(':');
                if (colon > 0 && e.substring(0, colon).equals(date)) {
                    try { total += Integer.parseInt(e.substring(colon + 1)); }
                    catch (NumberFormatException ignored) {}
                }
            }
        }
        return total;
    }

    /** Minutes for each of the last 7 days, oldest first (today last). */
    public static int[] last7DaysMinutes(Context c) {
        int[] out = new int[7];
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (int i = 0; i < 7; i++) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_YEAR, -(6 - i));
            out[i] = focusMinutesOn(c, fmt.format(cal.getTime()));
        }
        return out;
    }

    public static int focusMinutesToday(Context c) {
        return last7DaysMinutes(c)[6];
    }

    /** Total of the last 7 days including today. */
    public static int focusMinutesWeek(Context c) {
        int t = 0;
        for (int m : last7DaysMinutes(c)) t += m;
        return t;
    }

    /** Allowed-in-focus packages: favourites + user-selected, minus
     *  distracting/blocked/default-social. */
    public static Set<String> allowedPackages(Context c) {
        Set<String> out = favouritePackages(c);
        out.addAll(stringSet(c, K_ALLOWED));
        out.removeAll(stringSet(c, K_DISTRACTING));
        out.removeAll(stringSet(c, K_BLOCKED));
        // Favourites stay allowed even if default-social (existing rule),
        // but explicitly distracting/blocked never are.
        return out;
    }

    /** Pleasant chime + vibration at break start / focus resume / finish.
     *  Silent ringer mode: vibration only. */
    public static void chime(Context c, boolean breakStart) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                long[] pattern = breakStart
                        ? new long[]{0, 200, 120, 200}
                        : new long[]{0, 350};
                if (Build.VERSION.SDK_INT >= 26) {
                    v.vibrate(VibrationEffect.createWaveform(pattern, -1));
                } else {
                    v.vibrate(pattern, -1);
                }
            }
        } catch (Exception ignored) {}
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null && am.getRingerMode() == AudioManager.RINGER_MODE_SILENT) {
                return; // respect silent mode: vibration only
            }
            Uri uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (uri != null) {
                Ringtone r = RingtoneManager.getRingtone(c, uri);
                if (r != null) r.play();
            }
        } catch (Exception ignored) {}
    }

    public static void clearSession(Context c) {
        prefs(c).edit()
                .putString(K_MODE, "").putBoolean(K_STRICT, false)
                .putLong(K_END_AT, 0).putLong(K_REMAINING, 0)
                .putLong(K_SW_START, 0).putLong(K_SW_ACCUM, 0)
                .apply();
        cancelSessionAlarm(c);
    }

    /**
     * Called by alarm receiver and by UI tick when a phase time is up.
     * Returns true if a phase transition happened.
     */
    public static boolean checkPhaseEnd(Context c) {
        if (!isActive(c) || mode(c).equals("stopwatch") || isPaused(c)) return false;
        if (remainingMs(c) > 0) return false;
        SharedPreferences p = prefs(c);
        if (mode(c).equals("timer")) {
            logFocusMinutes(c, Math.round(
                    prefs(c).getLong(K_PHASE_TOTAL, 0) / 60000f));
            recordCompletion(c);
            clearSession(c);
            chime(c, true);
            notify(c, "Focus complete", "Session finished. Well done.", 9101);
            return true;
        }
        // Pomodoro
        if (phase(c).equals("focus")) {
            logFocusMinutes(c, POMODORO_FOCUS_MIN);
            recordCompletion(c);
            int cycles = p.getInt(K_CYCLES, 0) + 1;
            if (isStrict(c) && cycles >= POMODORO_MAX_CYCLES) {
                clearSession(c);
                chime(c, true);
                notify(c, "Focus complete",
                        cycles + " Pomodoro cycles done. Strict session ended.", 9102);
                return true;
            }
            long dur = POMODORO_BREAK_MIN * 60_000L;
            p.edit().putString(K_PHASE, "break").putInt(K_CYCLES, cycles)
                    .putLong(K_END_AT, System.currentTimeMillis() + dur)
                    .putLong(K_REMAINING, dur).putLong(K_PHASE_TOTAL, dur).apply();
            scheduleSessionAlarm(c, dur);
            chime(c, true);
            notify(c, "Break time", "25 minutes done. Take a 5 minute break.", 9103);
            return true;
        } else {
            long dur = POMODORO_FOCUS_MIN * 60_000L;
            p.edit().putString(K_PHASE, "focus")
                    .putLong(K_END_AT, System.currentTimeMillis() + dur)
                    .putLong(K_REMAINING, dur).putLong(K_PHASE_TOTAL, dur).apply();
            scheduleSessionAlarm(c, dur);
            chime(c, false);
            notify(c, "Break over", "Back to focus for 25 minutes.", 9104);
            return true;
        }
    }

    /** True while a Strict session is in its focus phase (break = free). */
    public static boolean isStrictFocusPhase(Context c) {
        return isActive(c) && isStrict(c) && phase(c).equals("focus");
    }

    /** True only if user turned blockers off in the expiry dialog. */
    public static boolean blockersOff(Context c) {
        return !protectionLocked(c)
                && prefs(c).getBoolean(K_BLOCKERS_OFF, false);
    }

    /** Only called from the expiry dialog, after a lock has ended. */
    public static void turnOffBlockersAfterExpiry(Context c) {
        if (protectionLocked(c)) return;
        prefs(c).edit().putBoolean(K_BLOCKERS_OFF, true)
                .putBoolean(K_REELS, false).putBoolean(K_ADULT, false)
                .apply();
    }

    public static boolean adultBlockOn(Context c) {
        // v1.9: always on; no off toggle exists in the UI.
        return !blockersOff(c);
    }

    public static boolean reelsBlockOn(Context c) {
        return !blockersOff(c);
    }

    /** "28 Dec, 11:35 AM" style end time of the current lock. */
    public static String protectionUntilText(Context c) {
        long end = prefs(c).getLong(K_PROT_END, 0);
        if (end <= 0) return "";
        return new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                .format(new java.util.Date(end));
    }

    /** Still is opening Settings to grant something: guard off 2 min. */
    public static void openSettingsWindow(Context c) {
        prefs(c).edit().putLong(K_ALLOW_SETTINGS,
                System.currentTimeMillis() + 2 * 60_000L).apply();
    }

    /** Close the grant window (e.g. back in Still after granting). */
    public static void closeSettingsWindow(Context c) {
        prefs(c).edit().remove(K_ALLOW_SETTINGS).apply();
    }

    public static boolean settingsWindowOpen(Context c) {
        return prefs(c).getLong(K_ALLOW_SETTINGS, 0) > System.currentTimeMillis();
    }

    // ---------- Protection Lock ----------

    public static boolean protectionLocked(Context c) {
        return prefs(c).getLong(K_PROT_END, 0) > System.currentTimeMillis();
    }

    public static long protectionRemainingMs(Context c) {
        return Math.max(0, prefs(c).getLong(K_PROT_END, 0)
                - System.currentTimeMillis());
    }

    public static String protectionText(Context c) {
        return "Protection locked · " + formatDuration(protectionRemainingMs(c))
                + " left";
    }

    /** Start a lock. Hours clamped to 1..168 (7 days). No early cancel. */
    public static void startProtectionLock(Context c, int hours) {
        int h = Math.max(1, Math.min(PROTECTION_MAX_HOURS, hours));
        long dur = h * 3600_000L;
        prefs(c).edit()
                .putLong(K_PROT_END, System.currentTimeMillis() + dur)
                .putBoolean(K_PROT_ASK, false)
                .putLong(K_PROT_SNOOZE, 0)
                // Force the toggles on too, so state stays consistent
                // after the lock ends.
                .putBoolean(K_REELS, true).putBoolean(K_ADULT, true)
                .putBoolean(K_BLOCKERS_OFF, false)
                .apply();
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                Intent i = new Intent(c, FocusReceiver.class);
                i.setAction("com.aditya.stilllauncher.PROTECTION_END");
                PendingIntent pi = PendingIntent.getBroadcast(c, REQ_PROTECTION, i,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE);
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + dur, pi);
            }
        } catch (Exception ignored) {}
    }

    /**
     * If a lock just expired, clear it, notify, and flag that the user
     * should be asked to set a new one. Returns true on expiry.
     */
    public static boolean checkProtectionExpiry(Context c) {
        SharedPreferences p = prefs(c);
        long end = p.getLong(K_PROT_END, 0);
        if (end == 0 || end > System.currentTimeMillis()) return false;
        p.edit().putLong(K_PROT_END, 0).putBoolean(K_PROT_ASK, true).apply();
        notify(c, "Protection time over",
                "Reels/adult blocking lock ended. Tap to set it again.", 9202);
        return true;
    }

    /** True when the "set protection again?" dialog should be shown. */
    public static boolean protectionAskDue(Context c) {
        checkProtectionExpiry(c);
        SharedPreferences p = prefs(c);
        return p.getBoolean(K_PROT_ASK, false)
                && p.getLong(K_PROT_SNOOZE, 0) <= System.currentTimeMillis()
                && !protectionLocked(c);
    }

    /** User said "Not now": ask again after a day. */
    public static void snoozeProtectionAsk(Context c) {
        prefs(c).edit()
                .putLong(K_PROT_SNOOZE, System.currentTimeMillis() + 24 * 3600_000L)
                .apply();
    }

    public static void clearProtectionAsk(Context c) {
        prefs(c).edit().putBoolean(K_PROT_ASK, false).apply();
    }

    /** Package names of the (max 4) home favourites, which stay allowed. */
    public static Set<String> favouritePackages(Context c) {
        Set<String> out = new HashSet<>();
        for (String key : stringSet(c, "favourites")) {
            int slash = key.indexOf('/');
            out.add(slash > 0 ? key.substring(0, slash) : key);
        }
        return out;
    }

    /** 0..1 progress through current phase (stopwatch: 0). */
    public static float phaseProgress(Context c) {
        long total = prefs(c).getLong(K_PHASE_TOTAL, 0);
        if (total <= 0 || mode(c).equals("stopwatch")) return 0f;
        float done = 1f - (float) remainingMs(c) / (float) total;
        return Math.max(0f, Math.min(1f, done));
    }

    // ---------- alarms ----------

    private static PendingIntent sessionPendingIntent(Context c) {
        Intent i = new Intent(c, FocusReceiver.class);
        i.setAction("com.aditya.stilllauncher.FOCUS_SESSION");
        return PendingIntent.getBroadcast(c, REQ_SESSION, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent schedulePendingIntent(Context c) {
        Intent i = new Intent(c, FocusReceiver.class);
        i.setAction("com.aditya.stilllauncher.FOCUS_SCHEDULE");
        return PendingIntent.getBroadcast(c, REQ_SCHEDULE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleSessionAlarm(Context c, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + delayMs, sessionPendingIntent(c));
            }
        } catch (Exception ignored) {}
    }

    private static void cancelSessionAlarm(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(sessionPendingIntent(c));
        } catch (Exception ignored) {}
    }

    // ---------- daily schedule ----------

    public static void setSchedule(Context c, int hour, int minute, int durationMin) {
        prefs(c).edit().putBoolean(K_SCHED_ON, true)
                .putInt(K_SCHED_HOUR, hour).putInt(K_SCHED_MIN, minute)
                .putInt(K_SCHED_DUR, durationMin).apply();
        armSchedule(c);
    }

    public static void cancelSchedule(Context c) {
        prefs(c).edit().putBoolean(K_SCHED_ON, false).apply();
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(schedulePendingIntent(c));
        } catch (Exception ignored) {}
    }

    public static void armSchedule(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(K_SCHED_ON, false)) return;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, p.getInt(K_SCHED_HOUR, 9));
        cal.set(Calendar.MINUTE, p.getInt(K_SCHED_MIN, 0));
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.setRepeating(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(),
                        AlarmManager.INTERVAL_DAY, schedulePendingIntent(c));
            }
        } catch (Exception ignored) {}
    }

    public static String scheduleText(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean(K_SCHED_ON, false)) return "No daily schedule";
        return String.format(Locale.US, "Daily at %02d:%02d · %d min",
                p.getInt(K_SCHED_HOUR, 9), p.getInt(K_SCHED_MIN, 0),
                p.getInt(K_SCHED_DUR, 25));
    }

    // ---------- streaks ----------

    public static void recordCompletion(Context c) {
        SharedPreferences p = prefs(c);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        String last = p.getString(K_LAST_DAY, "");
        if (today.equals(last)) return;
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -1);
        String yesterday = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
        int streak = yesterday.equals(last) ? p.getInt(K_STREAK, 0) + 1 : 1;
        p.edit().putInt(K_STREAK, streak).putString(K_LAST_DAY, today).apply();
    }

    public static int streak(Context c) {
        SharedPreferences p = prefs(c);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -1);
        String yesterday = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.getTime());
        String last = p.getString(K_LAST_DAY, "");
        if (today.equals(last) || yesterday.equals(last)) return p.getInt(K_STREAK, 0);
        return 0;
    }

    // ---------- distracting set / daily limits ----------

    public static Set<String> stringSet(Context c, String key) {
        return new HashSet<>(prefs(c).getStringSet(key, new HashSet<String>()));
    }

    public static void saveSet(Context c, String key, Set<String> set) {
        prefs(c).edit().putStringSet(key, set).apply();
    }

    public static boolean isDistracting(Context c, String pkg) {
        return stringSet(c, K_DISTRACTING).contains(pkg);
    }

    /** Daily limit in minutes, 0 = none. */
    public static int dailyLimitMin(Context c, String pkg) {
        return prefs(c).getInt("limit_" + pkg, 0);
    }

    public static void setDailyLimitMin(Context c, String pkg, int minutes) {
        if (minutes <= 0) prefs(c).edit().remove("limit_" + pkg).apply();
        else prefs(c).edit().putInt("limit_" + pkg, minutes).apply();
    }

    /**
     * Why this app cannot launch right now, or null if it may.
     * Strict session: blocked/distracting apps refused unless favourite.
     * Daily limit: refused when today's usage reached the limit.
     */
    public static String launchBlockReason(Context c, String pkg, boolean isFavourite) {
        if (isActive(c) && isStrict(c) && !isFavourite
                && phase(c).equals("focus")) {
            if (stringSet(c, K_BLOCKED).contains(pkg) || isDistracting(c, pkg)
                    || DEFAULT_DISTRACTING.contains(pkg)) {
                return "Strict focus · " + formatClock(remainingMs(c)) + " left";
            }
        }
        int limit = dailyLimitMin(c, pkg);
        if (limit > 0 && hasUsageAccess(c)) {
            long used = usageMsToday(c, pkg);
            if (used >= limit * 60_000L) {
                return "Daily limit reached (" + limit + "m)";
            }
        }
        return null;
    }

    // ---------- usage stats / screen time ----------

    public static boolean hasUsageAccess(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return false;
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private static Map<String, Long> usageCache = null;
    private static long usageCacheAt = 0;

    /** Foreground ms today per package (cached 60s). Empty without access. */
    public static synchronized Map<String, Long> usageMapToday(Context c) {
        long now = System.currentTimeMillis();
        if (usageCache != null && now - usageCacheAt < 60_000) return usageCache;
        Map<String, Long> map = new HashMap<>();
        if (hasUsageAccess(c)) {
            try {
                UsageStatsManager usm = (UsageStatsManager)
                        c.getSystemService(Context.USAGE_STATS_SERVICE);
                if (usm != null) {
                    Calendar cal = Calendar.getInstance();
                    cal.set(Calendar.HOUR_OF_DAY, 0);
                    cal.set(Calendar.MINUTE, 0);
                    cal.set(Calendar.SECOND, 0);
                    cal.set(Calendar.MILLISECOND, 0);
                    List<UsageStats> stats = usm.queryUsageStats(
                            UsageStatsManager.INTERVAL_DAILY, cal.getTimeInMillis(), now);
                    if (stats != null) {
                        for (UsageStats s : stats) {
                            long t = s.getTotalTimeInForeground();
                            if (t > 0) {
                                Long prev = map.get(s.getPackageName());
                                map.put(s.getPackageName(), (prev == null ? 0 : prev) + t);
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        usageCache = map;
        usageCacheAt = now;
        return map;
    }

    public static long usageMsToday(Context c, String pkg) {
        Long v = usageMapToday(c).get(pkg);
        return v == null ? 0 : v;
    }

    public static long totalScreenMsToday(Context c) {
        long total = 0;
        for (long v : usageMapToday(c).values()) total += v;
        return total;
    }

    // ---------- notifications ----------

    public static void notify(Context c, String title, String text, int id) {
        try {
            NotificationManager nm = (NotificationManager)
                    c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(
                        CHANNEL, "Focus", NotificationManager.IMPORTANCE_DEFAULT));
            }
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(c, CHANNEL)
                    : new Notification.Builder(c);
            Intent open = new Intent(c, FocusActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            nm.notify(id, b.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title).setContentText(text)
                    .setContentIntent(pi).setAutoCancel(true).build());
        } catch (Exception ignored) {}
    }
}
