package app.kingd2n.extension.updater;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Checks the latest GitHub release of the build repository when the app is opened,
 * and if it holds a newer build of this app, shows a dialog and a notification that open the release page.
 * <p>
 * The release is read from its update.json asset (no rate limit), or from the GitHub API
 * for releases that don't have one.
 */
@SuppressWarnings("unused")
public final class UpdateChecker {

    static final String TAG = "kingD2N-Updater";

    private static final String PREFS = "kingd2n_updater";
    private static final String KEY_SKIPPED = "skipped_asset";
    private static final String KEY_NOTIFIED = "notified_asset";
    private static final String KEY_DIALOG_ASSET = "dialog_asset";
    private static final String KEY_DIALOG_TIME = "dialog_time";

    private static final String CHANNEL_ID = "kingd2n_updates";
    private static final int NOTIFICATION_ID = 0x6B32_4E01;

    /** Checks while the app stays open. */
    private static final long CHECK_INTERVAL_MS = 3 * 60 * 60 * 1000L;
    /** Retry after a failed check (no network, GitHub down). */
    private static final long RETRY_INTERVAL_MS = 15 * 60 * 1000L;
    /** The dialog for the same build is shown again after "Later" once this has passed. */
    private static final long DIALOG_INTERVAL_MS = 24 * 60 * 60 * 1000L;
    /** Lets the app finish starting before the check. */
    private static final long START_DELAY_MS = 4000;

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    private static boolean installed;
    private static volatile boolean checking;
    private static volatile long lastCheck;
    private static WeakReference<Activity> resumedActivity = new WeakReference<>(null);
    private static Handler mainHandler;

    private UpdateChecker() {
    }

    /**
     * The value is replaced during patching (patch option "repository").
     */
    public static String getRepository() {
        return "kingD2N/APK";
    }

    /**
     * The value is replaced during patching (patch option "releaseAsset").
     */
    public static String getReleaseAsset() {
        return "";
    }

    /**
     * Called by the patch at the start of the app's Application.onCreate. This is what starts the
     * checker when the APK is root-mounted over the stock app, as the system then never creates
     * {@link UpdateProvider} (it only knows the stock manifest). When both run, the second call does nothing.
     */
    public static void onApplicationCreate(Context context) {
        try {
            install(context);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to start the update checker", t);
        }
    }

    static synchronized void install(Context context) {
        if (installed) return;

        Context app = context instanceof Application ? context : context.getApplicationContext();
        if (!(app instanceof Application)) {
            Log.w(TAG, "No application context, update checks are off");
            return;
        }
        installed = true;
        mainHandler = new Handler(Looper.getMainLooper());
        ((Application) app).registerActivityLifecycleCallbacks(new ActivityCallbacks());
    }

    private static final class ActivityCallbacks implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityResumed(Activity activity) {
            resumedActivity = new WeakReference<>(activity);
            maybeCheck(activity.getApplicationContext());
            // "Check for updates" in the Morphe settings
            SettingsEntry.onActivityResumed(activity, mainHandler);
        }

        @Override
        public void onActivityPaused(Activity activity) {
            if (resumedActivity.get() == activity) resumedActivity = new WeakReference<>(null);
        }

        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
        }

        @Override
        public void onActivityStarted(Activity activity) {
        }

        @Override
        public void onActivityStopped(Activity activity) {
        }

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(Activity activity) {
        }
    }

    private static void maybeCheck(Context context) {
        final long now = SystemClock.elapsedRealtime();
        if (checking || (lastCheck != 0 && now - lastCheck < CHECK_INTERVAL_MS)) return;
        checking = true;
        lastCheck = now;

        mainHandler.postDelayed(() -> new Thread(() -> runCheck(context), "kingD2N-update-check").start(),
                START_DELAY_MS);
    }

    private static void runCheck(Context context) {
        try {
            final Update update = findUpdate(context);
            if (update != null) {
                mainHandler.post(() -> {
                    try {
                        onUpdateFound(context, update);
                    } catch (Throwable t) {
                        Log.e(TAG, "Failed to show the update", t);
                    }
                });
            }
        } catch (Throwable t) {
            Log.i(TAG, "Update check failed: " + t);
            lastCheck = SystemClock.elapsedRealtime() - CHECK_INTERVAL_MS + RETRY_INTERVAL_MS;
        } finally {
            checking = false;
        }
    }

    private static final class Update {
        final String appName;
        final Releases.Installed installed;
        final Releases.Build latest;
        final String pageUrl;

        Update(String appName, Releases.Installed installed, Releases.Build latest, String pageUrl) {
            this.appName = appName;
            this.installed = installed;
            this.latest = latest;
            this.pageUrl = pageUrl;
        }
    }

    /**
     * The installed build, as the releases name it.
     */
    static Releases.Installed installedBuild(Context context) {
        final String packageName = context.getPackageName();
        String versionName = null;
        try {
            versionName = context.getPackageManager().getPackageInfo(packageName, 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return Releases.Installed.of(getReleaseAsset(), packageName, versionName);
    }

    private static Update findUpdate(Context context) throws Exception {
        final String repository = getRepository();
        final String packageName = context.getPackageName();

        Releases.Installed installed = installedBuild(context);
        if (installed.version == null) return null;

        Releases.Build latest;
        String json = httpGet("https://github.com/" + repository + "/releases/latest/download/update.json", false);
        if (json != null) {
            latest = Releases.fromUpdateJson(json, packageName);
        } else {
            // Release without update.json.
            json = httpGet("https://api.github.com/repos/" + repository + "/releases/latest", true);
            latest = json == null ? null : Releases.fromApiRelease(json, installed.appKey);
        }

        if (!Releases.isUpdate(installed, latest)) {
            Log.d(TAG, "No update. Installed: " + installed.display());
            return null;
        }

        String page = latest.pageUrl != null ? latest.pageUrl : "https://github.com/" + repository + "/releases/latest";
        String appName = String.valueOf(context.getApplicationInfo().loadLabel(context.getPackageManager()));
        Log.i(TAG, "Update: " + installed.display() + " -> " + latest.display());
        return new Update(appName, installed, latest, page);
    }

    /**
     * @return The response body, or null for 404.
     */
    private static String httpGet(String url, boolean githubApi) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "kingD2N-updater");
            if (githubApi) {
                connection.setRequestProperty("Accept", "application/vnd.github+json");
            }

            final int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null;
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code + " for " + url);

            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    if (out.size() > MAX_RESPONSE_BYTES) throw new IOException("Response too large: " + url);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void onUpdateFound(Context context, Update update) {
        final SharedPreferences prefs = prefs(context);
        final String asset = update.latest.asset;
        if (asset.equals(prefs.getString(KEY_SKIPPED, ""))) return;

        final long now = System.currentTimeMillis();
        final boolean dialogDue = !asset.equals(prefs.getString(KEY_DIALOG_ASSET, ""))
                || now - prefs.getLong(KEY_DIALOG_TIME, 0) >= DIALOG_INTERVAL_MS;

        Activity activity = resumedActivity.get();
        if (dialogDue && activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            prefs.edit().putString(KEY_DIALOG_ASSET, asset).putLong(KEY_DIALOG_TIME, now).apply();
            showDialog(activity, update);
        } else {
            // App in the background, or the dialog was answered with "Later" recently.
            notifyOnce(context, update);
        }
    }

    /**
     * Checks right away, for the "Check for updates" entry in the settings. Unlike the automatic
     * check it ignores the check interval and a skipped build, and also tells when there is no update.
     *
     * @param onDone Run on the main thread when the check is over, before any dialog.
     */
    static void checkNow(Activity activity, Runnable onDone) {
        final Handler handler = mainHandler != null ? mainHandler : new Handler(Looper.getMainLooper());
        final Texts texts = new Texts();
        if (checking) {
            Toast.makeText(activity, texts.alreadyChecking(), Toast.LENGTH_SHORT).show();
            if (onDone != null) onDone.run();
            return;
        }
        checking = true;
        final Context app = activity.getApplicationContext();

        new Thread(() -> {
            Update update = null;
            Throwable error = null;
            try {
                update = findUpdate(app);
                lastCheck = SystemClock.elapsedRealtime();
            } catch (Throwable t) {
                error = t;
                Log.i(TAG, "Update check failed: " + t);
            } finally {
                checking = false;
            }
            final Update found = update;
            final Throwable failure = error;
            handler.post(() -> {
                try {
                    if (onDone != null) onDone.run();
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (found != null) {
                        prefs(app).edit().putString(KEY_DIALOG_ASSET, found.latest.asset)
                                .putLong(KEY_DIALOG_TIME, System.currentTimeMillis()).apply();
                        showDialog(activity, found);
                    } else if (failure != null) {
                        dialogBuilder(activity)
                                .setTitle(texts.checkFailedTitle())
                                .setMessage(texts.checkFailed(failure))
                                .setPositiveButton(android.R.string.ok, null)
                                .show();
                    } else {
                        String appName = String.valueOf(app.getApplicationInfo().loadLabel(app.getPackageManager()));
                        dialogBuilder(activity)
                                .setTitle(texts.upToDateTitle())
                                .setMessage(texts.upToDate(appName, installedBuild(app), getRepository()))
                                .setPositiveButton(android.R.string.ok, null)
                                .setNeutralButton(texts.open(), (dialog, which) -> openUrl(activity,
                                        "https://github.com/" + getRepository() + "/releases/latest"))
                                .show();
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to show the check result", t);
                }
            });
        }, "kingD2N-update-check").start();
    }

    private static AlertDialog.Builder dialogBuilder(Activity activity) {
        final boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return new AlertDialog.Builder(activity, night
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }

    private static void showDialog(Activity activity, Update update) {
        final Context app = activity.getApplicationContext();
        final Texts texts = new Texts();

        dialogBuilder(activity)
                .setTitle(texts.dialogTitle())
                .setMessage(texts.dialogMessage(update, getRepository()))
                .setPositiveButton(texts.open(), (dialog, which) -> {
                    cancelNotification(app);
                    openUrl(activity, update.pageUrl);
                })
                .setNegativeButton(texts.later(), (dialog, which) -> notifyOnce(app, update))
                .setNeutralButton(texts.skip(), (dialog, which) -> {
                    prefs(app).edit().putString(KEY_SKIPPED, update.latest.asset).apply();
                    cancelNotification(app);
                })
                .setOnCancelListener(dialog -> notifyOnce(app, update))
                .show();
    }

    private static Intent viewIntent(String url) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    private static void openUrl(Activity activity, String url) {
        try {
            activity.startActivity(viewIntent(url));
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "No app to open " + url);
        }
    }

    /**
     * Posts the notification once per build.
     */
    @SuppressWarnings("deprecation")
    private static void notifyOnce(Context context, Update update) {
        try {
            final SharedPreferences prefs = prefs(context);
            final String asset = update.latest.asset;
            if (asset.equals(prefs.getString(KEY_NOTIFIED, "")) || asset.equals(prefs.getString(KEY_SKIPPED, ""))) {
                return;
            }
            if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                return;
            }

            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager == null) return;

            final Texts texts = new Texts();
            Notification.Builder builder;
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(new NotificationChannel(
                        CHANNEL_ID, texts.channelName(), NotificationManager.IMPORTANCE_DEFAULT));
                builder = new Notification.Builder(context, CHANNEL_ID);
            } else {
                builder = new Notification.Builder(context);
            }

            PendingIntent open = PendingIntent.getActivity(context, 0,
                    viewIntent(update.pageUrl).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            final String text = texts.notificationText(update);
            builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(texts.notificationTitle(update))
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(open)
                    .setAutoCancel(true);

            manager.notify(NOTIFICATION_ID, builder.build());
            prefs.edit().putString(KEY_NOTIFIED, asset).apply();
        } catch (Throwable t) {
            Log.e(TAG, "Failed to post the update notification", t);
        }
    }

    private static void cancelNotification(Context context) {
        try {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) manager.cancel(NOTIFICATION_ID);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Indonesian if the app language is Indonesian, otherwise English.
     */
    static final class Texts {
        private final boolean id;

        Texts() {
            String language = Locale.getDefault().getLanguage();
            id = "in".equals(language) || "id".equals(language);
        }

        String dialogTitle() {
            return id ? "Pembaruan tersedia" : "Update available";
        }

        String dialogMessage(Update u, String repository) {
            return id
                    ? u.appName + " versi baru sudah rilis di " + repository + ".\n\n"
                    + "Terpasang: " + u.installed.display() + "\n"
                    + "Terbaru: " + u.latest.display() + "\n\n"
                    + "Buka halaman rilis untuk mengunduh APK-nya."
                    : "A new " + u.appName + " build is out on " + repository + ".\n\n"
                    + "Installed: " + u.installed.display() + "\n"
                    + "Latest: " + u.latest.display() + "\n\n"
                    + "Open the release page to download the APK.";
        }

        String open() {
            return id ? "Buka rilis" : "Open release";
        }

        String later() {
            return id ? "Nanti" : "Later";
        }

        String skip() {
            return id ? "Lewati versi ini" : "Skip this version";
        }

        String channelName() {
            return id ? "Pembaruan kingD2N" : "kingD2N updates";
        }

        String notificationTitle(Update u) {
            return id ? "Pembaruan " + u.appName + " tersedia" : u.appName + " update available";
        }

        String settingsTitle() {
            return id ? "Cek pembaruan" : "Check for updates";
        }

        String settingsSummary(Releases.Installed installed, String repository) {
            return id
                    ? "Terpasang: " + installed.display() + "\nRilis: " + repository
                    : "Installed: " + installed.display() + "\nReleases: " + repository;
        }

        String checking() {
            return id ? "Memeriksa rilis terbaru…" : "Checking the latest release…";
        }

        String alreadyChecking() {
            return id ? "Sedang memeriksa, tunggu sebentar" : "Already checking, please wait";
        }

        String upToDateTitle() {
            return id ? "Sudah versi terbaru" : "Up to date";
        }

        String upToDate(String appName, Releases.Installed installed, String repository) {
            return id
                    ? appName + " " + installed.display() + " adalah build terbaru di " + repository + "."
                    : appName + " " + installed.display() + " is the latest build on " + repository + ".";
        }

        String checkFailedTitle() {
            return id ? "Gagal memeriksa" : "Check failed";
        }

        String checkFailed(Throwable error) {
            String reason = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
            return id
                    ? "Rilis terbaru tidak bisa dibaca. Periksa koneksi internet lalu coba lagi.\n\n(" + reason + ")"
                    : "The latest release could not be read. Check the internet connection and try again.\n\n(" + reason + ")";
        }

        String notificationText(Update u) {
            return id
                    ? u.latest.display() + " · ketuk untuk membuka halaman rilis"
                    : u.latest.display() + " · tap to open the release page";
        }
    }
}
