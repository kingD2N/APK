package app.kingd2n.patches.defaults

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.returnEarly

private const val EXTENSION_CLASS = "Lapp/kingd2n/extension/defaults/MorpheDefaults;"
private const val PROVIDER_CLASS = "app.kingd2n.extension.defaults.DefaultsProvider"

/** Dipanggil di awal Application.onCreate milik app (jalan juga saat APK di-mount root). */
private const val APPLICATION_HOOK = "$EXTENSION_CLASS->onApplicationCreate(Landroid/content/Context;)V"

/**
 * Menyisipkan panggilan [call] di awal onCreate kelas Application dari manifest, atau superclass
 * pertama di dalam app yang mendeklarasikannya.
 *
 * Perlu untuk mount root: APK di-mount di atas stok, jadi sistem hanya mengenal manifest stok dan
 * tidak pernah membuat content provider yang ditambahkan patch ini.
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

private fun qualifiedName(packageName: String, name: String?): String? = when {
    name.isNullOrEmpty() -> null
    name.startsWith(".") -> packageName + name
    !name.contains('.') -> "$packageName.$name"
    else -> name
}

private const val PKG_YOUTUBE = "com.google.android.youtube"
private const val PKG_YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"

// Setelan Morphe yang diekspor kingD2N (format Setting.exportToJson / Import). Satu berkas per app.
private const val YOUTUBE_JSON = "/defaults/youtube.json"
private const val YOUTUBE_MUSIC_JSON = "/defaults/youtubemusic.json"

private val COMPATIBILITY_YOUTUBE = Compatibility(
    name = "YouTube",
    packageName = PKG_YOUTUBE,
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF0033,
)

private val COMPATIBILITY_YOUTUBE_MUSIC = Compatibility(
    name = "YouTube Music",
    packageName = PKG_YOUTUBE_MUSIC,
    apkFileType = ApkFileType.APK,
    appIconColor = 0xFF0033,
)

private object DefaultsJson {
    private fun read(resource: String): String {
        val text = javaClass.getResourceAsStream(resource)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: throw PatchException("$resource is missing from the patch bundle")
        // Satu baris: string JSON tidak boleh mengandung line break mentah, jadi semua line break
        // dan indentasi setelahnya pasti di luar string.
        return text.trim().replace(Regex("\\r?\\n\\s*"), "")
    }

    /**
     * {"<pkg youtube>": {...setelan...}, "<pkg music>": {...setelan...}}.
     * Nilai tiap paket adalah objek JSON valid (isi berkas resource), jadi penggabungan string ini
     * tetap JSON valid. Ekstensi memilih bagiannya sesuai nama paket saat runtime.
     */
    fun combined(): String {
        val yt = read(YOUTUBE_JSON)
        val ytm = read(YOUTUBE_MUSIC_JSON)
        if (!yt.startsWith("{") || !ytm.startsWith("{")) {
            throw PatchException("A bundled defaults resource is not a JSON object")
        }
        return "{\"$PKG_YOUTUBE\":$yt,\"$PKG_YOUTUBE_MUSIC\":$ytm}"
    }
}

/**
 * returnEarly() menaruh nilai ke const-string smali apa adanya, jadi kutip, backslash, line break,
 * dan karakter non-ASCII (regex CJK pada setelan lirik) harus di-escape dulu.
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
    description = "Applies kingD2N's exported Morphe settings as the defaults the first time the " +
        "app runs after a fresh install. Settings are never touched again afterwards, so your own " +
        "later changes are kept. YouTube and YouTube Music each get their own set.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE, COMPATIBILITY_YOUTUBE_MUSIC)

    extendWith("extensions/defaults.mpe")

    execute {
        // JSON gabungan kedua app dibaca ekstensi (dipilih per paket).
        Fingerprint(definingClass = EXTENSION_CLASS, name = "getDefaults")
            .method.returnEarly(smaliString(DefaultsJson.combined()))
    }

    finalize {
        // Content provider dibuat Android saat proses app mulai, sebelum activity mana pun, jadi
        // ekstensi jalan tanpa menghook kode app. Di finalize supaya nama paket sudah final bila
        // patch lain mengubahnya.
        resourceXml("AndroidManifest.xml").use { manifest ->
            val packageName = manifest.root.attribute("package")
                ?: throw PatchException("The manifest has no package name")
            val application = manifest.elements("application").firstOrNull()
                ?: throw PatchException("The manifest has no application element")

            // Mount root: provider di bawah tidak dikenal sistem, hook Application yang menjalankan ekstensi.
            val applicationName = qualifiedName(packageName, application.attribute("android:name"))
            if (!hookApplicationOnCreate(applicationName, APPLICATION_HOOK)) {
                println("WARNING: Ingres default settings: no Application.onCreate to hook ($applicationName), " +
                    "the defaults only apply when the APK is installed, not root-mounted")
            }

            val authority = "$packageName.kingd2n.defaults"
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
