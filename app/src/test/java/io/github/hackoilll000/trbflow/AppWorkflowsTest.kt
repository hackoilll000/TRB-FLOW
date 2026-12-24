package io.github.hackoilll000.trbflow

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import io.github.hackoilll000.trbflow.core.model.CommandType
import io.github.hackoilll000.trbflow.core.model.ExecutionMode
import io.github.hackoilll000.trbflow.core.model.ObservationSource
import io.github.hackoilll000.trbflow.core.model.ScreenObservation
import io.github.hackoilll000.trbflow.core.model.SessionState
import io.github.hackoilll000.trbflow.core.security.KeystoreSecretStore
import io.github.hackoilll000.trbflow.data.history.TaskRepository
import io.github.hackoilll000.trbflow.data.preferences.AppSettings
import io.github.hackoilll000.trbflow.domain.agent.AgentOrchestrator
import io.github.hackoilll000.trbflow.domain.decision.DecisionEngine
import io.github.hackoilll000.trbflow.domain.huggingface.GgufInspector
import io.github.hackoilll000.trbflow.domain.providers.LocalGgufRuntime
import io.github.hackoilll000.trbflow.platform.accessibility.NativeAndroidInteractionEngine
import io.github.hackoilll000.trbflow.platform.applications.InstalledAppsHelper
import io.github.hackoilll000.trbflow.platform.files.MobileFileCreator
import io.github.hackoilll000.trbflow.platform.media.MobileMediaAndWebHelper
import io.github.hackoilll000.trbflow.platform.overlay.AgentCursorOverlay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppWorkflowsTest {

    private lateinit var app: Application
    private lateinit var trbApp: TrbFlowApplication
    private lateinit var fileCreator: MobileFileCreator
    private lateinit var cursorOverlay: AgentCursorOverlay
    private lateinit var appsHelper: InstalledAppsHelper
    private lateinit var engine: NativeAndroidInteractionEngine
    private val emptyObs = ScreenObservation(ObservationSource.NONE)

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        trbApp = app as TrbFlowApplication
        fileCreator = trbApp.fileCreator
        cursorOverlay = trbApp.cursorOverlay
        appsHelper = trbApp.appsHelper
        engine = trbApp.interactionEngine
        shadowOf(app).clearNextStartedActivities()
    }

    private fun <T> runWithMainLooper(timeoutMs: Long = 15_000L, block: suspend CoroutineScope.() -> T): T {
        val deferred = CoroutineScope(Dispatchers.IO).async { block() }
        val mainLooper = shadowOf(Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!deferred.isCompleted && System.currentTimeMillis() < deadline) {
            mainLooper.idleFor(50, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
        check(deferred.isCompleted) { "Timed out waiting for async Robolectric workflow" }
        return runBlocking { deferred.await() }
    }

    @Test
    fun `main activity renders compose disclaimer and navigates all tabs cleanly`() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { composeRule.onNodeWithText("Welcome to TRB Flow").assertIsDisplayed(); true }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("accept_disclaimer_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { composeRule.onNodeWithText("TRB Flow Console").assertIsDisplayed(); true }.getOrDefault(false)
        }

        composeRule.onNodeWithText("Live").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sculpted 3D AI Cursor").assertIsDisplayed()

        composeRule.onNodeWithText("Models").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Offline AI & Voice Hub").assertIsDisplayed()

        composeRule.onNodeWithText("Access").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1-Tap Guided Permission Setup").assertIsDisplayed()

        composeRule.onNodeWithText("More").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("About & Creator Credits"))
        composeRule.onNodeWithText("About & Creator Credits").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("TRB Flow v1.0").assertIsDisplayed()
    }

    @Test
    fun `cursor move command plans screen sweep and updates live hud coordinates`() {
        runWithMainLooper {
            val plan = DecisionEngine.buildOfflineFallbackPlan("move cursor", emptyObs)
            val points = plan.commands.filter { it.type == CommandType.POINT }
            assertTrue("Expected multi-point cursor sweep", points.size >= 4)

            val first = engine.executeCommand(points.first(), ExecutionMode.ASSISTED)
            assertTrue(first.success)
            assertTrue(cursorOverlay.hudState.value.visible)
            assertEquals(points.first().args["x"]?.toInt(), cursorOverlay.hudState.value.normX)

            cursorOverlay.pulseClick(820, 740, "Click Target")
            assertTrue(cursorOverlay.hudState.value.isClicking)
            assertEquals(820, cursorOverlay.hudState.value.normX)
            assertEquals(740, cursorOverlay.hudState.value.normY)
        }
    }

    @Test
    fun `open settings and wifi settings resolve valid android system intents`() {
        val settingsPlan = DecisionEngine.buildOfflineFallbackPlan("open settings", emptyObs)
        assertTrue(settingsPlan.commands.any { it.type == CommandType.OPEN_APPLICATION })

        val res = appsHelper.launchBestMatch("settings")
        assertTrue("open settings should succeed", res.isSuccess)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(Settings.ACTION_SETTINGS, started.action)

        val wifiRes = appsHelper.launchBestMatch("wifi settings")
        assertTrue("open wifi settings should succeed", wifiRes.isSuccess)
        val wifiStarted = shadowOf(app).nextStartedActivity
        assertNotNull(wifiStarted)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, wifiStarted.action)
    }

    @Test
    fun `create file and zarchiver write code persist real workspace files`() {
        runWithMainLooper {
            val filePlan = DecisionEngine.buildOfflineFallbackPlan("create file notes.txt with launch checklist", emptyObs)
            val createCmd = filePlan.commands.first { it.type == CommandType.CREATE_FILE }
            val fileRes = engine.executeCommand(createCmd, ExecutionMode.ASSISTED)
            assertTrue(fileRes.success)
            val savedNote = File(fileCreator.workspaceDir(), "notes.txt")
            assertTrue(savedNote.exists())
            assertTrue(savedNote.readText().contains("launch checklist"))

            val codePlan = DecisionEngine.buildOfflineFallbackPlan("ZArchiver me python calculator code likh", emptyObs)
            val codeCmd = codePlan.commands.first { it.type == CommandType.WRITE_CODE }
            val codeRes = engine.executeCommand(codeCmd, ExecutionMode.ASSISTED)
            assertTrue(codeRes.success)
            val pyFile = File(fileCreator.workspaceDir(), "trb_calculator.py")
            assertTrue(pyFile.exists())
            assertTrue(pyFile.readText().contains("def calculate"))
            val cb = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            assertTrue(cb.primaryClip?.getItemAt(0)?.text?.toString()?.contains("def calculate") == true)
            val docRes = fileCreator.createDocument("safe_share.txt", "hello")
            assertTrue(docRes.isSuccess)
            assertTrue(docRes.getOrThrow().mediaStoreUri?.scheme != "file")
        }
    }

    @Test
    fun `youtube and chrome open and search launch expected https intents`() {
        runWithMainLooper {
            val ytPlan = DecisionEngine.buildOfflineFallbackPlan("open youtube and search lofi beats", emptyObs)
            val ytUrlCmd = ytPlan.commands.first { it.type == CommandType.OPEN_URL }
            val ytExec = engine.executeCommand(ytUrlCmd, ExecutionMode.ASSISTED)
            assertTrue(ytExec.success)
            val ytIntent = shadowOf(app).nextStartedActivity
            assertNotNull(ytIntent)
            assertEquals(Intent.ACTION_VIEW, ytIntent.action)
            assertTrue(ytIntent.dataString?.contains("youtube.com/results?search_query=lofi") == true)

            val chromePlan = DecisionEngine.buildOfflineFallbackPlan("open chrome and search android 15", emptyObs)
            val chromeCmd = chromePlan.commands.first { it.type == CommandType.OPEN_URL }
            val chromeExec = engine.executeCommand(chromeCmd, ExecutionMode.ASSISTED)
            assertTrue(chromeExec.success)
            val chromeIntent = shadowOf(app).nextStartedActivity
            assertNotNull(chromeIntent)
            assertTrue(chromeIntent.dataString?.contains("google.com/search?q=android") == true)

            assertTrue(appsHelper.launchBestMatch("youtube").isSuccess)
            assertTrue(appsHelper.launchBestMatch("chrome").isSuccess)
        }
    }

    @Test
    fun `research saves real markdown file even when offline`() {
        runWithMainLooper {
            val fastFailClient = OkHttpClient.Builder()
                .connectTimeout(250, TimeUnit.MILLISECONDS)
                .readTimeout(250, TimeUnit.MILLISECONDS)
                .build()
            val offlineMedia = MobileMediaAndWebHelper(app, fastFailClient, fileCreator)
            val plan = DecisionEngine.buildOfflineFallbackPlan("research Kotlin Coroutines", emptyObs)
            val researchCmd = plan.commands.first { it.type == CommandType.RESEARCH }
            assertEquals("Kotlin Coroutines", researchCmd.args["text"])

            val res = offlineMedia.runResearch("Kotlin Coroutines")
            assertTrue(res.isSuccess)
            val mdFile = File(fileCreator.workspaceDir(), "research_kotlin_coroutines.md")
            assertTrue("Expected saved research markdown file", mdFile.exists())
            assertTrue(mdFile.readText().contains("Kotlin Coroutines"))
        }
    }

    @Test
    fun `multitasking executes sequential compound workflow end to end`() {
        runWithMainLooper {
            val goal = "open settings and open chrome then create file multi_task.txt with automated multi ok"
            val plan = DecisionEngine.buildOfflineFallbackPlan(goal, emptyObs)
            assertTrue(plan.commands.any { it.type == CommandType.OPEN_APPLICATION && it.args["app"]?.contains("settings", true) == true })
            assertTrue(plan.commands.any { it.type == CommandType.OPEN_APPLICATION && it.args["app"]?.contains("chrome", true) == true })
            assertTrue(plan.commands.any { it.type == CommandType.CREATE_FILE && it.args["name"] == "multi_task.txt" })

            val orchestrator = AgentOrchestrator(
                interactionEngine = engine,
                providerRegistry = trbApp.providerRegistry,
                taskRepository = TaskRepository(trbApp.database.taskDao()),
            )
            orchestrator.submitGoal(
                goal = goal,
                settings = AppSettings(
                    executionMode = ExecutionMode.TAKEOVER,
                    actionConfirmBeforeSensitives = false,
                    spokenFeedbackEnabled = false,
                ),
            )

            var attempts = 0
            while (orchestrator.uiState.value.sessionState != SessionState.COMPLETED && attempts < 80) {
                delay(100L)
                attempts++
            }
            assertEquals(SessionState.COMPLETED, orchestrator.uiState.value.sessionState)
            val multiFile = File(fileCreator.workspaceDir(), "multi_task.txt")
            assertTrue(multiFile.exists())
            assertTrue(multiFile.readText().contains("automated multi ok"))
        }
    }

    @Test
    fun `gguf uri scheme uses file scheme and validates v3 magic header`() {
        val validFile = File(app.cacheDir, "test_tiny.gguf").apply {
            writeBytes(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))
        }
        val badFile = File(app.cacheDir, "corrupt.gguf").apply {
            writeText("<html>not a gguf</html>")
        }

        val uriStr = LocalGgufRuntime.buildModelUriString(validFile)
        assertTrue("LlamaHelper requires file:// URI", uriStr.startsWith("file:///"))
        assertTrue(LocalGgufRuntime.hasGgufMagic(validFile))
        assertTrue(GgufInspector.inspect(validFile).isValidGguf)
        assertEquals(3, GgufInspector.inspect(validFile).version)

        assertFalse(LocalGgufRuntime.hasGgufMagic(badFile))
        assertFalse(GgufInspector.inspect(badFile).isValidGguf)
    }

    @Test
    fun `keystore secret store handles save read delete gracefully`() {
        val store = KeystoreSecretStore(app)
        store.saveSecret(KeystoreSecretStore.KEY_OPENAI, "sk-test-1234567890")
        assertTrue(store.hasSecret(KeystoreSecretStore.KEY_OPENAI))
        assertEquals("sk-test-1234567890", store.getSecret(KeystoreSecretStore.KEY_OPENAI))
        store.deleteSecret(KeystoreSecretStore.KEY_OPENAI)
        assertFalse(store.hasSecret(KeystoreSecretStore.KEY_OPENAI))
    }
}
