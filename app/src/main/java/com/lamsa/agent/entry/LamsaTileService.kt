package com.lamsa.agent.entry

import android.app.PendingIntent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.lamsa.agent.widget.QuickAskMode
import com.lamsa.agent.widget.WidgetLinks

/**
 * The "Lamsa" Quick Settings tile: opens the quick-ask sheet from any screen. It never runs anything by
 * itself — it only opens the ask sheet, whose intent is signed with our own [com.lamsa.agent.ui.LaunchToken].
 */
class LamsaTileService : TileService() {
    override fun onClick() {
        super.onClick()
        qsTile?.state = Tile.STATE_INACTIVE
        qsTile?.updateTile()
        val intent = WidgetLinks.quickAsk(applicationContext, QuickAskMode.ASK)
        val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        startActivityAndCollapse(pi)
    }
}
