package io.github.aryapreetam.luta.e2e

internal actual fun verifyPlatformTrapSemantics(): String? {
    val nums = intArrayOf(0, 7)
    val divZeroCaught = try {
        (nums[1] / nums[0]) == Int.MAX_VALUE
    } catch (_: ArithmeticException) {
        true
    }
    if (!divZeroCaught) return "div_zero_trap_missed"

    val list = mutableListOf(10, 20)
    val oobCaught = try {
        list[5] == Int.MAX_VALUE
    } catch (_: IndexOutOfBoundsException) {
        true
    }
    return if (oobCaught) null else "oob_trap_missed"
}

internal actual fun computeWebCryptoSha256Hex(
    input: String,
    onResult: (String) -> Unit,
    onError: (String) -> Unit
) {
    dispatchWebCryptoSha256(input, onResult, onError)
}

@Suppress("OPT_IN_USAGE")
private fun dispatchWebCryptoSha256(
    input: String,
    onResult: (String) -> Unit,
    onError: (String) -> Unit
): Unit = js(
    """(function() {
        try {
            var bytes = new TextEncoder().encode(input);
            window.crypto.subtle.digest('SHA-256', bytes).then(
                function(buf) {
                    var arr = new Uint8Array(buf);
                    var hex = '';
                    for (var i = 0; i < arr.length; i++) {
                        hex += arr[i].toString(16).padStart(2, '0');
                    }
                    onResult(hex);
                },
                function(err) {
                    onError(String(err));
                }
            );
        } catch (e) {
            onError(String(e));
        }
    })()"""
)
