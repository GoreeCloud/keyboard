package com.goreecloud.keyboard

/** Closed diagnostic vocabulary; no text, coordinates, editor contents or identities. */
internal enum class ModeTrace { BEGIN, END, SHIFT_REQUEST, CAPS_REQUEST, SYMBOLS_REQUEST, APPLIED, REJECT, RENDER, USAGE_DONE }


/** Match the emulator hardware, not changing SDK product or fingerprint names.
 * This is a synthetic QA scope restriction, not a security attestation.
 * The actual logger exists only in the debug source set.
 */
internal object ModeTracePolicy {
    fun allowed(editorPackage: String?, hardware: String): Boolean =
        editorPackage == "com.goreecloud.keyboard.qa" &&
            hardware in setOf("ranchu", "goldfish")
}
