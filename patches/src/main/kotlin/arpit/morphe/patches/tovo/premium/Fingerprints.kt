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

/**
 * Matches the app's real Pro predicate — the server-driven flag, not the Superwall one.
 *
 * Tovo keeps its own copy of the entitlement that its backend hands out (`pro.serverForever` /
 * `pro.serverUntil` in SharedPreferences) and reads it here:
 *
 * ```smali
 * .method public static b()Z                        # defpackage/t46
 *     const-string v0, "pro.serverForever"
 *     const-string v0, "pro.serverUntil"
 * ```
 *
 * The app-level predicate is `pz4.g()`, and it is `c81.a() || t46.b()`; `c81.a()` reads a lazy
 * `Boolean` that nothing in the APK ever writes, so it is always `false` and every client-side
 * gate is decided by this method alone. Forcing `SubscriptionStatus.isActive()` does not reach it,
 * which is why the Superwall-only patch left features locked.
 *
 * Anchored on the two preference keys plus the boolean return, so R8 renaming does not matter.
 */
object ServerProFlagFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf("pro.serverForever"),
)

/**
 * Matches the writer that publishes the server Pro state — `t46.c(boolean, Long, Long)`.
 *
 * The reactive surfaces (Pro badge, garage, stats) collect a `MutableStateFlow<Boolean>` created in
 * `t46`'s static initialiser; only this method sets its value, and the app never emits `true` for
 * an account without a server entitlement. Patching the flag getter alone leaves that flow `false`,
 * so the UI still renders locked; the writer is forced to store `true` on every sync, which also
 * persists `pro.serverForever` in SharedPreferences.
 *
 * Same preference keys as the getter, distinguished by the void return.
 */
object ServerProSyncFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("pro.serverEndedAt"),
)

/**
 * The `ServerStats` model constructor (33 parameters): the synthetic one the deserializer calls, with a leading marker.
 *
 * Field order is `a` … `F` — four strings, `joinedAt`, the aggregates, `longestDrive`, `change`,
 * `streak`, `drivenToday`, `lastSeven`, `secondsPerCar`, the passenger counters, then the five
 * dashboard lists, the five `Best` records and the `locked` names.
 */
object ServerStatsDeserializeCtorFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    parameters = listOf(
        "I",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/Double;",
        "D",
        "D",
        "I",
        "I",
        "I",
        "D",
        "D",
        "D",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Ljava/lang/Double;",
        "I",
        "Z",
        "Ljava/util/List;",
        "Ljava/util/Map;",
        "D",
        "I",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Ljava/util/List;",
    ),
)

/**
 * The `ServerStats` model constructor (32 parameters): the primary one.
 *
 * Field order is `a` … `F` — four strings, `joinedAt`, the aggregates, `longestDrive`, `change`,
 * `streak`, `drivenToday`, `lastSeven`, `secondsPerCar`, the passenger counters, then the five
 * dashboard lists, the five `Best` records and the `locked` names.
 */
object ServerStatsPrimaryCtorFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    parameters = listOf(
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/lang/Double;",
        "D",
        "D",
        "I",
        "I",
        "I",
        "D",
        "D",
        "D",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Ljava/lang/Double;",
        "I",
        "Z",
        "Ljava/util/List;",
        "Ljava/util/Map;",
        "D",
        "I",
        "Ljava/util/ArrayList;",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Ljava/util/List;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Lcom/worldexia/convoy/main/ServerStats\$Best;",
        "Ljava/util/List;",
    ),
)
