package com.lamsa.agent.entry

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.lamsa.agent.widget.QuickAskActivity
import com.lamsa.agent.widget.QuickAskMode
import com.lamsa.agent.widget.WidgetLinks

/**
 * "Lamsa" in the text-selection menu of any app: the selected text lands pre-filled in the quick-ask sheet.
 * It only pre-fills — nothing is sent until the user sends it. The intent to the not-exported
 * [QuickAskActivity] is signed here by our own [com.lamsa.agent.ui.LaunchToken], like every entry point.
 */
class ProcessTextActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val selected = QuickEntry.entryPrompt(intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString())
        if (selected != null) {
            startActivity(
                WidgetLinks.quickAsk(this, QuickAskMode.ASK)
                    .putExtra(QuickAskActivity.EXTRA_PREFILL, selected),
            )
        }
        finish()
    }
}
