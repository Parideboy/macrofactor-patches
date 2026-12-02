package arpit.morphe.patches.radarbot.premium

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

/**
 * Premium is decided by TWO getters over the same licence array `br.w.r[Z]` in 9.35.9, and
 * the app uses both: `h()` 10 times, `j()` 12 times. Patching one leaves the other gate shut,
 * which looks exactly like "no premium" in the UI.
 *
 * ```
 * .method public static h()Z            // r[1] || r[2]
 *   sget-object v0, Lbr/w;->r:[Z
 *   const/4 v1, 0x1
 *   aget-boolean v2, v0, v1
 *   if-nez v2, :cond_1
 *   const/4 v2, 0x2
 *   aget-boolean v0, v0, v2
 *   const/4 v3, 0x5
 *
 * .method public static j()Z            // any r[i] true
 *   sget-object v0, Lbr/w;->r:[Z
 *   const/4 v5, 0x2
 *   array-length v1, v0
 *   ...
 *   const/4 v5, 0x6
 * ```
 *
 * Filters pin the shape only: an `sget-object` of a boolean array in a no-arg static boolean
 * getter. Do NOT filter on literals (`0x5`/`0x6`) — Play's 9.35.9 build (versionCode 428,
 * `br/w` in classes5.dex) has the same getters without those constants, so a literal filter
 * rejects a valid build. `h`/`j` are the only no-arg static boolean getters in `br/w`.
 */
object PremiumFlagsFingerprint : Fingerprint(
    definingClass = "Lbr/w;",
    name = "h",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(opcode = Opcode.SGET_OBJECT),
    ),
)

/** Second premium getter, `j()Z` = "any licence flag set". See [PremiumFlagsFingerprint]. */
object PremiumAnyFlagFingerprint : Fingerprint(
    definingClass = "Lbr/w;",
    name = "j",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(opcode = Opcode.SGET_OBJECT),
    ),
)
