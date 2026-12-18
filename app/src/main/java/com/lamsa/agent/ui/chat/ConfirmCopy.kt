package com.lamsa.agent.ui.chat

import com.lamsa.agent.core.FileModule
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.phone.AlarmTool
import com.lamsa.agent.phone.CallTool
import com.lamsa.agent.phone.ContactAdder
import com.lamsa.agent.phone.SmsTool
import com.lamsa.agent.risk.RiskCategory

/** Wording of a confirmation card, shared by the chat screen and the overlay. */
data class ConfirmCopy(

    val kicker: String,
    val question: String,
    /** Detail lines for the grey box under the question. */
    val details: List<String>,
    /** Details are paths and are drawn in the mono font. */
    val monoDetails: Boolean,
    val note: String?,
    val allowLabel: String,
)

fun confirmCopy(category: RiskCategory, summary: String): ConfirmCopy {
    val trash = if (category == RiskCategory.DELETE) FileModule.parseTrash(summary) else null
    if (trash != null) {
        val (paths, extra) = trash
        val total = paths.size + extra
        return ConfirmCopy(
            kicker = tr("Confirm delete", "تأكيد الحذف"),
            question = tr("Move $total file${if (total == 1) "" else "s"} to the trash?", "نقل ${total} ملف إلى سلة المحذوفات؟"),
            details = paths + listOfNotNull(if (extra > 0) tr("$extra more", "$extra إضافية") else null),
            monoDetails = true,
            note = tr("Moves them to the app's trash folder (.LamsaTrash). You can restore them later.", "ستنقل الملفات إلى مجلد المهملات الخاص بالتطبيق (.LamsaTrash)، ويمكنك استعادتها لاحقاً."),
            allowLabel = tr("Move to trash", "نقل إلى المهملات"),
        )
    }
    if (category == RiskCategory.SEND && summary.startsWith(SmsTool.CONFIRM_PREFIX)) {
        // Who it goes to (the number, or "name (number)"), then the whole text as it will go out (the details box scrolls).
        val rest = summary.removePrefix(SmsTool.CONFIRM_PREFIX)
        val to = rest.substringBefore('\n').trim()
        val named = to.any(Char::isLetter)
        val body = rest.substringAfter('\n', "")
        return ConfirmCopy(
            kicker = tr("Confirm text message", "تأكيد الرسالة النصية"),
            question = tr("Send this text to $to?", if (named) "إرسال هذه الرسالة إلى ${to}؟" else "إرسال هذه الرسالة إلى الرقم ${to}؟"),
            details = listOf(body),
            monoDetails = false,
            note = tr("To $to · ${body.length} characters", "إلى ${to} · ${body.length} حرفاً"),
            allowLabel = tr("Send", "إرسال"),
        )
    }
    if (category == RiskCategory.SEND && summary.startsWith(CallTool.CONFIRM_PREFIX)) {
        val rest = summary.removePrefix(CallTool.CONFIRM_PREFIX)
        val number = rest.substringBefore('\n').trim()
        val name = rest.substringAfter('\n', "").trim()
        return ConfirmCopy(
            kicker = tr("Confirm call", "تأكيد الاتصال"),
            question = if (name.isEmpty()) tr("Call $number?", "الاتصال بالرقم ${number}؟") else tr("Call $name?", "الاتصال بـ ${name}؟"),
            details = if (name.isEmpty()) emptyList() else listOf(number),
            monoDetails = false,
            note = tr("The call starts right away.", "سيبدأ الاتصال فوراً عند التأكيد."),
            allowLabel = tr("Call", "اتصال"),
        )
    }
    if (category == RiskCategory.CHANGE && summary.startsWith(AlarmTool.ALARM_PREFIX)) {
        // The time, then the repeat days and the name when there are any.
        val lines = summary.removePrefix(AlarmTool.ALARM_PREFIX).split('\n').map { it.trim() }
        val time = lines.first()
        return ConfirmCopy(
            kicker = tr("Confirm alarm", "تأكيد المنبّه"),
            question = tr("Set an alarm for $time?", "ضبط منبّه عند ${time}؟"),
            details = lines.drop(1).filter { it.isNotEmpty() },
            monoDetails = false,
            note = null,
            allowLabel = tr("Set", "ضبط"),
        )
    }
    if (category == RiskCategory.CHANGE && summary.startsWith(AlarmTool.TIMER_PREFIX)) {
        val lines = summary.removePrefix(AlarmTool.TIMER_PREFIX).split('\n').map { it.trim() }
        val length = lines.first()
        return ConfirmCopy(
            kicker = tr("Confirm timer", "تأكيد المؤقّت"),
            question = tr("Start a $length timer?", "بدء مؤقّت لمدة $length؟"),
            details = lines.drop(1).filter { it.isNotEmpty() },
            monoDetails = false,
            note = null,
            allowLabel = tr("Start", "بدء"),
        )
    }
    if (category == RiskCategory.CHANGE && summary.startsWith(ContactAdder.CONFIRM_PREFIX)) {
        return ConfirmCopy(
            kicker = tr("Confirm new contact", "تأكيد جهة الاتصال الجديدة"),
            question = tr("Save this contact?", "حفظ جهة الاتصال هذه؟"),
            details = summary.removePrefix(ContactAdder.CONFIRM_PREFIX).split('\n').map { it.trim() }.filter { it.isNotEmpty() },
            monoDetails = false,
            note = null,
            allowLabel = tr("Save", "حفظ"),
        )
    }
    val details = listOf(summary.trim()).filter { it.isNotEmpty() }
    val lower = summary.lowercase()
    val isDownload = lower.contains("download") || lower.contains("fetch") || lower.contains("install") ||
        lower.contains("pip ") || lower.contains("http://") || lower.contains("https://") ||
        lower.contains("تحميل") || lower.contains("تنزيل")
    val actionNote = when {
        isDownload -> tr(
            "Downloads or installs external content into Lamsa workspace only after your approval.",
            "سيتم تنزيل أو تثبيت هذا المحتوى داخل مساحة عمل Lamsa فقط بعد موافقتك.",
        )
        category == RiskCategory.DELETE -> tr(
            "This permanently removes or trashes the target item. Review the path above before allowing.",
            "سيؤدي هذا الأمر إلى حذف العنصر المحدد؛ راجع المسار أعلاه قبل القبول.",
        )
        category == RiskCategory.SECURITY -> tr(
            "Affects app settings, permissions, or account access. Nothing changes unless you allow.",
            "يمسّ إعدادات التطبيق أو الصلاحيات أو الحساب؛ لن يتغير شيء دون موافقتك.",
        )
        category == RiskCategory.CHANGE -> tr(
            "Modifies a device or app configuration. Confirm if you want Lamsa to apply it.",
            "يعدّل إعداداً في الهاتف أو التطبيق؛ وافق إذا كنت تريد تطبيقه الآن.",
        )
        else -> null
    }
    return when (category) {
        RiskCategory.MONEY -> ConfirmCopy(tr("Confirm payment", "تأكيد الدفع"), tr("This leads to a payment. Continue?", "سيؤدي هذا إلى الدفع. هل تريد المتابعة؟"), details, false, actionNote, tr("Allow payment", "السماح بالدفع"))
        RiskCategory.SECURITY -> ConfirmCopy(tr("Confirm security action", "تأكيد إجراء أمني"), tr("This affects your account or permissions. Continue?", "يؤثر هذا في حسابك أو صلاحياتك. هل تريد المتابعة؟"), details, false, actionNote, tr("Allow", "سماح"))
        RiskCategory.DELETE -> ConfirmCopy(tr("Confirm delete", "تأكيد الحذف"), tr("This deletes something. Continue?", "سيحذف هذا عنصراً. هل تريد المتابعة؟"), details, false, actionNote, tr("Allow delete", "السماح بالحذف"))
        RiskCategory.SEND -> ConfirmCopy(tr("Confirm send", "تأكيد الإرسال"), tr("Send it as is?", "هل تريد إرساله كما هو؟"), details, false, actionNote, tr("Send", "إرسال"))
        RiskCategory.CHANGE -> ConfirmCopy(tr("Confirm change", "تأكيد التغيير"), tr("This changes a phone setting. Go ahead?", "سيغيّر هذا إعداداً في الهاتف. هل تريد المتابعة؟"), details, false, actionNote, tr("Continue", "متابعة"))
    }
}
