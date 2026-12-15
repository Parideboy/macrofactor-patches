package arpit.morphe.patches.radarbot.pairip

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import arpit.morphe.patches.radarbot.shared.Constants.COMPATIBILITY_RADARBOT

/**
 * Makes Radarbot's PairIP-protected native libraries run without PairIP.
 *
 * `libheresdk.so` (HERE maps, navigation, the speed-camera overlay) and `libquickjs.so` are wrapped
 * by PairIP: they import `ExecuteProgram` from `libpairipcore.so` and route a set of `.plt` stubs
 * through that VM as integrity guards. RePairip removes the VM, so the very first `dlopen` of the
 * HERE SDK kills the process:
 *
 * ```
 * Fatal signal 11 (SIGSEGV), code 2 (SEGV_ACCERR) in anon:dalvik-main space
 *   #01 libheresdk.so (…+0x20f70c8)   #04 linker64 (__dl__ZN6soinfo17call_constructorsEv)
 * ```
 *
 * This patch repoints the import and neutralises every guard stub, which is what makes Maps work in
 * a re-signed build. See [bypassPairIpGuards] for the two edits.
 *
 * The rest of the patch bundle still assumes the APK went through RePairip first — there the guards
 * are dead code, so patching them is safe. On an APK that still has PairIP, this patch removes the
 * only thing keeping HERE running and does nothing useful.
 */
@Suppress("unused")
val disablePairIpNativeGuardsPatch = resourcePatch(
    name = "Disable PairIP native guards",
    description = "Repoints the ExecuteProgram import of libheresdk.so/libquickjs.so at libc and " +
        "neutralises the .plt stubs PairIP routed through its VM, so the HERE SDK and the embedded " +
        "JavaScript engine load in a PairIP-stripped build. Apply together with Unlock Premium.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_RADARBOT)

    execute {
        val patched = PAIRIP_PROTECTED_LIBS.mapNotNull { path ->
            val file = get(path)
            if (!file.isFile) return@mapNotNull null
            val bytes = file.readBytes()
            val guards = bypassPairIpGuards(bytes)
            if (guards == 0) {
                throw PatchException("$path has no PairIP guard stubs — is this the right APK?")
            }
            file.writeBytes(bytes)
            "$path ($guards guards)"
        }

        if (patched.isEmpty()) {
            throw PatchException(
                "no PairIP-protected native library in this APK — a RePairip-translated build keeps " +
                    "libheresdk.so and libquickjs.so under lib/arm64-v8a",
            )
        }
    }
}
