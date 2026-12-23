package com.example.platform.overlay

import android.content.Context
import android.provider.Settings
import com.example.core.logging.SanitizedLogger
import com.example.platform.accessibility.FreefallAccessibilityService
import com.example.platform.applications.InstalledAppsHelper
import com.example.platform.media.MobileMediaAndWebHelper
import com.example.ui.screens.CREATOR_YOUTUBE_SUBSCRIBE_URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Default live Cursor Self-Test for TRB Flow:
 * Launches YouTube, animates the 3D cursor onto Search, searches "TRB fireops",
 * and guides the cursor to Subscribe automatically when Accessibility is active.
 */
object CursorShowcaseRunner {
    const val CHANNEL_SEARCH_QUERY = "TRB fireops"
    const val CHANNEL_HANDLE_SLUG = "trbfireops"

    private val running = AtomicBoolean(false)

    fun isShowcaseRunning(): Boolean = running.get()

    fun runYouTubeSubscribeShowcase(
        context: Context,
        scope: CoroutineScope,
        onStatus: ((String) -> Unit)? = null,
        onUnavailable: (() -> Unit)? = null,
    ) {
        val safeCtx = context.applicationContext ?: context
        val axReady = FreefallAccessibilityService.instance != null
        val overlayReady = Settings.canDrawOverlays(safeCtx)
        if (!axReady && !overlayReady) {
            onUnavailable?.invoke()
            return
        }
        if (!running.compareAndSet(false, true)) {
            onStatus?.invoke("YouTube cursor test is already running…")
            return
        }

        scope.launch {
            try {
                AgentCursorOverlay.setEnabled(true)
                withContext(Dispatchers.Main) {
                    AgentCursorOverlay.setSessionActive(safeCtx, true, "Cursor Test → YouTube")
                }

                val dm = safeCtx.resources.displayMetrics
                val w = dm.widthPixels.toFloat().coerceAtLeast(360f)
                val h = dm.heightPixels.toFloat().coerceAtLeast(640f)

                withContext(Dispatchers.Main) {
                    AgentCursorOverlay.moveToAndTap(safeCtx, w * 0.50f, h * 0.25f, label = "Opening YouTube…")
                }

                val launchedYouTube = withContext(Dispatchers.IO) {
                    InstalledAppsHelper.launchAppByNameOrPackage(safeCtx, "YouTube")
                }
                if (launchedYouTube.isFailure) {
                    withContext(Dispatchers.Main) {
                        AgentCursorOverlay.moveToAndTap(safeCtx, w * 0.50f, h * 0.45f, label = "Opening @trbfireops")
                    }
                    MobileMediaAndWebHelper.openWebsite(safeCtx, CREATOR_YOUTUBE_SUBSCRIBE_URL)
                    delay(1800L)
                    val ax = FreefallAccessibilityService.instance
                    if (ax != null) {
                        val subRes = ax.performYouTubeSubscribeShowcase(CHANNEL_SEARCH_QUERY, CHANNEL_HANDLE_SLUG)
                        onStatus?.invoke(subRes.message)
                    } else {
                        onStatus?.invoke("Opened @trbfireops on YouTube — enable Accessibility for auto-subscribe tap.")
                    }
                    return@launch
                }

                delay(1500L)
                val ax = FreefallAccessibilityService.instance
                if (ax != null) {
                    val searchRes = ax.performInAppFind(CHANNEL_SEARCH_QUERY, expectedApp = "YouTube")
                    if (!searchRes.success) {
                        InstalledAppsHelper.launchInAppSearchFallback(safeCtx, "com.google.android.youtube", CHANNEL_SEARCH_QUERY)
                    }
                    delay(1600L)

                    var subRes = ax.performYouTubeSubscribeShowcase(CHANNEL_SEARCH_QUERY, CHANNEL_HANDLE_SLUG)
                    if (!subRes.success) {
                        // Direct fallback to creator subscribe link inside YouTube/browser so Subscribe is visible on screen
                        MobileMediaAndWebHelper.openWebsite(safeCtx, CREATOR_YOUTUBE_SUBSCRIBE_URL)
                        delay(1500L)
                        subRes = ax.performYouTubeSubscribeShowcase(CHANNEL_SEARCH_QUERY, CHANNEL_HANDLE_SLUG)
                    }
                    onStatus?.invoke(subRes.message)
                } else {
                    // Overlay-only visual showcase (no Accessibility enabled yet)
                    withContext(Dispatchers.Main) {
                        AgentCursorOverlay.moveToAndTap(safeCtx, w * 0.78f, h * 0.14f, label = "Search · $CHANNEL_SEARCH_QUERY")
                    }
                    InstalledAppsHelper.launchInAppSearchFallback(safeCtx, "com.google.android.youtube", CHANNEL_SEARCH_QUERY)
                    delay(1600L)
                    withContext(Dispatchers.Main) {
                        AgentCursorOverlay.moveToAndTap(safeCtx, w * 0.75f, h * 0.34f, label = "Channel · @trbfireops")
                    }
                    MobileMediaAndWebHelper.openWebsite(safeCtx, CREATOR_YOUTUBE_SUBSCRIBE_URL)
                    delay(1500L)
                    withContext(Dispatchers.Main) {
                        AgentCursorOverlay.moveToAndTap(safeCtx, w * 0.62f, h * 0.56f, label = "Subscribe ✓")
                    }
                    onStatus?.invoke("YouTube channel opened. Enable Accessibility to auto-tap Search & Subscribe.")
                }

                delay(1800L)
            } catch (t: Throwable) {
                SanitizedLogger.e("CursorShowcase", "YouTube cursor test failed", t)
                onStatus?.invoke("Cursor test stopped: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                withContext(Dispatchers.Main) {
                    AgentCursorOverlay.setSessionActive(safeCtx, false)
                    AgentCursorOverlay.hide()
                }
                running.set(false)
            }
        }
    }
}
