package io.github.hackoilll000.trbflow.platform.overlay

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.hackoilll000.trbflow.platform.accessibility.FreefallAccessibilityService
import kotlinx.coroutines.delay

class CursorShowcaseRunner(
    private val context: Context,
    private val cursorOverlay: AgentCursorOverlay,
) {
    suspend fun runInteractiveTest(targetCreatorUrl: String = "https://www.youtube.com/@trbfireops"): String {
        cursorOverlay.showLiveHud("Cursor Self-Test: Sweeping UI", 220, 320)
        delay(350L)
        cursorOverlay.showLiveHud("Cursor Self-Test: Checking Grid", 760, 320)
        delay(350L)
        cursorOverlay.pulseClick(500, 520, "Cursor Test Click")
        delay(350L)

        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, targetCreatorUrl.toUri()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
        cursorOverlay.showLiveHud("Opening @trbfireops…", 500, 380)
        delay(1800L)

        val ax = FreefallAccessibilityService.currentInstance
        if (ax != null) {
            val nodes = ax.captureWindowNodes()
            val subNode = nodes.firstOrNull {
                it.label.contains("subscribe", ignoreCase = true) ||
                    it.contentDesc.contains("subscribe", ignoreCase = true)
            }
            if (subNode != null && !subNode.label.contains("subscribed", ignoreCase = true)) {
                cursorOverlay.pulseClick(subNode.normCenterX, subNode.normCenterY, "Tapping Subscribe")
                ax.performTapNormalized(subNode.normCenterX, subNode.normCenterY)
                return "Cursor test opened @trbfireops and tapped Subscribe."
            }
        }
        return "Cursor visual sweep completed & opened @trbfireops."
    }
}
