package com.aditya.stilllauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles focus session-end alarms and the daily schedule reminder.
 *  Chime + notification are fired inside Focus.checkPhaseEnd /
 *  checkProtectionExpiry. */
public class FocusReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        try {
            String action = intent == null ? null : intent.getAction();
            if ("com.aditya.stilllauncher.PROTECTION_END".equals(action)) {
                // Lock expired: notify + flag ask-again dialog on next open.
                Focus.checkProtectionExpiry(context);
            } else if ("com.aditya.stilllauncher.FOCUS_SCHEDULE".equals(action)) {
                int dur = Focus.prefs(context).getInt(Focus.K_SCHED_DUR, 25);
                Focus.notify(context, "Time to focus",
                        "Your daily " + dur + " minute focus session. Tap to start.", 9201);
                Focus.armSchedule(context);
            } else {
                // Session phase alarm: complete/advance if time is really up
                // (chime + notification handled inside).
                Focus.checkPhaseEnd(context);
            }
        } catch (Exception ignored) {}
    }
}
