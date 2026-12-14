package arpit.morphe.patches.tovo.premium

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstructions
import app.morphe.patcher.patch.bytecodePatch
import arpit.morphe.patches.tovo.shared.COMPATIBILITY_TOVO

/**
 * Unlocks Tovo Pro.
 *
 * Tovo subscribes through Superwall, and the app keeps no second copy of the state: its only Pro
 * predicate is `SubscriptionStatus.isActive()` on the value Superwall publishes, which every
 * paywall, Pro badge and locked garage/tracking surface calls. Rewriting that one method to `true`
 * puts the app in the state it already handles for a subscribed account, instead of faking a
 * purchase in Play Billing (which the SDK still talks to normally, so restore-purchases stays
 * truthful).
 *
 * The counter is stored in Superwall's own entitlement list, which this patch leaves empty; Tovo
 * never reads it, so nothing downstream notices the difference.
 *
 * Everything Tovo serves only to paying accounts from its backend (cloud drive storage, Pro
 * content downloaded from the catalog, account-scoped limits) still requires a real subscription.
 */
@Suppress("unused")
val unlockProPatch = bytecodePatch(
    name = "Unlock Pro",
    description = "Unlocks Tovo Pro surfaces computed on the device (paywall bypass, Pro badge, " +
        "garage and tracking features gated behind the subscription) by reporting the Superwall " +
        "subscription as active. Features Tovo serves only to subscribed accounts from its " +
        "backend can still stay locked.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_TOVO)

    execute {
        // `const/4 p0, 0x1` reuses the receiver register, so the method keeps its `.locals 0`
        // register count: the whole two-instruction body is replaced, nothing is added.
        SubscriptionStatusIsActiveFingerprint.method.replaceInstructions(
            0,
            """
                const/4 p0, 0x1
                return p0
            """.trimIndent(),
        )
    }
}
