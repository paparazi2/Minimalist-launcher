package com.aditya.stilllauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

/**
 * "How long should protection be strictly locked?" — Regain-style.
 * Presets 1/3/6/12 hours, 1/2/3/7 days, or custom hours (max 7 days).
 * Once started there is no way to turn it off early from any UI;
 * when it expires the user is asked again (Not now = ask tomorrow).
 * v1.9: the expiry dialog is also the ONLY place blockers can be
 * turned off — there is no off toggle anywhere else.
 */
public final class ProtectionDialog {

    private ProtectionDialog() {}

    public static final int[] PRESET_HOURS = {1, 3, 6, 12, 24, 48, 72, 168};

    static String label(int hours) {
        if (hours < 24) return hours + (hours == 1 ? " hour" : " hours");
        int d = hours / 24;
        return d + (d == 1 ? " day" : " days");
    }

    /** Ask duration, confirm, then start the lock. */
    public static void askDuration(Activity a, boolean expired, Runnable onDone) {
        int extra = expired ? 3 : 2; // custom, [turn off], not now
        String[] labels = new String[PRESET_HOURS.length + extra];
        for (int i = 0; i < PRESET_HOURS.length; i++) {
            labels[i] = label(PRESET_HOURS[i]);
        }
        labels[PRESET_HOURS.length] = "Custom hours…";
        if (expired) labels[PRESET_HOURS.length + 1] = "Turn off blockers";
        labels[labels.length - 1] = "Not now";
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(expired ? "Protection time over. Set again?"
                        : "Lock protection for how long?")
                .setMessage("Reels/Shorts block, adult content block and all "
                        + "strict settings will be locked ON. Nobody can turn "
                        + "them off or change them until the time ends. "
                        + "Max 7 days at a time; you will be asked again "
                        + "when it finishes.")
                .setItems(labels, (d, which) -> {
                    if (which < PRESET_HOURS.length) {
                        confirmStart(a, PRESET_HOURS[which], onDone);
                    } else if (which == PRESET_HOURS.length) {
                        askCustom(a, onDone);
                    } else if (expired && which == PRESET_HOURS.length + 1) {
                        confirmTurnOff(a, onDone);
                    } else {
                        Focus.snoozeProtectionAsk(a);
                        if (onDone != null) onDone.run();
                    }
                })
                .setOnCancelListener(d -> {
                    Focus.snoozeProtectionAsk(a);
                    if (onDone != null) onDone.run();
                })
                .show();
    }

    /** The only off switch in the app: after a lock has expired. */
    private static void confirmTurnOff(Activity a, Runnable onDone) {
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Turn off blockers?")
                .setMessage("Short-video and adult content blocking will "
                        + "stop. You can turn them back on any time from "
                        + "the Focus screen, but turning them off again "
                        + "will need a lock to expire first.")
                .setPositiveButton("Turn off", (d, w) -> {
                    Focus.turnOffBlockersAfterExpiry(a);
                    Toast.makeText(a, "Blockers off", Toast.LENGTH_SHORT).show();
                    if (onDone != null) onDone.run();
                })
                .setNegativeButton("Keep on", (d, w) -> {
                    Focus.snoozeProtectionAsk(a);
                    if (onDone != null) onDone.run();
                })
                .show();
    }

    private static void askCustom(Activity a, Runnable onDone) {
        EditText input = new EditText(a);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("Hours (1-168)");
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Custom hours")
                .setView(input)
                .setPositiveButton("Next", (d, w) -> {
                    int hours;
                    try {
                        hours = Integer.parseInt(input.getText().toString().trim());
                    } catch (Exception e) {
                        hours = 0;
                    }
                    if (hours < 1) {
                        Toast.makeText(a, "Enter 1 to 168 hours",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    confirmStart(a, Math.min(Focus.PROTECTION_MAX_HOURS, hours),
                            onDone);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void confirmStart(Activity a, int hours, Runnable onDone) {
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Lock for " + label(hours) + "?")
                .setMessage("After this, there is NO way to turn off Reels "
                        + "block, adult block or change strict settings "
                        + "until the time ends. Pakka?")
                .setPositiveButton("Lock it", (d, w) -> {
                    Focus.startProtectionLock(a, hours);
                    Toast.makeText(a, Focus.protectionText(a),
                            Toast.LENGTH_LONG).show();
                    if (onDone != null) onDone.run();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
