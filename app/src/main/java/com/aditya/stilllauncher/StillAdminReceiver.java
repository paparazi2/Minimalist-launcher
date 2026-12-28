package com.aditya.stilllauncher;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * Optional Device Admin protection. When the user grants it, Android
 * prevents uninstalling Still until admin is deactivated in Settings —
 * so a Strict focus session cannot be escaped by uninstalling the
 * launcher. Minimal policies only; Still never locks or wipes anything.
 */
public class StillAdminReceiver extends DeviceAdminReceiver {

    @Override
    public void onEnabled(Context context, Intent intent) {
        Toast.makeText(context, "Still admin protection on", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDisabled(Context context, Intent intent) {
        Toast.makeText(context, "Still admin protection off", Toast.LENGTH_SHORT).show();
    }

    @Override
    public CharSequence onDisableRequested(Context context, Intent intent) {
        if (Focus.protectionLocked(context)) {
            return Focus.protectionText(context)
                    + ". Turning off admin protection lets Still be "
                    + "uninstalled and breaks the protection lock.";
        }
        if (Focus.isActive(context) && Focus.isStrict(context)) {
            return "A Strict focus session is running ("
                    + Focus.formatClock(Focus.remainingMs(context))
                    + " left). Turning off admin protection lets Still be uninstalled.";
        }
        return "Turn off Still admin protection? Still can then be uninstalled normally.";
    }
}
