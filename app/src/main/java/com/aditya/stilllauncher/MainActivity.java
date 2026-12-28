package com.aditya.stilllauncher;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Still — a distraction-free, text-only Android launcher.
 *
 * Home: clock, date, at most four pinned apps.
 * Swipe sideways: app drawer with search, "Recently installed" section,
 * folders, then alphabetical list. Swipe down: minimalist notification shade.
 * Long-press any app: menu (time reminder, favourite, block, rename, hide,
 * move to folder, uninstall, app info).
 * Hidden apps: long-press the "Settings" text at the drawer bottom to
 * show/hide them again.
 */
public class MainActivity extends Activity {

    private static final String PREFS = "still";
    private static final String KEY_FAVOURITES = "favourites";
    private static final String KEY_BLOCKED = "blocked";
    private static final String KEY_HIDDEN = "hidden";
    private static final String KEY_REMINDERS = "reminders";
    private static final String KEY_FOLDERS = "folders";
    private static final int MAX_FAVOURITES = 4;
    private static final int RECENT_DAYS = 14;
    private static final int RECENT_MAX = 5;
    private static final long REMINDER_DELAY_MS = 15L * 60L * 1000L;

    private static class AppEntry {
        final String label;
        final String packageName;
        final String className;
        long firstInstallTime;

        AppEntry(String label, String packageName, String className) {
            this.label = label;
            this.packageName = packageName;
            this.className = className;
        }

        String key() { return packageName + "/" + className; }
    }

    private enum RowType { HEADER, APP, FOLDER }

    private static class Row {
        final RowType type;
        final String text;
        final AppEntry app;
        final boolean indented;
        String folderName;

        Row(RowType type, String text, AppEntry app, boolean indented) {
            this.type = type; this.text = text; this.app = app; this.indented = indented;
        }
    }

    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<String> favouriteOrder = new ArrayList<>();
    private final Set<String> expandedFolders = new HashSet<>();
    private boolean showHidden = false;

    private TextView clockView;
    private TextView dateView;
    private TextView screenTimeView;
    private TextView focusStatusView;
    private TextView protectionBanner;
    private LinearLayout favouritesBox;
    private View homePage;
    private View drawerPage;
    private EditText search;
    private AppAdapter adapter;
    private SharedPreferences prefs;
    private GestureDetector gestures;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            updateClock();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        favouriteOrder.addAll(prefs.getStringSet(KEY_FAVOURITES, new HashSet<String>()));

        gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dy) > Math.abs(dx) && dy > dp(70) && Math.abs(vy) > 350) {
                    if (homePage.getVisibility() == View.VISIBLE) {
                        startActivity(new Intent(MainActivity.this, ShadeActivity.class));
                        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                        return true;
                    }
                }
                if (Math.abs(dx) > dp(70) && Math.abs(vx) > 350
                        && Math.abs(dx) > Math.abs(dy)) {
                    togglePage();
                    return true;
                }
                return false;
            }
        });

        setContentView(buildLayout());
        loadApps();
        if (favouriteOrder.isEmpty()) seedDefaultFavourites();
        trimFavourites();
        refresh("");
        showHome();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Focus.closeSettingsWindow(this);
        hideSystemBars();
        handler.post(clockTick);
        loadApps();
        refresh(currentQuery());
        showHome();
        // Auto-lock: returning to the launcher during a focus phase
        // goes straight to the locked focus screen (only allowed apps).
        Focus.checkPhaseEnd(this);
        if (!Focus.isActive(this) && Focus.protectionAskDue(this)) {
            Focus.clearProtectionAsk(this);
            handler.postDelayed(() -> ProtectionDialog.askDuration(
                    this, true, () -> refresh(currentQuery())), 400);
        }
        if (Focus.isActive(this) && Focus.phase(this).equals("focus")
                && !Focus.mode(this).equals("stopwatch")
                && !Focus.isPaused(this)) {
            handler.postDelayed(this::openFocus, 300);
        }
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(clockTick);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        showHome();
    }

    @Override public void onBackPressed() {
        if (drawerPage.getVisibility() == View.VISIBLE) showHome();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        gestures.onTouchEvent(event);
        return super.dispatchTouchEvent(event);
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void showHome() {
        homePage.setVisibility(View.VISIBLE);
        drawerPage.setVisibility(View.GONE);
        if (search != null) search.setText("");
        renderFavourites();
    }

    private void showDrawer() {
        homePage.setVisibility(View.GONE);
        drawerPage.setVisibility(View.VISIBLE);
        refresh(currentQuery());
    }

    private void togglePage() {
        if (homePage.getVisibility() == View.VISIBLE) showDrawer(); else showHome();
    }

    private String currentQuery() {
        return search == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
    }

    private View buildLayout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        homePage = buildHomePage();
        drawerPage = buildDrawerPage();
        root.addView(homePage);
        root.addView(drawerPage);
        return root;
    }

    private View buildHomePage() {
        int pad = dp(32);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(pad, dp(72), pad, dp(24));

        clockView = new TextView(this);
        clockView.setTextColor(Color.WHITE);
        clockView.setTextSize(64);
        clockView.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        clockView.setOnClickListener(v -> openFocus());
        page.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor(Color.rgb(150, 150, 150));
        dateView.setTextSize(15);
        dateView.setPadding(0, dp(2), 0, dp(6));
        page.addView(dateView);

        screenTimeView = new TextView(this);
        screenTimeView.setTextColor(Color.rgb(110, 110, 110));
        screenTimeView.setTextSize(13);
        page.addView(screenTimeView);

        protectionBanner = new TextView(this);
        protectionBanner.setTextColor(Color.rgb(255, 170, 120));
        protectionBanner.setTextSize(14);
        protectionBanner.setPadding(0, dp(10), 0, dp(2));
        protectionBanner.setVisibility(View.GONE);
        protectionBanner.setOnClickListener(v -> openFocus());
        page.addView(protectionBanner);

        focusStatusView = new TextView(this);
        focusStatusView.setTextColor(Color.WHITE);
        focusStatusView.setTextSize(17);
        focusStatusView.setPadding(0, dp(14), 0, dp(2));
        focusStatusView.setOnClickListener(v -> openFocus());
        page.addView(focusStatusView);

        TextView focusLink = new TextView(this);
        focusLink.setText("Focus");
        focusLink.setTextColor(Color.rgb(150, 150, 150));
        focusLink.setTextSize(16);
        focusLink.setPadding(0, dp(8), 0, dp(30));
        focusLink.setOnClickListener(v -> openFocus());
        page.addView(focusLink);


        favouritesBox = new LinearLayout(this);
        favouritesBox.setOrientation(LinearLayout.VERTICAL);
        page.addView(favouritesBox);

        View spacer = new View(this);
        page.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView hint = new TextView(this);
        hint.setText("Swipe for apps  ·  swipe down for notifications");
        hint.setTextColor(Color.rgb(90, 90, 90));
        hint.setTextSize(13);
        hint.setGravity(Gravity.CENTER);
        page.addView(hint);

        updateClock();
        return page;
    }

    private View buildDrawerPage() {
        int pad = dp(28);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(pad, dp(48), pad, dp(16));

        search = new EditText(this);
        search.setHint("Search apps");
        search.setHintTextColor(Color.rgb(110, 110, 110));
        search.setTextColor(Color.WHITE);
        search.setTextSize(17);
        search.setBackgroundColor(Color.TRANSPARENT);
        search.setSingleLine(true);
        search.setPadding(0, dp(8), 0, dp(14));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                refresh(s.toString().trim().toLowerCase(Locale.ROOT));
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        page.addView(search);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Row row = rows.get(position);
            if (row.type == RowType.APP) {
                launch(row.app);
            } else if (row.type == RowType.FOLDER) {
                if (expandedFolders.contains(row.folderName)) expandedFolders.remove(row.folderName);
                else expandedFolders.add(row.folderName);
                refresh(currentQuery());
            }
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            Row row = rows.get(position);
            if (row.type == RowType.APP) {
                showAppMenu(row.app);
                return true;
            }
            return false;
        });
        page.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView settings = new TextView(this);
        settings.setText("Settings");
        settings.setTextColor(Color.rgb(110, 110, 110));
        settings.setTextSize(14);
        settings.setGravity(Gravity.END);
        settings.setPadding(0, dp(10), 0, 0);
        settings.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_SETTINGS)));
        settings.setOnLongClickListener(v -> {
            showHidden = !showHidden;
            Toast.makeText(this, showHidden ? "Showing hidden apps" : "Hidden apps hidden",
                    Toast.LENGTH_SHORT).show();
            refresh(currentQuery());
            return true;
        });
        page.addView(settings);

        return page;
    }

    private void updateClock() {
        Date now = new Date();
        if (clockView != null)
            clockView.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
        if (dateView != null)
            dateView.setText(new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now));
        Focus.checkPhaseEnd(this);
        if (protectionBanner != null) {
            String banner = Permissions.guardianBanner(this);
            if (banner.isEmpty() && Focus.protectionLocked(this)) {
                banner = "🔒 " + Focus.protectionText(this);
            }
            if (banner.isEmpty() && !prefs.getBoolean("perm_setup_done", false)
                    && !Permissions.missing(this).isEmpty()) {
                banner = "Set up protection permissions · tap";
            }
            protectionBanner.setText(banner);
            protectionBanner.setVisibility(
                    banner.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (focusStatusView != null) {
            String status = Focus.statusText(this);
            focusStatusView.setText(status);
            focusStatusView.setVisibility(status.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (screenTimeView != null) {
            if (Focus.hasUsageAccess(this)) {
                screenTimeView.setText("Screen time today · "
                        + Focus.formatDuration(Focus.totalScreenMsToday(this)));
                screenTimeView.setVisibility(View.VISIBLE);
            } else {
                screenTimeView.setVisibility(View.GONE);
            }
        }
    }

    private void openFocus() {
        startActivity(new Intent(this, FocusActivity.class));
    }


    // ---------- prefs helpers ----------

    private Set<String> stringSet(String key) {
        return new HashSet<>(prefs.getStringSet(key, new HashSet<String>()));
    }

    private void saveSet(String key, Set<String> set) {
        prefs.edit().putStringSet(key, set).apply();
    }

    private String displayName(AppEntry app) {
        String custom = prefs.getString("rename_" + app.packageName, "");
        return (custom == null || custom.trim().isEmpty()) ? app.label : custom.trim();
    }

    private boolean isBlocked(AppEntry app) {
        return stringSet(KEY_BLOCKED).contains(app.packageName);
    }

    private boolean isHidden(AppEntry app) {
        return stringSet(KEY_HIDDEN).contains(app.packageName);
    }

    private String folderOf(AppEntry app) {
        return prefs.getString("folder_" + app.packageName, "");
    }

    private List<String> folderNames() {
        List<String> names = new ArrayList<>();
        String joined = prefs.getString(KEY_FOLDERS, "");
        if (joined != null && !joined.isEmpty()) {
            for (String n : joined.split("\n")) if (!n.trim().isEmpty()) names.add(n.trim());
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private void saveFolderNames(List<String> names) {
        StringBuilder sb = new StringBuilder();
        for (String n : names) { if (sb.length() > 0) sb.append("\n"); sb.append(n); }
        prefs.edit().putString(KEY_FOLDERS, sb.toString()).apply();
    }

    // ---------- apps ----------

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);

        allApps.clear();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo info : resolved) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            AppEntry entry = new AppEntry(
                    info.loadLabel(pm).toString(), pkg, info.activityInfo.name);
            if (seen.add(entry.key())) {
                try {
                    entry.firstInstallTime = pm.getPackageInfo(pkg, 0).firstInstallTime;
                } catch (Exception ignored) { entry.firstInstallTime = 0; }
                allApps.add(entry);
            }
        }
        Collections.sort(allApps,
                (a, b) -> displayName(a).compareToIgnoreCase(displayName(b)));
    }

    private void seedDefaultFavourites() {
        String[] preferred = {
                "com.google.android.dialer", "com.android.dialer",
                "com.google.android.apps.messaging", "com.android.mms",
                "com.whatsapp", "com.motorola.camera5", "com.android.camera2"
        };
        for (String pkg : preferred) {
            if (favouriteOrder.size() >= MAX_FAVOURITES) break;
            for (AppEntry app : allApps) {
                if (app.packageName.equals(pkg) && !favouriteOrder.contains(app.key())
                        && !isHidden(app)) {
                    favouriteOrder.add(app.key());
                    break;
                }
            }
        }
        saveFavourites();
    }

    private void trimFavourites() {
        while (favouriteOrder.size() > MAX_FAVOURITES)
            favouriteOrder.remove(favouriteOrder.size() - 1);
        saveFavourites();
    }

    private boolean visibleInList(AppEntry app) {
        return showHidden || !isHidden(app);
    }

    private void refresh(String query) {
        rows.clear();
        if (!query.isEmpty()) {
            // Search: flat filtered list (hidden apps only when showHidden).
            for (AppEntry app : allApps) {
                if (visibleInList(app)
                        && displayName(app).toLowerCase(Locale.ROOT).contains(query)) {
                    rows.add(new Row(RowType.APP, null, app, false));
                }
            }
        } else {
            // Recently installed (last 14 days, newest first, max 5).
            long cutoff = System.currentTimeMillis() - RECENT_DAYS * 24L * 60L * 60L * 1000L;
            List<AppEntry> recent = new ArrayList<>();
            for (AppEntry app : allApps) {
                if (visibleInList(app) && app.firstInstallTime >= cutoff) recent.add(app);
            }
            Collections.sort(recent, (a, b) -> Long.compare(b.firstInstallTime, a.firstInstallTime));
            if (recent.size() > RECENT_MAX) recent = recent.subList(0, RECENT_MAX);
            if (!recent.isEmpty()) {
                rows.add(new Row(RowType.HEADER, "Recently installed", null, false));
                for (AppEntry app : recent) rows.add(new Row(RowType.APP, null, app, false));
                rows.add(new Row(RowType.HEADER, "—", null, false));
            }
            // Folders (members grouped under folder only).
            for (String folder : folderNames()) {
                List<AppEntry> members = new ArrayList<>();
                for (AppEntry app : allApps) {
                    if (visibleInList(app) && folder.equals(folderOf(app))) members.add(app);
                }
                if (members.isEmpty()) continue;
                boolean open = expandedFolders.contains(folder);
                rows.add(new Row(RowType.FOLDER,
                        (open ? "▾ " : "▸ ") + folder + " (" + members.size() + ")", null, false));
                // Keep folder name for toggling: store in a parallel way via text parse.
                rows.get(rows.size() - 1).folderName = folder;
                if (open) {
                    for (AppEntry app : members)
                        rows.add(new Row(RowType.APP, null, app, true));
                }
            }
            // Alphabetical rest (excluding folder members).
            for (AppEntry app : allApps) {
                if (!visibleInList(app)) continue;
                String f = folderOf(app);
                if (f != null && !f.isEmpty() && folderNames().contains(f)) continue;
                rows.add(new Row(RowType.APP, null, app, false));
            }
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        renderFavourites();
    }

    private void renderFavourites() {
        if (favouritesBox == null) return;
        favouritesBox.removeAllViews();
        int shown = 0;
        for (String key : favouriteOrder) {
            if (shown >= MAX_FAVOURITES) break;
            AppEntry app = findApp(key);
            if (app == null || isHidden(app)) continue;
            TextView item = new TextView(this);
            item.setText(displayName(app));
            item.setTextColor(isBlocked(app) ? Color.rgb(120, 120, 120) : Color.WHITE);
            item.setTextSize(24);
            item.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            item.setPadding(0, dp(10), 0, dp(10));
            item.setOnClickListener(v -> launch(app));
            item.setOnLongClickListener(v -> { showAppMenu(app); return true; });
            favouritesBox.addView(item);
            shown++;
        }
    }

    private AppEntry findApp(String key) {
        for (AppEntry app : allApps) if (app.key().equals(key)) return app;
        return null;
    }

    private void saveFavourites() {
        prefs.edit().putStringSet(KEY_FAVOURITES, new HashSet<>(favouriteOrder)).apply();
    }

    // ---------- long-press menu ----------

    private void showAppMenu(AppEntry app) {
        boolean fav = favouriteOrder.contains(app.key());
        boolean blocked = isBlocked(app);
        boolean hidden = isHidden(app);
        boolean reminder = stringSet(KEY_REMINDERS).contains(app.packageName);
        int limit = Focus.dailyLimitMin(this, app.packageName);
        boolean distracting = Focus.isDistracting(this, app.packageName);
        String[] items = {
                "In-app time reminder: " + (reminder ? "On" : "Off"),
                fav ? "Remove from favorites" : "Add to favorites",
                blocked ? "Unblock" : "Block",
                "Rename",
                hidden ? "Unhide" : "Hide",
                "Move to folder",
                "Set daily limit" + (limit > 0 ? ": " + limit + "m" : ""),
                distracting ? "Remove from distracting" : "Mark as distracting",
                "Uninstall",
                "App info"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(displayName(app))
                .setItems(items, (dialog, which) -> {
                    // Locked during focus: block/distracting/limit/hide
                    // cannot change while any session runs; in Strict,
                    // favourites/uninstall/app-info are locked too, so
                    // there is no way around the session from the menu.
                    boolean session = Focus.isActive(this);
                    boolean strict = Focus.isStrictFocusPhase(this);
                    boolean lockedItem = which == 2 || which == 4
                            || which == 6 || which == 7
                            || (strict && (which == 1 || which == 8
                                    || which == 9));
                    if (session && lockedItem) {
                        Toast.makeText(this, "Locked during focus · "
                                        + Focus.formatClock(
                                                Focus.remainingMs(this))
                                        + " left",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    // Protection Lock: strict settings frozen until the
                    // chosen time ends — favourites (allowed apps),
                    // block, hide, daily limit, distracting, uninstall
                    // and app info cannot change. No early off.
                    if (Focus.protectionLocked(this)
                            && (which == 1 || which == 2 || which == 4
                                    || which == 6 || which == 7
                                    || which == 8 || which == 9)) {
                        Toast.makeText(this, Focus.protectionText(this)
                                        + " — cannot change until it ends",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    switch (which) {
                        case 0: toggleReminder(app); break;
                        case 1: toggleFavourite(app); break;
                        case 2: toggleBlocked(app); break;
                        case 3: showRenameDialog(app); break;
                        case 4: toggleHidden(app); break;
                        case 5: showFolderDialog(app); break;
                        case 6: showDailyLimitDialog(app); break;
                        case 7: toggleDistracting(app); break;
                        case 8: uninstall(app); break;
                        case 9: appInfo(app); break;
                    }
                })
                .show();
    }

    private void toggleFavourite(AppEntry app) {
        if (favouriteOrder.contains(app.key())) {
            favouriteOrder.remove(app.key());
            Toast.makeText(this, displayName(app) + " removed from favorites",
                    Toast.LENGTH_SHORT).show();
        } else if (favouriteOrder.size() >= MAX_FAVOURITES) {
            Toast.makeText(this, "Home screen holds 4 apps. Remove one first.",
                    Toast.LENGTH_SHORT).show();
            return;
        } else {
            favouriteOrder.add(app.key());
            Toast.makeText(this, displayName(app) + " added to favorites",
                    Toast.LENGTH_SHORT).show();
        }
        saveFavourites();
        refresh(currentQuery());
    }

    private void toggleBlocked(AppEntry app) {
        Set<String> set = stringSet(KEY_BLOCKED);
        if (set.contains(app.packageName)) {
            set.remove(app.packageName);
            Toast.makeText(this, displayName(app) + " unblocked", Toast.LENGTH_SHORT).show();
        } else {
            set.add(app.packageName);
            Toast.makeText(this, displayName(app) + " blocked", Toast.LENGTH_SHORT).show();
        }
        saveSet(KEY_BLOCKED, set);
        refresh(currentQuery());
    }

    private void toggleHidden(AppEntry app) {
        Set<String> set = stringSet(KEY_HIDDEN);
        if (set.contains(app.packageName)) {
            set.remove(app.packageName);
            Toast.makeText(this, displayName(app) + " unhidden", Toast.LENGTH_SHORT).show();
        } else {
            set.add(app.packageName);
            Toast.makeText(this, displayName(app) + " hidden. Long-press Settings to show.",
                    Toast.LENGTH_SHORT).show();
        }
        saveSet(KEY_HIDDEN, set);
        refresh(currentQuery());
    }

    private void toggleReminder(AppEntry app) {
        Set<String> set = stringSet(KEY_REMINDERS);
        if (set.contains(app.packageName)) {
            set.remove(app.packageName);
            cancelReminder(app);
            Toast.makeText(this, "Time reminder off for " + displayName(app),
                    Toast.LENGTH_SHORT).show();
        } else {
            set.add(app.packageName);
            requestNotificationPermissionIfNeeded();
            Toast.makeText(this, "Time reminder on: 15 min after opening "
                    + displayName(app), Toast.LENGTH_SHORT).show();
        }
        saveSet(KEY_REMINDERS, set);
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private PendingIntent reminderPendingIntent(AppEntry app) {
        Intent intent = new Intent(this, ReminderReceiver.class);
        intent.putExtra("app_name", displayName(app));
        intent.putExtra("package", app.packageName);
        return PendingIntent.getBroadcast(this, app.packageName.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void scheduleReminder(AppEntry app) {
        try {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null) {
                am.set(AlarmManager.RTC_WAKEUP,
                        System.currentTimeMillis() + REMINDER_DELAY_MS,
                        reminderPendingIntent(app));
            }
        } catch (Exception ignored) {
            // Degrade gracefully: no reminder if alarms are unavailable.
        }
    }

    private void cancelReminder(AppEntry app) {
        try {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(reminderPendingIntent(app));
        } catch (Exception ignored) {}
    }

    private void showRenameDialog(AppEntry app) {
        EditText input = new EditText(this);
        input.setText(displayName(app));
        input.setSelection(input.getText().length());
        input.setHint(app.label);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Rename")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty() || name.equals(app.label)) {
                        prefs.edit().remove("rename_" + app.packageName).apply();
                    } else {
                        prefs.edit().putString("rename_" + app.packageName, name).apply();
                    }
                    loadApps();
                    refresh(currentQuery());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showFolderDialog(AppEntry app) {
        List<String> folders = folderNames();
        List<String> options = new ArrayList<>(folders);
        options.add("New folder…");
        String current = folderOf(app);
        if (current != null && !current.isEmpty()) options.add("Remove from folder");
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Move to folder")
                .setItems(options.toArray(new String[0]), (d, which) -> {
                    String choice = options.get(which);
                    if (choice.equals("New folder…")) {
                        showNewFolderDialog(app);
                    } else if (choice.equals("Remove from folder")) {
                        prefs.edit().remove("folder_" + app.packageName).apply();
                        refresh(currentQuery());
                    } else {
                        prefs.edit().putString("folder_" + app.packageName, choice).apply();
                        expandedFolders.add(choice);
                        refresh(currentQuery());
                    }
                })
                .show();
    }

    private void showNewFolderDialog(AppEntry app) {
        EditText input = new EditText(this);
        input.setHint("Folder name");
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("New folder")
                .setView(input)
                .setPositiveButton("Create", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    List<String> folders = folderNames();
                    if (!folders.contains(name)) {
                        folders.add(name);
                        saveFolderNames(folders);
                    }
                    prefs.edit().putString("folder_" + app.packageName, name).apply();
                    expandedFolders.add(name);
                    refresh(currentQuery());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void toggleDistracting(AppEntry app) {
        Set<String> set = Focus.stringSet(this, Focus.K_DISTRACTING);
        if (set.contains(app.packageName)) {
            set.remove(app.packageName);
            Toast.makeText(this, displayName(app) + " not distracting anymore",
                    Toast.LENGTH_SHORT).show();
        } else {
            set.add(app.packageName);
            Toast.makeText(this, displayName(app)
                    + " will be blocked in Strict focus", Toast.LENGTH_SHORT).show();
        }
        Focus.saveSet(this, Focus.K_DISTRACTING, set);
    }

    private void showDailyLimitDialog(AppEntry app) {
        final int[] options = {0, 15, 30, 60, 120};
        String[] labels = {"No limit", "15 minutes", "30 minutes",
                "60 minutes", "120 minutes"};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Daily limit · " + displayName(app))
                .setItems(labels, (d, which) -> {
                    Focus.setDailyLimitMin(this, app.packageName, options[which]);
                    if (options[which] > 0 && !Focus.hasUsageAccess(this)) {
                        Toast.makeText(this,
                                "Grant usage access so Still can measure usage",
                                Toast.LENGTH_LONG).show();
                        try {
                            Focus.openSettingsWindow(this);
                            startActivity(new Intent(
                                    Settings.ACTION_USAGE_ACCESS_SETTINGS));
                        } catch (Exception ignored) {}
                    } else {
                        Toast.makeText(this, options[which] == 0
                                        ? "Daily limit removed"
                                        : "Daily limit: " + options[which] + "m",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void uninstall(AppEntry app) {
        try {
            startActivity(new Intent(Intent.ACTION_DELETE,
                    Uri.parse("package:" + app.packageName)));
        } catch (Exception e) {
            Toast.makeText(this, "Could not uninstall " + displayName(app),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void appInfo(AppEntry app) {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + app.packageName));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open app info", Toast.LENGTH_SHORT).show();
        }
    }

    private void launch(AppEntry app) {
        boolean favourite = favouriteOrder.contains(app.key());
        String focusReason = Focus.launchBlockReason(this, app.packageName, favourite);
        if (focusReason != null) {
            Toast.makeText(this, focusReason, Toast.LENGTH_LONG).show();
            return;
        }
        if (isBlocked(app)) {
            Toast.makeText(this, "Blocked", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        intent.setComponent(new ComponentName(app.packageName, app.className));
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            startActivity(intent);
            if (stringSet(KEY_REMINDERS).contains(app.packageName)) {
                requestNotificationPermissionIfNeeded();
                scheduleReminder(app);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Could not open " + displayName(app),
                    Toast.LENGTH_SHORT).show();
            loadApps();
            refresh(currentQuery());
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean isEnabled(int position) {
            return rows.get(position).type != RowType.HEADER;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView row = convertView instanceof TextView
                    ? (TextView) convertView : new TextView(MainActivity.this);
            Row r = rows.get(position);
            if (r.type == RowType.HEADER) {
                row.setText(r.text);
                row.setTextColor(Color.rgb(110, 110, 110));
                row.setTextSize(13);
                row.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                row.setPadding(0, dp(14), 0, dp(4));
            } else if (r.type == RowType.FOLDER) {
                row.setText(r.text);
                row.setTextColor(Color.WHITE);
                row.setTextSize(18);
                row.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                row.setPadding(0, dp(11), 0, dp(11));
            } else {
                AppEntry app = r.app;
                boolean pinned = favouriteOrder.contains(app.key());
                String text = displayName(app);
                boolean strictLocked = Focus.isStrictFocusPhase(MainActivity.this)
                        && !pinned
                        && (isBlocked(app)
                                || Focus.isDistracting(MainActivity.this,
                                        app.packageName)
                                || Focus.DEFAULT_DISTRACTING
                                        .contains(app.packageName));
                if (strictLocked) text += "  🔒 locked";
                if (isHidden(app)) text += "  (hidden)";
                if (isBlocked(app) && !strictLocked) text += "  (blocked)";
                if (pinned) text += "  ·";
                if (Focus.hasUsageAccess(MainActivity.this)) {
                    long used = Focus.usageMsToday(MainActivity.this, app.packageName);
                    if (used >= 60_000) text += "  ·  " + Focus.formatDuration(used);
                }
                row.setText(text);
                row.setTextColor(strictLocked || isBlocked(app) || isHidden(app)
                        ? Color.rgb(105, 105, 105) : Color.rgb(215, 215, 215));
                row.setTextSize(18);
                row.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                row.setPadding(r.indented ? dp(24) : 0, dp(11), 0, dp(11));
            }
            return row;
        }
    }
}
