package app.kingd2n.extension.updater;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the release information and decides whether it is an update.
 * Plain Java (no Android classes besides org.json), so it can be tested on a desktop JVM.
 */
final class Releases {

    /**
     * Release asset names written by the build workflow, such as
     * "YouTube-21.47.483-Morphe-2.5.0-dev.7-ROOT.apk", "YouTube-21.49.127-SECONDARY-Morphe-2.6.0-dev.11-ROOT.apk"
     * or "YouTube-Music-9.47.52-Morphe-2.5.0-dev.7-ROOT.apk".
     * Group 1 is the app, group 2 the app version (with a build suffix such as -SECONDARY),
     * group 3 the Morphe patches version.
     */
    private static final Pattern ASSET = Pattern.compile(
            "^(.+?)-(\\d+(?:\\.\\d+)+(?:-[A-Z]+)?)-Morphe-v?(.+?)-ROOT\\.apk$");

    /**
     * Morphe patches versions, such as "2.5.0" or "2.5.0-dev.7".
     */
    private static final Pattern PATCHES_VERSION = Pattern.compile("^v?(\\d+)\\.(\\d+)\\.(\\d+)(?:-dev\\.(\\d+))?$");

    private Releases() {
    }

    /**
     * A build of the app in the latest release.
     */
    static final class Build {
        /** File name of the APK in the release. */
        final String asset;
        /** App version, such as 21.47.483. */
        final String version;
        /** Morphe patches version, such as 2.5.0-dev.7, or null if unknown. */
        final String patches;
        /** Release page. */
        final String pageUrl;
        /** Direct download of the APK, or null if unknown. */
        final String downloadUrl;

        Build(String asset, String version, String patches, String pageUrl, String downloadUrl) {
            this.asset = asset;
            this.version = version;
            this.patches = patches;
            this.pageUrl = pageUrl;
            this.downloadUrl = downloadUrl;
        }

        /** Version as shown to the user, such as "21.47.483 (Morphe 2.5.0-dev.7)". */
        String display() {
            return patches == null ? version : version + " (Morphe " + patches + ")";
        }
    }

    /**
     * The installed build.
     */
    static final class Installed {
        /** File name of the installed APK in its release, or null if the patch was applied without it. */
        final String asset;
        /** App name as used in the asset names, such as "YouTube-Music", or null if unknown. */
        final String appKey;
        final String version;
        final String patches;

        private Installed(String asset, String appKey, String version, String patches) {
            this.asset = asset;
            this.appKey = appKey;
            this.version = version;
            this.patches = patches;
        }

        /**
         * @param asset         The release asset name set by the patch, or empty.
         * @param packageName   Package name of the app.
         * @param versionName   Version name of the installed app, used if the asset name is unknown.
         */
        static Installed of(String asset, String packageName, String versionName) {
            Matcher m = asset == null ? null : ASSET.matcher(asset.trim());
            if (m != null && m.matches()) {
                return new Installed(asset.trim(), m.group(1), m.group(2), m.group(3));
            }
            return new Installed(null, appKeyOf(packageName), versionName, null);
        }

        String display() {
            return patches == null ? String.valueOf(version) : version + " (Morphe " + patches + ")";
        }
    }

    /**
     * App names used in the asset names for apps patched without a known asset name.
     */
    static String appKeyOf(String packageName) {
        if ("com.google.android.youtube".equals(packageName)) return "YouTube";
        if ("com.google.android.apps.youtube.music".equals(packageName)) return "YouTube-Music";
        return null;
    }

    /**
     * Reads update.json, which the build workflow uploads to every release:
     * <pre>
     * { "url": "release page", "apps": { "package.name": { "asset": "...", "version": "...", "url": "download" } } }
     * </pre>
     *
     * @return The build of the app, or null if the release has none.
     */
    static Build fromUpdateJson(String json, String packageName) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject apps = root.optJSONObject("apps");
        JSONObject app = apps == null ? null : apps.optJSONObject(packageName);
        if (app == null) return null;

        String asset = app.optString("asset", "");
        if (asset.isEmpty()) return null;

        Matcher m = ASSET.matcher(asset);
        String version = app.optString("version", "");
        String patches = app.optString("patches", "");
        if (m.matches()) {
            if (version.isEmpty()) version = m.group(2);
            if (patches.isEmpty()) patches = m.group(3);
        }
        if (version.isEmpty()) return null;
        if (patches.startsWith("v")) patches = patches.substring(1);

        String page = root.optString("url", "");
        String download = app.optString("url", "");
        return new Build(asset, version, patches.isEmpty() ? null : patches,
                page.isEmpty() ? null : page, download.isEmpty() ? null : download);
    }

    /**
     * Reads the GitHub API answer for the latest release, for releases made before update.json existed.
     *
     * @return The build of the app, or null if the release has none.
     */
    static Build fromApiRelease(String json, String appKey) throws Exception {
        if (appKey == null) return null;
        JSONObject release = new JSONObject(json);
        String page = release.optString("html_url", "");
        JSONArray assets = release.optJSONArray("assets");
        if (assets == null) return null;

        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null) continue;
            String name = a.optString("name", "");
            Matcher m = ASSET.matcher(name);
            if (!m.matches() || !appKey.equals(m.group(1))) continue;

            String download = a.optString("browser_download_url", "");
            return new Build(name, m.group(2), m.group(3),
                    page.isEmpty() ? null : page, download.isEmpty() ? null : download);
        }
        return null;
    }

    /**
     * Whether the latest build is an update of the installed one.
     * A build of an older app version, or of the same app version with older or unknown patches, is not.
     */
    static boolean isUpdate(Installed installed, Build latest) {
        if (latest == null) return false;
        if (installed.asset != null && installed.asset.equals(latest.asset)) return false;

        int app = compareAppVersions(latest.version, installed.version);
        if (app != 0) return app > 0;

        // Same app version: only newer patches count.
        if (installed.patches == null || latest.patches == null) return false;
        Integer patches = comparePatchesVersions(latest.patches, installed.patches);
        return patches == null ? !latest.patches.equals(installed.patches) : patches > 0;
    }

    /**
     * Compares dotted version numbers such as 21.47.483 and 21.5.1. Text after the numbers is ignored.
     */
    static int compareAppVersions(String a, String b) {
        int[] x = numbers(a);
        int[] y = numbers(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0;
            int q = i < y.length ? y[i] : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    /**
     * Compares Morphe patches versions. A dev release comes before the stable release of the same version.
     *
     * @return The comparison, or null if a version can't be read.
     */
    static Integer comparePatchesVersions(String a, String b) {
        long[] x = patchesVersion(a);
        long[] y = patchesVersion(b);
        if (x == null || y == null) return null;
        for (int i = 0; i < x.length; i++) {
            if (x[i] != y[i]) return x[i] < y[i] ? -1 : 1;
        }
        return 0;
    }

    private static long[] patchesVersion(String version) {
        Matcher m = PATCHES_VERSION.matcher(version == null ? "" : version.trim());
        if (!m.matches()) return null;
        long dev = m.group(4) == null ? Long.MAX_VALUE : Long.parseLong(m.group(4));
        return new long[]{Long.parseLong(m.group(1)), Long.parseLong(m.group(2)), Long.parseLong(m.group(3)), dev};
    }

    private static int[] numbers(String version) {
        if (version == null) return new int[0];
        String s = version.trim();
        int end = 0;
        while (end < s.length() && (Character.isDigit(s.charAt(end)) || s.charAt(end) == '.')) end++;
        String[] parts = s.substring(0, end).split("\\.");
        int count = 0;
        int[] result = new int[parts.length];
        for (String part : parts) {
            if (part.isEmpty()) continue;
            try {
                result[count++] = Integer.parseInt(part);
            } catch (NumberFormatException e) {
                break;
            }
        }
        int[] trimmed = new int[count];
        System.arraycopy(result, 0, trimmed, 0, count);
        return trimmed;
    }
}
