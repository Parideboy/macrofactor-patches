package arpit.morphe.patches.tovo.premium

import app.morphe.patcher.Fingerprint

/**
 * Matches `SubscriptionStatus.isActive()` of Superwall's Play Billing store.
 *
 * Superwall keeps the whole subscription state in one sealed `SubscriptionStatus` (`Active` /
 * `Inactive` / `Unknown`) and exposes exactly one predicate over it:
 *
 * ```smali
 * .method public final isActive()Z
 *     instance-of p0, p0, Lcom/superwall/sdk/models/entitlements/SubscriptionStatus$Active;
 *     return p0
 * .end method
 * ```
 *
 * Tovo reads Pro nowhere else. Every gate funnels through the app's own `isPro` predicate, which
 * is `Superwall.getInstance().subscriptionStatus.value.isActive()` — no entitlement id is ever
 * looked up, so forcing this one method is enough for all of them.
 *
 * The SDK is shipped with its class and method names intact (only the host app is R8'd), so the
 * descriptor alone pins the method; the return type and empty parameter list keep the shape
 * verified in case a future Superwall version overloads it.
 */
object SubscriptionStatusIsActiveFingerprint : Fingerprint(
    definingClass = "Lcom/superwall/sdk/models/entitlements/SubscriptionStatus;",
    name = "isActive",
    parameters = emptyList(),
    returnType = "Z",
)
