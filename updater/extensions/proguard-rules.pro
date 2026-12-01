# R8 rules for the extension (applied in settings.gradle.kts).

-dontobfuscate
-dontoptimize
-keepattributes *

# The patch looks up UpdateChecker.getRepository() / getReleaseAsset() by name and the manifest
# names UpdateProvider, so nothing may be renamed, inlined or removed.
-keep class app.kingd2n.extension.** {
    *;
}
