package arpit.morphe.patches.radarbot.premium

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patches.all.misc.fix.changepackageinstaller.changePackageInstallerPatch
import arpit.morphe.patches.macrofactor.signature.signatureHashSpoofPatch
import arpit.morphe.patches.radarbot.shared.Constants.COMPATIBILITY_RADARBOT
import arpit.morphe.util.requireRootMount

/**
 * Early return block for the premium getter: `true`, unconditionally.
 *
 * Injected at index 0, so the original `s[1] || s[2]` test (and the Play licence / RevenueCat
 * state behind it) is dead code. `v0` is safe to clobber: the method is a static with no
 * parameters and `.locals 3`.
 */
private const val PREMIUM_TRUE_BLOCK = """
    const/4 v0, 0x1
    return v0
"""

/**
 * Unlocks Radarbot premium by forcing the premium getter.
 *
 * Radarbot gates premium on `s[1] || s[2]` inside one static boolean getter, which every
 * feature check calls (paywall, locked map layers, ad removal). Making it return `true`
 * unlocks all of it without touching the licence cache, so nothing is invalidated and no
 * server call changes shape.
 *
 * ## Why root mount is mandatory
 *
 * 9.35.29 is shielded by Play PairIP: `libpairipcore.so` holds a VM that re-checks the
 * install and the licence state, and it is what loads `libheresdk.so` (HERE SDK 4.24.5,
 * which imports `ExecuteProgram` from it). A re-signed sideload dies natively at
 * `libpairipcore.so+0x4a844` (SIGSEGV, `x20=0x54891`, FNV-1a walk over a licence-derived
 * buffer), so the patched build has to be mounted over the genuine Play-signed install to
 * keep the licence state produced at install time.
 *
 * Re-signed builds and plain `install -r` are therefore not supported by design.
 */
@Suppress("unused")
val unlockPremiumPatch = bytecodePatch(
    name = "Unlock Premium (Root)",
    description = "Unlocks all premium features. Requires root: the patched build must " +
        "be mounted over the genuine Play-signed install — a re-signed sideload " +
        "will not work.",
    default = true
) {
    compatibleWith(COMPATIBILITY_RADARBOT)

    availability(requireRootMount)

    dependsOn(
        // Reports the build as a Play Store install (installer package spoof).
        changePackageInstallerPatch(),
        // Keeps GMS/Firebase cert-hash reads pointing at the original signing certificate,
        // which is what a mounted-over-Play-install build needs for attestation.
        signatureHashSpoofPatch,
    )

    execute {
        val premiumGetter = PremiumGetterFingerprint.matchOrNull()?.method
            ?: throw PatchException(
                "Premium getter not found — unsupported Radarbot build? The placeholder " +
                    "($PREMIUM_CLASS_TYPE->$PREMIUM_METHOD_NAME()Z) is version-pinned."
            )

        premiumGetter.addInstructions(0, PREMIUM_TRUE_BLOCK)
    }
}
