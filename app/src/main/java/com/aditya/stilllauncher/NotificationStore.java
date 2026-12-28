package com.aditya.stilllauncher;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects the phone's notifications so Still can show them in its own
 * minimalist shade. The user must grant notification access in Settings;
 * without it the shade simply explains how to turn it on.
 */
public class NotificationStore extends NotificationListenerService {

    public static class Item {
        public final String key;
        public final String appLabel;
        public final String title;
        public final String text;
        public final long when;
        public final android.app.PendingIntent contentIntent;

        Item(String key, String appLabel, String title, String text, long when,
             android.app.PendingIntent contentIntent) {
            this.key = key;
            this.appLabel = appLabel;
            this.title = title;
            this.text = text;
            this.when = when;
            this.contentIntent = contentIntent;
        }
    }

    private static NotificationStore instance;
    private static final List<Item> ITEMS = new ArrayList<>();

    public static boolean isRunning() {
        return instance != null;
    }

    public static List<Item> items() {
        synchronized (ITEMS) {
            return new ArrayList<>(ITEMS);
        }
    }

    public static void dismiss(String key) {
        if (instance != null) {
            instance.cancelNotification(key);
        }
    }

    public static boolean isAccessGranted(Context context) {
        String enabled = android.provider.Settings.Secure.getString(
                context.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null) return false;
        ComponentName me = new ComponentName(context, NotificationStore.class);
        return enabled.contains(me.flattenToString())
                || enabled.contains(context.getPackageName());
    }

    @Override
    public void onListenerConnected() {
        instance = this;
        refresh();
    }

    @Override
    public void onListenerDisconnected() {
        if (instance == this) instance = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        refresh();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        refresh();
    }

    private void refresh() {
        List<Item> fresh = new ArrayList<>();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn.isOngoing()) continue;
                    if (sbn.getPackageName().equals(getPackageName())) continue;
                    Notification n = sbn.getNotification();
                    Bundle extras = n.extras;
                    CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
                    CharSequence text = extras.getCharSequence(Notification.EXTRA_TEXT);
                    if (text == null) text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
                    String label;
                    try {
                        label = getPackageManager()
                                .getApplicationLabel(getPackageManager()
                                        .getApplicationInfo(sbn.getPackageName(), 0))
                                .toString();
                    } catch (Exception e) {
                        label = sbn.getPackageName();
                    }
                    fresh.add(new Item(
                            sbn.getKey(),
                            label,
                            title == null ? "" : title.toString(),
                            text == null ? "" : text.toString(),
                            sbn.getPostTime(),
                            n.contentIntent));
                }
            }
        } catch (Exception ignored) {
        }
        fresh.sort((a, b) -> Long.compare(b.when, a.when));
        synchronized (ITEMS) {
            ITEMS.clear();
            ITEMS.addAll(fresh);
        }
    }
}
