package app.kingd2n.patches.updater

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.returnEarly

private const val EXTENSION_CLASS = "Lapp/kingd2n/extension/updater/UpdateChecker;"
private const val PROVIDER_CLASS = "app.kingd2n.extension.updater.UpdateProvider"

/** Called at the start of the app's Application.onCreate (works when the APK is root-mounted). */
private const val APPLICATION_HOOK = "$EXTENSION_CLASS->onApplicationCreate(Landroid/content/Context;)V"

/**
 * Adds a call to [call] at the start of the onCreate of the Application class named in the manifest,
 * or of the first superclass in the app that declares one.
 *
 * Needed for root mounts: the APK is mounted over the stock one, so the system only knows the stock
 * manifest and never creates the content provider this patch adds.
 *
 * @return Whether the hook was added.
 */
private fun hookApplicationOnCreate(applicationName: String?, call: String): Boolean {
    if (applicationName.isNullOrEmpty()) return false
    var type: String? = "L" + applicationName.replace('.', '/') + ";"
    while (type != null) {
        val classDef = classDefByOrNull(type) ?: return false
        val declares = classDef.methods.any {
            it.name == "onCreate" && it.parameterTypes.isEmpty() && it.returnType == "V" && it.implementation != null
        }
        if (declares) {
            mutableClassDefBy(classDef).methods.first {
                it.name == "onCreate" && it.parameterTypes.isEmpty() && it.returnType == "V"
            }.addInstruction(0, "invoke-static { p0 }, $call")
            return true
        }
        type = classDef.superclass
    }
    return false
}

/** Fully qualified Application class name from the manifest value (".App", "App" or "a.b.App"). */
private fun qualifiedName(packageName: String, name: String?): String? = when {
    name.isNullOrEmpty() -> null
    name.startsWith(".") -> packageName + name
    !name.contains('.') -> "$packageName.$name"
    else -> name
}

private val REPOSITORY_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

private val COMPATIBILITY_YOUTUBE = Compatibility(
    name = "YouTube",
    packageName = "com.google.android.youtube",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF0033,
)

private val COMPATIBILITY_YOUTUBE_MUSIC = Compatibility(
    name = "YouTube Music",
    packageName = "com.google.android.apps.youtube.music",
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF0033,
)

@Suppress("unused")
val updateNotifierPatch = patch(
    name = "Update notifier",
    description = "Checks the GitHub releases of the build repository when the app is opened. " +
        "If a newer build is out, a dialog and a notification lead to its release page.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE, COMPATIBILITY_YOUTUBE_MUSIC)

    extendWith("extensions/updater.mpe")

    val repository by stringOption(
        key = "repository",
        default = "kingD2N/APK",
        title = "Repository",
        description = "GitHub repository (owner/name) whose latest release is checked for updates.",
        required = true,
    ) { it != null && REPOSITORY_REGEX.matches(it) }

    val releaseAsset by stringOption(
        key = "releaseAsset",
        default = null,
        title = "Release asset",
        description = "File name of this build in the release, such as " +
            "YouTube-21.47.483-Morphe-2.5.0-dev.7-ROOT.apk. Set by the build workflow. " +
            "If empty, only a newer app version counts as an update.",
    )

    execute {
        // Values the extension reads at runtime.
        Fingerprint(definingClass = EXTENSION_CLASS, name = "getRepository")
            .method.returnEarly(repository!!)
        Fingerprint(definingClass = EXTENSION_CLASS, name = "getReleaseAsset")
            .method.returnEarly(releaseAsset?.trim().orEmpty())
    }

    finalize {
        // A content provider is created by Android on app start, before any activity,
        // so the extension starts without hooking any method of the app.
        // Done in finalize so the package name is final if another patch changes it.
        resourceXml("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.root.attribute("package")
                ?: throw PatchException("The manifest has no package name")
            val application = manifest.elements("application").firstOrNull()
                ?: throw PatchException("The manifest has no application element")

            // Root mount: the provider below is unknown to the system, the Application hook starts the checker.
            val applicationName = qualifiedName(packageName, application.attribute("android:name"))
            if (!hookApplicationOnCreate(applicationName, APPLICATION_HOOK)) {
                println("WARNING: Update notifier: no Application.onCreate to hook ($applicationName), " +
                    "the notifier only runs when the APK is installed, not root-mounted")
            }

            val authority = "$packageName.kingd2n.updater"
            val existing = application.elements("provider").firstOrNull {
                it.attribute("android:name") == PROVIDER_CLASS
            }
            if (existing != null) {
                existing.setAttribute("android:authorities", authority)
            } else {
                application.appendChild("provider") {
                    setAttribute("android:name", PROVIDER_CLASS)
                    setAttribute("android:authorities", authority)
                    setAttribute("android:exported", "false")
                }
            }
        }
    }
}
