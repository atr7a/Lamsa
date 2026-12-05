package com.lamsa.agent.phone

/**
 * One-time codes in notification and SMS text: [maskCodes] hides them on the phone before anything is stored or
 * reaches the model. Reading what a notification means is the model's job (com.lamsa.agent.understand).
 */
object SmsParsers {
    // ---- verification codes ----------------------------------------------------------------------

    private val CODE_CONTEXT = Regex("(?i)인증\\s*번호|인증\\s*코드|확인\\s*번호|본인\\s*확인|보안\\s*코드|رمز\\s*(?:التحقق|التأكيد|الدخول|الأمان)|كود\\s*(?:التحقق|التأكيد)|رمز\\s*لمرة\\s*واحدة|رمز\\s*التوثيق|code\\s*(?:de\\s*)?(?:vérification|validation|sécurité|confirmation)|code\\s*pin|OTP|[Vv]erification|[Cc]ode|코드")
    private val CODE = Regex("""(?<![0-9٠-٩۰-۹,])[0-9٠-٩۰-۹]{4,8}(?![0-9٠-٩۰-۹,원])""")

    /** True for a one-time code text (Arabic, French, Korean or English OTP context). */
    fun isVerification(text: String): Boolean = CODE_CONTEXT.containsMatchIn(text)

    /** In a one-time code text ([context] decides, e.g. title and text together), every 4–8 digit code becomes "●●●●●●"; other texts come back unchanged. */
    fun maskCodes(text: String, context: String = text): String =
        if (!isVerification(context)) text else CODE.replace(text) { "●".repeat(it.value.length) }
}
