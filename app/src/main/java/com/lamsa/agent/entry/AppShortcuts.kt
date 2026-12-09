package com.lamsa.agent.entry

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import com.lamsa.agent.R
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.notify.AppScreen
import com.lamsa.agent.ui.MainActivity
import com.lamsa.agent.widget.QuickAskMode
import com.lamsa.agent.widget.WidgetLinks

/**
 * The launcher's long-press shortcuts, pushed while the app is open. Every intent is signed with our own
 * [com.lamsa.agent.ui.LaunchToken] — a launcher can start them but cannot forge or edit them — and none of
 * them run a task by themselves: they only open the ask sheet or a screen of the app.
 */
object AppShortcuts {
    fun push(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        val ask = ShortcutInfo.Builder(context, "quick-ask")
            .setShortLabel(tr("Ask"))
            .setLongLabel(tr("Ask Lamsa"))
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(WidgetLinks.quickAsk(context, QuickAskMode.ASK).setAction(Intent.ACTION_VIEW))
            .build()
        val today = ShortcutInfo.Builder(context, "today")
            .setShortLabel(tr("Today"))
            .setLongLabel(tr("Open Today"))
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(MainActivity.screenIntent(context, AppScreen.HOME).setAction(Intent.ACTION_VIEW))
            .build()
        val routines = ShortcutInfo.Builder(context, "routines")
            .setShortLabel(tr("Routines"))
            .setLongLabel(tr("Open Routines"))
            .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(MainActivity.screenIntent(context, AppScreen.ROUTINES).setAction(Intent.ACTION_VIEW))
            .build()
        runCatching { sm.setDynamicShortcuts(listOf(ask, today, routines)) }
    }
}
