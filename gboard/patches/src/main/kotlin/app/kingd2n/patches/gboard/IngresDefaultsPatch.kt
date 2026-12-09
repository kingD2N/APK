package app.kingd2n.patches.gboard

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.returnEarly

private const val EXTENSION_CLASS = "Lapp/kingd2n/extension/gboarddefaults/GboardDefaults;"
private const val PROVIDER_CLASS = "app.kingd2n.extension.gboarddefaults.DefaultsProvider"

/**
 * Backup exported by Gboard Patches (Backup & Restore), without device-specific secrets, plus
 * a section "ingresGboardSettings" with Gboard's own settings (see GboardDefaults).
 */
private const val DEFAULTS_RESOURCE = "/gboard/ingres-defaults.json"
private const val BACKUP_FORMAT = "\"gboard.patches.backup\""

private val COMPATIBILITY_GBOARD = Compatibility(
    name = "Gboard",
    packageName = "com.google.android.inputmethod.latin",
    apkFileType = ApkFileType.APK,
    appIconColor = 0x1A73E8,
)

private object DefaultsJson {
    fun load(): String {
        val text = javaClass.getResourceAsStream(DEFAULTS_RESOURCE)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: throw PatchException("$DEFAULTS_RESOURCE is missing from the patch bundle")
        if (!text.contains(BACKUP_FORMAT)) {
            throw PatchException("$DEFAULTS_RESOURCE is not a Gboard Patches backup")
        }
        // One line: JSON strings cannot hold raw line breaks, so the line breaks and the
        // indentation after them are all outside strings.
        return text.trim().replace(Regex("\\r?\\n\\s*"), "")
    }
}

/**
 * returnEarly() puts the value into a smali const-string as it is, so quotes, backslashes,
 * line breaks and non-ASCII characters (the emoji of the top row slots) must be escaped first.
 */
private fun smaliString(value: String): String = buildString(value.length + 64) {
    for (c in value) {
        when {
            c == '\\' -> append("\\\\")
            c == '"' -> append("\\\"")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c.code < 0x20 || c.code > 0x7e -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
    }
}

@Suppress("unused")
val ingresDefaultsPatch = patch(
    name = "Ingres default settings",
    description = "Restores the bundled Gboard Patches settings and Gboard settings the first " +
        "time Gboard starts with empty Gboard Patches settings. Settings made by the user are " +
        "never overwritten. " +
        "Needs the Gboard Patches bundle (Backup & Restore).",
    default = true,
) {
    compatibleWith(COMPATIBILITY_GBOARD)

    extendWith("extensions/gboarddefaults.mpe")

    execute {
        Fingerprint(definingClass = EXTENSION_CLASS, name = "getDefaults")
            .method.returnEarly(smaliString(DefaultsJson.load()))
    }

    finalize {
        // A content provider is created by Android on app start, before the application
        // and the keyboard service, so no method of the app has to be hooked.
        // Done in finalize so the package name is final if another patch changes it.
        resourceXml("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.root.attribute("package")
                ?: throw PatchException("The manifest has no package name")
            val application = manifest.elements("application").firstOrNull()
                ?: throw PatchException("The manifest has no application element")

            val authority = "$packageName.kingd2n.gboarddefaults"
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
