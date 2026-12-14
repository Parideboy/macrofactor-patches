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

/**
 * Matches Tovo's paywall helper — the app's only `Superwall.register` call site.
 *
 * Gating through this helper works differently from the `isPro` predicate: the app does not check
 * Pro itself, it hands Superwall a `feature` lambda and lets the SDK decide, so an empty
 * entitlement set means the SDK always answers "not entitled" and the paywall opens. That is
 * exactly what happened for the garage/`keep_look_pro`, `add_car`, `map_look`, `drive_history`,
 * `pro_badge` placements while the predicate patch was live.
 *
 * Shape (from 2.0.3, `defpackage/pz4.j`):
 *
 * ```smali
 * .method public static j(Ljava/lang/String;Ljava/util/Map;Lef2;)V   # (placement, params, feature)
 *     ...
 *     const-string v1, "pro_lock_hit"        # analytics call when the gate is hit
 *     invoke-static {v1, v0}, Lya;->g(Ljava/lang/String;Ljava/util/Map;)V
 *     ...
 *     invoke-static {companion, placement, params, handler, feature}, PublicPresentationKt;->register(...)
 * ```
 *
 * The class and method names are R8 output, so the anchor is the `pro_lock_hit` string constant
 * plus the void return: it survives renaming and only ever appears in this helper. The callback
 * parameter type is read from the matched method, so the obfuscated `Function0` descriptor is not
 * hardcoded.
 */
object PaywallHelperFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("pro_lock_hit"),
)
