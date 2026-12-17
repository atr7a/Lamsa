package com.lamsa.agent.understand

import com.lamsa.agent.app.AuthMode
import com.lamsa.agent.app.ModelProviders
import com.lamsa.agent.i18n.tr


object UnderstandText {
    val TITLE: String get() = tr("Analyze notification content")

    private val EXPLAIN: String get() = tr(
        "Sends notification text to your AI model to sort payments, parcels and messages that need a reply. Codes are hidden first.",
        "يرسل نص الإشعارات إلى نموذج الذكاء الاصطناعي لتصنيف المدفوعات والطرود والرسائل التي تحتاج إلى رد. تُحجب رموز التحقق أولاً.",
    )

    /** The switch's explanation; a provider without a light model analyses with the chosen model, and says so. */
    fun subtitle(mode: AuthMode): String =
        if (ModelProviders.lightModel(mode) == null) "$EXPLAIN " + tr("Uses your main model.") else EXPLAIN

    val NOTICE_TITLE: String get() = tr("Notifications are sorted by AI")
    val KEEP: String get() = tr("OK")
    val TURN_OFF: String get() = tr("Turn off")

    /** The notice shows once, while notification access is on. */
    fun showNotice(accessOn: Boolean, shown: Boolean): Boolean = accessOn && !shown
}
