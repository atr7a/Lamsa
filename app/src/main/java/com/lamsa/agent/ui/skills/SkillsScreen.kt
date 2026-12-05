package com.lamsa.agent.ui.skills

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lamsa.agent.i18n.Lang
import com.lamsa.agent.ui.theme.pu

private data class SkillEntry(
    val glyph: String, val titleEn: String, val titleAr: String,
    val detailEn: String, val detailAr: String, val prompt: String, val tint: Color,
)

@Composable
fun SkillsScreen(onBack: () -> Unit, onChoose: (String) -> Boolean, modifier: Modifier = Modifier) {
    val c = pu
    val ar = Lang.arabic
    val skills = listOf(
        SkillEntry("⌘","Software engineering","هندسة البرمجيات","Plan, build, debug and review projects","تخطيط المشاريع وبناؤها وتصحيحها ومراجعتها","Act as my software engineering assistant. Inspect the current project and its files before proposing or applying changes. Explain risks and verify every change.",Color(0xFF9B5CFF)),
        SkillEntry("▤","Files & workspace","الملفات ومساحة العمل","Search, organize, edit and package files","البحث عن الملفات وتنظيمها وتحريرها وتجميعها","Help me inspect and organize my project files. Show exact paths and preview changes before destructive operations.",Color(0xFFE5A33B)),
        SkillEntry("◎","Research & web","البحث والويب","Research sources and compare evidence","البحث في المصادر ومقارنة الأدلة","Research this topic using current, credible sources. Separate verified facts from inference and cite the evidence.",Color(0xFF38BDF8)),
        SkillEntry("✎","Writing & content","الكتابة وصناعة المحتوى","Draft, refine and structure original content","كتابة المحتوى وصقله وتنظيمه","Help me create original, well-structured content. Match the intended audience and avoid generic filler or fabricated claims.",Color(0xFFB58AFF)),
        SkillEntry("▧","Image understanding","فهم الصور","Read screenshots and extract visible details","قراءة لقطات الشاشة واستخراج التفاصيل الظاهرة","Analyze the image I provide. Describe only what is visible, distinguish uncertainty, and do not invent text or interface elements.",Color(0xFF45C78A)),
        SkillEntry("▣","Device operations","التحكم بالجهاز","Operate Android with screen-state verification","تنفيذ مهام Android مع التحقق من حالة الشاشة","Help me complete the requested Android task. Inspect the current screen, identify exact controls, act one step at a time, and verify each important result before continuing.",Color(0xFF55A6E8)),
    )
    Column(modifier.fillMaxSize().background(c.bg).verticalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=12.dp), verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick=onBack) { Text(if(ar) "رجوع" else "Back", color=c.accent) }
            Spacer(Modifier.weight(1f))
            Text("LAMSA / SKILLS", color=c.accent, fontSize=10.sp, fontWeight=FontWeight.Bold, letterSpacing=1.4.sp)
        }
        Text(if(ar) "مكتبة المهارات" else "Skills library", color=c.text, fontSize=27.sp, fontWeight=FontWeight.Bold)
        Text(if(ar) "مسارات عمل جاهزة لبدء المهام بوضوح. القدرات الفعلية تعتمد على الأدوات والصلاحيات ومزوّد النموذج المتصل." else "Focused workflows to start tasks with clear intent. Actual capabilities depend on the connected model, available tools and Android permissions.", color=c.textSub, fontSize=13.sp, lineHeight=20.sp)
        skills.forEach { skill ->
            val shape=RoundedCornerShape(18.dp)
            Row(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp,c.line,shape).clickable { onChoose(skill.prompt) }.padding(16.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(skill.tint.copy(alpha=0.14f)), contentAlignment=Alignment.Center) {
                    Text(skill.glyph, color=skill.tint, fontSize=23.sp, fontWeight=FontWeight.Bold)
                }
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(if(ar) skill.titleAr else skill.titleEn, color=c.text, fontSize=15.sp, fontWeight=FontWeight.SemiBold)
                    Text(if(ar) skill.detailAr else skill.detailEn, color=c.textSub, fontSize=12.sp, lineHeight=17.sp)
                }
                Text("›", color=c.accent, fontSize=24.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
