package app.kingd2n.extension.updater;

import android.app.Activity;
import android.app.Fragment;
import android.app.FragmentManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.util.Log;

/**
 * Adds "Check for updates" at the top of the Morphe settings of YouTube and YouTube Music.
 * <p>
 * The Morphe settings are a {@link PreferenceFragment} shown in an app activity opened with the
 * data "morphe_settings_intent". When such an activity resumes, the entry is added to the main
 * screen of that fragment, so nothing of the Morphe patches has to be changed.
 */
@SuppressWarnings("deprecation")
final class SettingsEntry {

    /** Data of the intent that opens the Morphe settings (BaseActivityHook.MORPHE_SETTINGS_INTENT). */
    private static final String MORPHE_SETTINGS_INTENT = "morphe_settings_intent";

    /** The fragment is committed when the activity is created and may need a moment. */
    private static final int MAX_TRIES = 15;
    private static final long RETRY_DELAY_MS = 200;

    /** Above the Morphe entries, which use orders from about -1000 up. */
    private static final int ORDER = -100_000;

    private SettingsEntry() {
    }

    static void onActivityResumed(Activity activity, Handler handler) {
        try {
            Intent intent = activity.getIntent();
            if (intent == null || !MORPHE_SETTINGS_INTENT.equals(intent.getDataString())) return;
            tryAdd(activity, handler, 0);
        } catch (Throwable t) {
            Log.e(UpdateChecker.TAG, "Failed to add the settings entry", t);
        }
    }

    private static void tryAdd(Activity activity, Handler handler, int attempt) {
        try {
            if (activity.isFinishing() || activity.isDestroyed()) return;

            PreferenceFragment fragment = findFragment(activity);
            PreferenceScreen screen = fragment == null ? null : fragment.getPreferenceScreen();
            if (screen == null) {
                if (attempt < MAX_TRIES && handler != null) {
                    handler.postDelayed(() -> tryAdd(activity, handler, attempt + 1), RETRY_DELAY_MS);
                }
                return;
            }

            boolean icons = false;
            for (int i = 0; i < screen.getPreferenceCount(); i++) {
                Preference p = screen.getPreference(i);
                if (p instanceof CheckPreference) return; // Already added.
                if (p.getIcon() != null) icons = true;
            }

            CheckPreference entry = new CheckPreference(activity);
            // Keeps the title in line with the other entries when they show icons.
            if (icons && Build.VERSION.SDK_INT >= 26) entry.setIconSpaceReserved(true);
            screen.addPreference(entry);
        } catch (Throwable t) {
            Log.e(UpdateChecker.TAG, "Failed to add the settings entry", t);
        }
    }

    private static PreferenceFragment findFragment(Activity activity) {
        FragmentManager manager = activity.getFragmentManager();
        if (Build.VERSION.SDK_INT >= 26) {
            for (Fragment f : manager.getFragments()) {
                if (f instanceof PreferenceFragment) return (PreferenceFragment) f;
            }
        }
        int id = activity.getResources().getIdentifier("morphe_settings_fragments", "id", activity.getPackageName());
        if (id != 0) {
            Fragment f = manager.findFragmentById(id);
            if (f instanceof PreferenceFragment) return (PreferenceFragment) f;
        }
        return null;
    }

    /**
     * "Check for updates": shows the installed build, and on tap checks the latest release right away.
     */
    static final class CheckPreference extends Preference {
        private final UpdateChecker.Texts texts = new UpdateChecker.Texts();
        private boolean busy;

        CheckPreference(Activity activity) {
            super(activity);
            setPersistent(false);
            setOrder(ORDER);
            setTitle(texts.settingsTitle());
            setSummary(summary(activity));
            setOnPreferenceClickListener(preference -> {
                if (busy) return true;
                busy = true;
                setSummary(texts.checking());
                UpdateChecker.checkNow(activity, () -> {
                    busy = false;
                    setSummary(summary(activity));
                });
                return true;
            });
        }

        private String summary(Context context) {
            return texts.settingsSummary(UpdateChecker.installedBuild(context), UpdateChecker.getRepository());
        }
    }
}
