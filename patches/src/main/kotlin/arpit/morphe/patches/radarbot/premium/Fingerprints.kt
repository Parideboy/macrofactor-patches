package arpit.morphe.patches.radarbot.premium

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

/**
 * Matches the premium flag getter, `q69.j()Z` in 9.35.29 (smali_classes5).
 *
 * The whole body, straight out of the decode:
 *
 * ```
 * sget-object v0, Lq69;->s:[Z
 * const/4 v1, 0x1
 * aget-boolean v2, v0, v1
 * if-nez v2, :cond_1
 * const/4 v2, 0x2
 * aget-boolean v0, v0, v2
 * if-eqz v0, :cond_0
 * goto :goto_0
 * :cond_0  const/4 v0, 0x0
 *          return v0
 * :cond_1  :goto_0
 *          return v1
 * ```
 *
 * i.e. premium = `s[1] || s[2]`. `s` is the licence-state array filled from the cached Play
 * licence and from RevenueCat; [PREMIUM_METHOD_NAME] and the class name are R8 artefacts that
 * change every release, which is why the filters below pin the *shape* (a boolean static
 * getter reading indices 1 and 2 of one boolean array) and not just the name.
 */
internal const val PREMIUM_METHOD_NAME = "j"

internal const val PREMIUM_CLASS_TYPE = "Lq69;"

object PremiumGetterFingerprint : Fingerprint(
    definingClass = PREMIUM_CLASS_TYPE,
    name = PREMIUM_METHOD_NAME,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Z",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(opcode = Opcode.SGET_OBJECT),
        literal(0x2),
    ),
)
