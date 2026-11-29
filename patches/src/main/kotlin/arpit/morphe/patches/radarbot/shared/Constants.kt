package arpit.morphe.patches.radarbot.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    /**
     * Radarbot (`com.vialsoft.radarbot_free`), free flavour with in-app premium.
     *
     * Play distributes it as base + split_config.arm64_v8a + split_config.xxhdpi, so the
     * base APK alone is not installable — same container shape as the other apps here.
     *
     * 9.35.29 is versionCode 447. Each Radarbot release re-obfuscates the premium class
     * (`q69` in this build) and re-shields the dex with Play PairIP, so the target list is
     * pinned per version: a new version needs its own [AppTarget] and its own fingerprint
     * check, never a version range.
     */
    val COMPATIBILITY_RADARBOT = Compatibility(
        name = "Radarbot",
        packageName = "com.vialsoft.radarbot_free",
        apkFileType = ApkFileType.APKS,
        appIconColor = 0x1B5E20,
        targets = listOf(
            AppTarget(
                version = "9.35.29"
            )
        )
    )
}
