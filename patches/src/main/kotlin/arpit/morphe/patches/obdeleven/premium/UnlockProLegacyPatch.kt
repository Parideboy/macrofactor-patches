package arpit.morphe.patches.obdeleven.premium

import app.morphe.patcher.patch.bytecodePatch
import arpit.morphe.patches.obdeleven.shared.Constants.COMPATIBILITY_OBDELEVEN_BASIC
import arpit.morphe.patches.obdeleven.shared.SubscriptionTypeFromValueFingerprint
import arpit.morphe.patches.obdeleven.shared.forceUltimateSubscription

/**
 * Unlocks PRO / ULTIMATE on the legacy OBDeleven app (`com.voltasit.obdeleven.basic`).
 *
 * Same mechanism as the patch for the current app: the plan lives in `SubscriptionType`
 * (NONE / PRO / LIFETIME_PRO / ULTIMATE) and is parsed by one mapper, `fromValue(String)` — in this
 * build R8 hoisted the companion to `defpackage/ba3`, which is why the fingerprint matches the
 * method by shape and not by name. Answering `ULTIMATE` there clears the profile badge, the
 * paywall variants, the `!= None` feature gates and the `== Pro || == Ultimate` checks.
 *
 * This build is PairIP-wrapped, so it also needs `Disable PairIP license check` — a re-signed APK
 * otherwise shuts itself down on start. PairIP does not VM-protect these classes, so the edit is
 * safe; the licence check is the only thing that breaks on re-signing.
 *
 * Same caveat as the new app: credits and everything the backend executes for paying accounts stay
 * server-decided.
 */
@Suppress("unused")
val unlockProLegacyPatch = bytecodePatch(
    name = "Unlock PRO",
    description = "Reports the ULTIMATE plan to the legacy OBDeleven app's subscription mapper, " +
        "unlocking the PRO surfaces it decides on-device (profile badge, paywall bypass, " +
        "ad-free layout, one-click-app list). Credits and backend-executed work still need a " +
        "real subscription.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_OBDELEVEN_BASIC)

    execute {
        SubscriptionTypeFromValueFingerprint.method.forceUltimateSubscription()
    }
}
