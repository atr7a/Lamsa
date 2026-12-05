package com.lamsa.agent.memory

/**
 * Secrets never go into memory: saved memories are plain text in the local chat database and may be sent
 * to the model. Passwords, PINs, one-time codes, card numbers and account identifiers are refused.
 */
class SecretInMemoryException(message: String) : IllegalArgumentException(message)

object MemorySecrets {
    private val secretWord = Regex(
        """(?i)\b(?:password|passwd|pwd|passcode|pin|otp|cvc|cvv|verification code|security code|one[- ]time code|ssn)\b|(?:كلمة\s*(?:المرور|السر)|رمز\s*(?:التحقق|التأكيد|الدخول|الأمان)|الرقم\s*(?:السري|السريّ))""",
    )

    private val secretValue = Regex(
        """[0-9٠-٩۰-۹]{4,}|(?i)(?:[:=]|\bis\b|(?:هو|هي|يساوي)\s)\s*\S*[0-9٠-٩۰-۹]\S*|[:=]\s*\S{6,}""",
    )

    private val cardLike = Regex("""(?<!\d)(?:\d[ -]?){12,18}\d(?!\d)""")

    fun refusal(text: String): String? {
        val normalized = normalizeDigits(text)
        return when {
            cardLike.findAll(normalized).any { luhn(it.value.filter(Char::isDigit)) } ->
                "Not remembered: it contains a payment card number. Memories may be sent to the model, so card numbers are never stored."
            secretWord.containsMatchIn(normalized) && secretValue.containsMatchIn(normalized) ->
                "Not remembered: it looks like a password, PIN, verification code or security token. Secrets are never stored in memory."
            else -> null
        }
    }

    private fun normalizeDigits(value: String): String = buildString(value.length) {
        for (c in value) append(when (c) {
            in '٠'..'٩' -> ('0'.code + (c.code - '٠'.code)).toChar()
            in '۰'..'۹' -> ('0'.code + (c.code - '۰'.code)).toChar()
            else -> c
        })
    }

    fun check(text: String) {
        refusal(text)?.let { throw SecretInMemoryException(it) }
    }

    private fun luhn(digits: String): Boolean {
        if (digits.length !in 13..19) return false
        var sum = 0
        for ((i, ch) in digits.reversed().withIndex()) {
            var d = ch - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        return sum % 10 == 0
    }
}
