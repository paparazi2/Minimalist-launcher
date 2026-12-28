package com.aditya.stilllauncher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Posts the "15 minutes in this app" reminder notification. */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String CHANNEL_ID = "still_time_reminder";

    @Override
    public void onReceive(Context context, Intent intent) {
        String appName = intent.getStringExtra("app_name");
        if (appName == null || appName.isEmpty()) appName = "this app";
        String pkg = intent.getStringExtra("package");

        NotificationManager nm = (NotificationManager)
                context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "Time reminders", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(channel);
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(context, CHANNEL_ID)
                : new Notification.Builder(context);
        Notification notification = builder
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Time reminder")
                .setContentText("You have been in " + appName + " for 15 minutes.")
                .setAutoCancel(true)
                .build();

        try {
            nm.notify(pkg == null ? 1 : pkg.hashCode(), notification);
        } catch (Exception ignored) {
            // No notification permission: degrade silently.
        }
    }
}
