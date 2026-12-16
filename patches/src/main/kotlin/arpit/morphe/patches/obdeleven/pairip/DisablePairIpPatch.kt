package arpit.morphe.patches.obdeleven.pairip

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstructions
import app.morphe.patcher.patch.bytecodePatch
import arpit.morphe.patches.obdeleven.shared.Constants.COMPATIBILITY_OBDELEVEN_BASIC

/**
 * `com.pairip.application.Application` calls this from `attachBaseContext`, and
 * `com.pairip.licensecheck.LicenseContentProvider.onCreate` calls it again for the isolated
 * licensing process.
 */
private object PairIpCheckLicenseFingerprint : Fingerprint(
    definingClass = "Lcom/pairip/licensecheck/LicenseClient;",
    name = "checkLicense",
    parameters = listOf("Landroid/content/Context;"),
    returnType = "V",
)

/**
 * Disables PairIP's license check in the legacy OBDeleven app.
 *
 * The manifest points at `com.pairip.application.Application`, which runs
 * `LicenseClient.checkLicense(context)` before `super.attachBaseContext(...)`. The check talks to
 * the Play licensing service and compares the installed signature with the one baked into
 * `LicenseClient.licensePubKey`, so a patched, re-signed build is reported as not licensed and the
 * app shuts itself down (the retries and the shutdown timer live inside that method).
 *
 * Purely the licence wrapper: PairIP's VM only guards a handful of unrelated framework/activity
 * methods here, so dex edits elsewhere (the subscription mapper) are unaffected.
 */
@Suppress("unused")
val disablePairIpPatch = bytecodePatch(
    name = "Disable PairIP license check",
    description = "Stops PairIP's licensing wrap from checking the APK signature, so a patched " +
        "(re-signed) build keeps running instead of shutting itself down.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_OBDELEVEN_BASIC)

    execute {
        // `.locals` stays declared; the method returns nothing, so no register is touched.
        PairIpCheckLicenseFingerprint.method.replaceInstructions(0, "return-void")
    }
}
