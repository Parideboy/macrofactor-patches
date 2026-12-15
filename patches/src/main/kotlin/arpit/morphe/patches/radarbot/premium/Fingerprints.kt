package arpit.morphe.patches.radarbot.premium

import app.morphe.patcher.Fingerprint

/**
 * Matches the access-state refresh inside the class that holds every premium decision.
 *
 * Radarbot keeps its entitlement in RevenueCat (`pro_access`) and folds the result of the
 * customer-info sync into one heavily-obfuscated holder class (9.35.31: `defpackage/x69`). The
 * refresh writes the current tier back into that class:
 *
 * ```smali
 * .method public static o()V                       # x69.o
 *     const-string v0, "user_privileges"
 *     ...
 *     const-string v1, "free_access"               # what the tier array says when nothing is active
 *     ...
 * .end method
 * ```
 *
 * `user_privileges` appears in this method and nowhere else in the APK, and it is paired with the
 * `free_access` fallback, so the pair plus the void return pins the class across builds without
 * hardcoding any R8 name. The gates themselves are then matched by signature inside that class.
 *
 * Note that neither of these strings sits on the free tier-id getter (`i()Ljava/lang/String;`) in
 * a RePairip-translated build — that method keeps only its `s[]`/`r` reads — which is why the
 * anchor is the refresh and not the getter.
 */
object PremiumHolderFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("user_privileges", "free_access"),
)
