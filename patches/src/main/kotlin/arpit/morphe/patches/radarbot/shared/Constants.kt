package arpit.morphe.patches.radarbot.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    /**
     * Radarbot Free (`com.vialsoft.radarbot_free`) — speed-camera and traffic alerts, premium
     * unlocks the navigation, HERE services, offline maps, real-time traffic and the vehicle models.
     *
     * Play ships it as splits, but the patches target the **PairIP-stripped** build: the shipped
     * APK is wrapped by Google's PairIP (`libpairipcore.so` in `config.arm64_v8a`, plus
     * `com.pairip.*` in `classes.dex`) and any re-signed build is killed natively in
     * `ExecuteProgram` before app code runs. Run the APKS through RePairip first
     * (`java -jar RePairip.jar -i app.apks`, then `-t pairip.json` with a runtime capture), which
     * produces a single merged APK with the VM layer gone — that is the APK these patches take.
     * PairIP's native libraries need `disablePairIpNativeGuardsPatch` on top, otherwise the HERE SDK
     * faults inside `dlopen`.
     */
    val COMPATIBILITY_RADARBOT = Compatibility(
        name = "Radarbot",
        packageName = "com.vialsoft.radarbot_free",
        apkFileType = ApkFileType.APK,
        appIconColor = 0xC8102E,
        targets = listOf(
            AppTarget(
                // versionName of the 9.35.31 install (versionCode 449, targetSdk 36).
                version = "9.35.31"
            )
        )
    )
}
