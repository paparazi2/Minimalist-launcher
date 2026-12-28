package com.aditya.stilllauncher;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Still's own minimalist notification shade: black background, plain text,
 * a few text toggles. Opened by swiping down on the home screen.
 * Note: Android does not let a launcher replace the system shade itself,
 * so swiping from the very top edge still opens the system one.
 */
public class ShadeActivity extends Activity {

    private LinearLayout listBox;
    private boolean torchOn = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        int pad = dp(28);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(pad, dp(48), pad, dp(16));

        TextView title = new TextView(this);
        title.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        title.setTextColor(Color.WHITE);
        title.setTextSize(40);
        title.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        root.addView(title);

        root.addView(buildToggles());

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listBox);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView close = new TextView(this);
        close.setText("Close");
        close.setTextColor(Color.rgb(120, 120, 120));
        close.setTextSize(15);
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, dp(14), 0, dp(6));
        close.setOnClickListener(v -> finish());
        root.addView(close);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderNotifications();
    }

    private View buildToggles() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(20), 0, dp(8));

        row.addView(toggle("Torch", v -> toggleTorch((TextView) v)));
        row.addView(toggle("Wi-Fi", v -> openPanel(Settings.Panel.ACTION_WIFI)));
        row.addView(toggle("Bluetooth", v -> openPanel(Settings.ACTION_BLUETOOTH_SETTINGS)));
        row.addView(toggle("DND", v -> toggleDnd((TextView) v)));
        row.addView(toggle("Settings", v ->
                startActivity(new Intent(Settings.ACTION_SETTINGS))));
        return row;
    }

    private TextView toggle(String label, View.OnClickListener listener) {
        TextView item = new TextView(this);
        item.setText(label);
        item.setTextColor(Color.rgb(200, 200, 200));
        item.setTextSize(15);
        item.setPadding(0, dp(8), dp(22), dp(8));
        item.setOnClickListener(listener);
        return item;
    }

    private void openPanel(String action) {
        try {
            startActivity(new Intent(action));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void toggleTorch(TextView view) {
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            String cameraId = null;
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(flash)) {
                    cameraId = id;
                    break;
                }
            }
            if (cameraId == null) return;
            torchOn = !torchOn;
            cm.setTorchMode(cameraId, torchOn);
            view.setTextColor(torchOn ? Color.WHITE : Color.rgb(200, 200, 200));
            view.setTypeface(null, torchOn ? Typeface.BOLD : Typeface.NORMAL);
        } catch (Exception e) {
            Toast.makeText(this, "Torch unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleDnd(TextView view) {
        NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (!nm.isNotificationPolicyAccessGranted()) {
            Focus.openSettingsWindow(this);
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
            Toast.makeText(this, "Allow Do Not Disturb access for Still",
                    Toast.LENGTH_LONG).show();
            return;
        }
        boolean on = nm.getCurrentInterruptionFilter()
                != NotificationManager.INTERRUPTION_FILTER_ALL;
        nm.setInterruptionFilter(on
                ? NotificationManager.INTERRUPTION_FILTER_ALL
                : NotificationManager.INTERRUPTION_FILTER_NONE);
        view.setTextColor(on ? Color.rgb(200, 200, 200) : Color.WHITE);
        view.setTypeface(null, on ? Typeface.NORMAL : Typeface.BOLD);
    }

    private void renderNotifications() {
        listBox.removeAllViews();

        if (!NotificationStore.isAccessGranted(this)) {
            TextView info = new TextView(this);
            info.setText("To see notifications here, allow notification access for Still.\n\nTap to open settings.");
            info.setTextColor(Color.rgb(170, 170, 170));
            info.setTextSize(16);
            info.setLineSpacing(0, 1.4f);
            info.setPadding(0, dp(24), 0, dp(24));
            info.setOnClickListener(v -> {
                if (NotificationStore.isAccessGranted(this)) { renderNotifications(); return; }
                Focus.openSettingsWindow(this);
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            });
            listBox.addView(info);
            return;
        }

        List<NotificationStore.Item> items = NotificationStore.items();
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No notifications.");
            empty.setTextColor(Color.rgb(120, 120, 120));
            empty.setTextSize(16);
            empty.setPadding(0, dp(24), 0, 0);
            listBox.addView(empty);
            return;
        }

        for (NotificationStore.Item item : items) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(14), 0, dp(14));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);

            TextView app = new TextView(this);
            app.setText(item.appLabel.toUpperCase(Locale.ROOT) + "  ·  "
                    + new SimpleDateFormat("HH:mm", Locale.getDefault())
                            .format(new Date(item.when)));
            app.setTextColor(Color.rgb(120, 120, 120));
            app.setTextSize(12);
            texts.addView(app);

            if (!item.title.isEmpty()) {
                TextView t = new TextView(this);
                t.setText(item.title);
                t.setTextColor(Color.WHITE);
                t.setTextSize(17);
                texts.addView(t);
            }
            if (!item.text.isEmpty()) {
                TextView body = new TextView(this);
                body.setText(item.text);
                body.setTextColor(Color.rgb(180, 180, 180));
                body.setTextSize(15);
                body.setMaxLines(3);
                texts.addView(body);
            }

            texts.setOnClickListener(v -> {
                if (item.contentIntent != null) {
                    try {
                        item.contentIntent.send();
                        finish();
                    } catch (Exception ignored) {
                    }
                }
            });
            row.addView(texts, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView dismiss = new TextView(this);
            dismiss.setText("✕");
            dismiss.setTextColor(Color.rgb(120, 120, 120));
            dismiss.setTextSize(16);
            dismiss.setPadding(dp(16), 0, 0, 0);
            dismiss.setOnClickListener(v -> {
                NotificationStore.dismiss(item.key);
                row.setVisibility(View.GONE);
            });
            row.addView(dismiss);

            listBox.addView(row);

            View divider = new View(this);
            divider.setBackgroundColor(Color.rgb(35, 35, 35));
            divider.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 1));
            listBox.addView(divider);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
