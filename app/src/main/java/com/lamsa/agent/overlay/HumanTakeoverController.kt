package com.lamsa.agent.overlay

/**
 * Tracks only the type and identity of a human takeover. It deliberately never stores the supplied
 * hand-off reason, typed values, passwords, OTPs, or CAPTCHA answers.
 */
enum class HumanTakeoverKind {
    PASSWORD,
    CAPTCHA,
    ACCOUNT_VERIFICATION,
    OTHER,
}

data class HumanTakeoverSession internal constructor(
    val id: Long,
    val kind: HumanTakeoverKind,
)

class HumanTakeoverController {
    private var nextId = 0L
    private var active: HumanTakeoverSession? = null

    @Synchronized
    fun begin(reason: String): HumanTakeoverSession {
        val session = HumanTakeoverSession(++nextId, classify(reason))
        active = session
        return session
    }

    @Synchronized
    fun complete(id: Long): Boolean {
        if (active?.id != id) return false
        active = null
        return true
    }

    @Synchronized
    fun current(): HumanTakeoverSession? = active

    private fun classify(reason: String): HumanTakeoverKind {
        val value = reason.lowercase()
        return when {
            listOf("captcha", "recaptcha", "i am not a robot", "أنا لست روبوت", "تحقق أنك إنسان").any(value::contains) ->
                HumanTakeoverKind.CAPTCHA
            listOf("password", "passcode", "pin code", "كلمة المرور", "رمز المرور", "كلمة السر").any(value::contains) ->
                HumanTakeoverKind.PASSWORD
            listOf("one-time code", "verification code", "otp", "two-factor", "2fa", "تأكيد الحساب", "رمز التحقق", "رمز التأكيد").any(value::contains) ->
                HumanTakeoverKind.ACCOUNT_VERIFICATION
            else -> HumanTakeoverKind.OTHER
        }
    }
}
