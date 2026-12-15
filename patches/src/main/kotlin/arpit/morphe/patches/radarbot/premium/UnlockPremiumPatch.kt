package arpit.morphe.patches.radarbot.premium

import app.morphe.patcher.extensions.InstructionExtensions.replaceInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import arpit.morphe.patches.radarbot.shared.Constants.COMPATIBILITY_RADARBOT

/** `const/4 v0, 0x1 / return v0` — every gate below returns a boolean. */
private const val RETURN_TRUE = "const/4 v0, 0x1\n\nreturn v0"

/** Radarbot's per-feature lock check: `(boolean strict, String... features)` → `Z`. */
private val FEATURE_GATE_PARAMETERS = listOf("Z", "[Ljava/lang/String;")

/**
 * Unlocks Radarbot Premium.
 *
 * Radarbot sells everything through one RevenueCat entitlement (`pro_access`); the result of the
 * customer-info sync is folded into a single obfuscated holder class (9.35.31: `defpackage/x69`)
 * that answers every gate from three places:
 *
 * 1. `static boolean <x>()` / `static boolean <y>()` — tier predicates derived from its
 *    `boolean[]` access array (`s[0..2]`, indexed by the same order as the `"realtime_traffic"`,
 *    `"offline_maps"`, `"here_services"`, `"navigation"`, … name arrays in `<clinit>`). These are
 *    what the side menu, the paywall and the "is this a PRO install" checks read.
 * 2. `boolean <m>()` — the instance view of the same tier array, used by the activity-level
 *    checks (`ModelsActivity`, `SettingsActivity`, `SelectVehicleActivity`, …).
 * 3. `boolean <a>(boolean, String...)` — the per-feature lookup every locked surface goes
 *    through (`qw0`/`n69.c` delegates end up here). It walks the requested names against the
 *    holder's `HashSet` fields, which stay empty without a real entitlement, so the feature
 *    always reads as locked.
 *
 * Forcing all of them to `true` unlocks the device-side gates: navigation and destination search,
 * the HERE services switch, offline maps, real-time traffic, speed limits, vehicle models, the
 * truck extension, night mode, background alerts, autostart-over-Bluetooth and the watch screen.
 *
 * RevenueCat itself is untouched — no purchase is faked, and the subscription screen still shows
 * the real (empty) account. Anything Radarbot serves only to paying accounts from its backend, or
 * gates behind Play Integrity / Firebase App Check attestation, can stay locked.
 *
 * The APK must already be PairIP-stripped (see `Constants`), because PairIP crashes any re-signed
 * build in native code before the patch could ever run.
 *
 * **Maps cannot be fixed from a patch.** `libheresdk.so` is PairIP-virtualized: part of HERE's own
 * logic runs inside `libpairipcore`'s VM. Keep the VM and it kills any modified dex (verified: a
 * single flipped byte in `classes4.dex`, signature block untouched and bind-mounted, still faults
 * in the VM at `libpairipcore+0x7c3bc`); drop the VM and HERE either faults in `call_constructors`
 * or hangs there forever. Non-HERE surfaces (alerts, settings, lists) do work.
 */
@Suppress("unused")
val unlockPremiumPatch = bytecodePatch(
    name = "Unlock Premium",
    description = "Unlocks the Radarbot Premium surfaces decided on the device (navigation, HERE " +
        "services, offline maps, real-time traffic, speed limits, vehicle models, truck " +
        "extension, night mode, background alerts, watch) by reporting every tier and feature " +
        "gate as granted. Requires an APK already stripped of PairIP with RePairip.",
    default = false,
) {
    compatibleWith(COMPATIBILITY_RADARBOT)

    execute {
        // The refresh only names the class; the gates are then matched by shape, never by R8 name.
        val descriptor = PremiumHolderFingerprint.method.definingClass
        val holder = mutableClassDefBy(descriptor)

        val featureGate = holder.methods.singleOrNull { method ->
            method.returnType == "Z" && method.parameterTypes == FEATURE_GATE_PARAMETERS
        } ?: throw PatchException(
            "no (Z[Ljava/lang/String;)Z feature gate in $descriptor — the access holder changed shape",
        )

        val tierPredicates = holder.methods.filter { method ->
            method.returnType == "Z" && method.parameterTypes.isEmpty()
        }
        if (tierPredicates.isEmpty()) {
            throw PatchException("no ()Z tier predicate in $descriptor — the access holder changed shape")
        }

        (tierPredicates + featureGate).forEach { method ->
            val registers = method.implementation?.registerCount ?: 0
            if (registers < 1) {
                throw PatchException("${method.name} in $descriptor has no register to return a constant")
            }
            method.replaceInstructions(0, RETURN_TRUE)
        }
    }
}
