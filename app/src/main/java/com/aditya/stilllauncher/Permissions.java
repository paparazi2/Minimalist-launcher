package com.aditya.stilllauncher;

import android.app.Activity;
import android.app.NotificationManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Permission Guardian (v1.5).
 *
 * Android truth: the user can always revoke accessibility / device admin /
 * usage access in Settings, and an app cannot hide or lock those toggles
 * without being Device Owner. So Still does the best possible instead:
 *  - one "Permissions" section listing everything with Granted/Missing,
 *  - a "Grant all" walkthrough that opens each missing setting in turn,
 *  - remembers which permissions were granted before; if one disappears,
 *    home shows a persistent "Protection off" banner + a notification,
 *  - during Strict focus, losing accessibility/admin warns repeatedly.
 */
public final class Permissions {

    public static final String NOTIFICATIONS = "notifications";
    public static final String USAGE = "usage";
    public static final String ACCESSIBILITY = "accessibility";
    public static final String ADMIN = "admin";
    public static final String LISTENER = "listener";
    public static final String OVERLAY = "overlay";
    public static final String BATTERY = "battery";

    public static final String[] ALL = {
            NOTIFICATIONS, USAGE, ACCESSIBILITY, ADMIN, LISTENER, OVERLAY, BATTERY
    };

    private Permissions() {}

    public static String label(String id) {
        switch (id) {
            case NOTIFICATIONS: return "Notifications";
            case USAGE: return "Usage access";
            case ACCESSIBILITY: return "Accessibility content blocker";
            case ADMIN: return "Device Admin protection";
            case LISTENER: return "Notification access (shade)";
            case OVERLAY: return "Display over other apps";
            case BATTERY: return "Battery optimization exemption";
            default: return id;
        }
    }

    public static String why(String id) {
        switch (id) {
            case NOTIFICATIONS: return "Focus, break and protection alerts";
            case USAGE: return "Screen time and daily app limits";
            case ACCESSIBILITY: return "Blocks Reels/Shorts, adult content, "
                    + "and distracting apps in Strict focus";
            case ADMIN: return "Stops Still being uninstalled to escape Strict focus";
            case LISTENER: return "Still's minimalist notification shade";
            case OVERLAY: return "Optional; lets Still show warnings over other apps";
            case BATTERY: return "Stops Android killing focus alarms and the blocker";
            default: return "";
        }
    }

    public static boolean isGranted(Context c, String id) {
        try {
            switch (id) {
                case NOTIFICATIONS: {
                    NotificationManager nm = (NotificationManager)
                            c.getSystemService(Context.NOTIFICATION_SERVICE);
                    return nm != null && nm.areNotificationsEnabled();
                }
                case USAGE:
                    return Focus.hasUsageAccess(c);
                case ACCESSIBILITY:
                    return isAccessibilityEnabled(c);
                case ADMIN:
                    return isAdminActive(c);
                case LISTENER:
                    return NotificationStore.isAccessGranted(c);
                case OVERLAY:
                    return Settings.canDrawOverlays(c);
                case BATTERY: {
                    PowerManager pm = (PowerManager)
                            c.getSystemService(Context.POWER_SERVICE);
                    return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName());
                }
                default:
                    return false;
            }
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isAccessibilityEnabled(Context c) {
        try {
            String enabled = Settings.Secure.getString(c.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            ComponentName me = new ComponentName(c, ReelsBlockerService.class);
            for (String part : enabled.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(part);
                if (me.equals(cn)) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isAdminActive(Context c) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager)
                    c.getSystemService(Context.DEVICE_POLICY_SERVICE);
            return dpm != null && dpm.isAdminActive(
                    new ComponentName(c, StillAdminReceiver.class));
        } catch (Exception e) {
            return false;
        }
    }

    public static List<String> missing(Context c) {
        List<String> out = new ArrayList<>();
        for (String id : ALL) if (!isGranted(c, id)) out.add(id);
        return out;
    }

    /**
     * Refresh "was granted before" flags and return labels of permissions
     * that were granted before but are missing now (i.e. somebody removed
     * them). Flags stay set until the permission is granted again, so the
     * warning persists until fixed.
     */
    public static List<String> removedSinceGranted(Context c) {
        SharedPreferences p = Focus.prefs(c);
        SharedPreferences.Editor e = p.edit();
        List<String> removed = new ArrayList<>();
        for (String id : ALL) {
            boolean granted = isGranted(c, id);
            if (granted) {
                e.putBoolean("perm_was_" + id, true);
            } else if (p.getBoolean("perm_was_" + id, false)) {
                removed.add(label(id));
            }
        }
        e.apply();
        return removed;
    }

    /** Strict focus needs the blocker + uninstall protection actually on. */
    public static List<String> strictMissing(Context c) {
        List<String> out = new ArrayList<>();
        if (!isGranted(c, ACCESSIBILITY)) out.add(ACCESSIBILITY);
        if (!isGranted(c, ADMIN)) out.add(ADMIN);
        return out;
    }

    /**
     * Guardian check, call on launcher/Focus resume and once a second from
     * UI ticks. Returns banner text ("" if all good) and posts a throttled
     * notification when a previously-granted permission has been removed —
     * during Strict focus the warning repeats every minute.
     */
    public static String guardianBanner(Context c) {
        List<String> removed = removedSinceGranted(c);
        if (removed.isEmpty()) return "";
        String names = join(removed);
        boolean strict = Focus.isStrictFocusPhase(c);
        long now = System.currentTimeMillis();
        SharedPreferences p = Focus.prefs(c);
        long lastWarn = p.getLong("perm_last_warn", 0);
        long throttle = strict ? 60_000L : 6L * 60L * 60L * 1000L;
        // Warn immediately when the set of removed permissions changes.
        String signature = names + (strict ? "|strict" : "");
        if (!signature.equals(p.getString("perm_warn_sig", ""))
                || now - lastWarn >= throttle) {
            p.edit().putLong("perm_last_warn", now)
                    .putString("perm_warn_sig", signature).apply();
            Focus.notify(c, "Protection off",
                    names + " permission removed. Tap to fix.", 9201);
        }
        return "⚠ Protection off: " + names + " removed · tap to fix";
    }

    private static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (String s : items) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(s);
        }
        return sb.toString();
    }

    /** Open the exact Settings screen / system prompt for one permission. */
    public static void openSettings(Activity a, String id) {
        // v2.1: an already-granted permission's Settings page is NEVER
        // opened (nothing to grant, only something to revoke) and the
        // guard window is never opened for it — lock or no lock. The
        // 2-minute window exists only to grant a MISSING permission.
        if (isGranted(a, id)) {
            Toast.makeText(a, label(id) + ": On 🔒", Toast.LENGTH_SHORT).show();
            return;
        }
        Focus.openSettingsWindow(a);
        try {
            switch (id) {
                case NOTIFICATIONS:
                    if (Build.VERSION.SDK_INT >= 33
                            && a.checkSelfPermission(
                                    android.Manifest.permission.POST_NOTIFICATIONS)
                                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        a.requestPermissions(new String[]{
                                android.Manifest.permission.POST_NOTIFICATIONS}, 41);
                    } else {
                        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        i.putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName());
                        a.startActivity(i);
                    }
                    break;
                case USAGE:
                    a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    break;
                case ACCESSIBILITY:
                    a.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    break;
                case ADMIN: {
                    Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                    i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                            new ComponentName(a, StillAdminReceiver.class));
                    i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            "Prevents uninstalling Still during Strict focus. "
                                    + "Turn off anytime in Settings > Security > "
                                    + "Device admin apps.");
                    a.startActivity(i);
                    break;
                }
                case LISTENER:
                    a.startActivity(new Intent(
                            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    break;
                case OVERLAY: {
                    Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + a.getPackageName()));
                    a.startActivity(i);
                    break;
                }
                case BATTERY: {
                    Intent i = new Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + a.getPackageName()));
                    a.startActivity(i);
                    break;
                }
            }
        } catch (Exception e) {
            try {
                a.startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {}
        }
    }
}
