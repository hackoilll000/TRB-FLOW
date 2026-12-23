package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.TaskDao
import com.example.core.database.TaskEntity
import com.example.core.model.ActionResult
import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ExecutionMode
import com.example.core.model.ObservationSource
import com.example.core.model.ScreenObservation
import com.example.core.model.SessionState
import com.example.core.model.UiNodeInfo
import com.example.core.security.KeystoreSecretStore
import com.example.core.text.FuzzyMatcher
import com.example.data.history.TaskRepository
import com.example.data.preferences.AppSettings
import com.example.domain.agent.AgentOrchestrator
import com.example.domain.agent.AndroidInteractionEngine
import com.example.domain.providers.AIProvider
import com.example.domain.providers.AgentChunk
import com.example.domain.providers.AgentRequest
import com.example.domain.providers.LocalGgufRuntime
import com.example.domain.providers.LocalOnDeviceProvider
import com.example.domain.providers.ProviderCapabilities
import com.example.domain.providers.ProviderDescriptor
import com.example.domain.providers.ProviderRegistry
import com.example.domain.providers.ProviderStatus
import com.example.platform.accessibility.FreefallAccessibilityService
import com.example.platform.applications.InstalledAppsHelper
import com.example.platform.applications.LaunchableApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AgenticFuzzyAndSearchTest {

    @Test
    fun `damerau levenshtein treats transposition like chorme vs chrome as edit distance 1`() {
        assertEquals(1, FuzzyMatcher.damerauLevenshtein("chorme", "chrome"))
        assertTrue(FuzzyMatcher.similarityScore("chorme", "chrome") >= 80)
        assertTrue(FuzzyMatcher.similarityScore("chorme", "Google Chrome") >= 70)
        assertTrue(FuzzyMatcher.similarityScore("blutooth", "Bluetooth") >= 70)
        assertTrue(FuzzyMatcher.similarityScore("galery", "Gallery") >= 75)
        // Guard against short 3-letter unrelated collisions
        assertEquals(0, FuzzyMatcher.similarityScore("cat", "bat"))
    }

    @Test
    fun `installed apps helper resolves typos for stock and third party apps`() {
        assertEquals("Chrome", InstalledAppsHelper.resolveCanonicalAppName("chorme"))
        assertEquals("YouTube", InstalledAppsHelper.resolveCanonicalAppName("yootube"))
        assertEquals("Gallery", InstalledAppsHelper.resolveCanonicalAppName("galery"))
        assertEquals("WhatsApp", InstalledAppsHelper.resolveCanonicalAppName("watsap"))
        assertTrue(InstalledAppsHelper.isSettingsSubPanel("blutooth"))

        val fakeApps = listOf(
            LaunchableApp("Chrome", "com.android.chrome"),
            LaunchableApp("Google Photos", "com.google.android.apps.photos"),
            LaunchableApp("YouTube", "com.google.android.youtube"),
            LaunchableApp("Flipkart", "com.flipkart.android"),
            LaunchableApp("Settings", "com.android.settings"),
        )
        assertEquals("com.android.chrome", InstalledAppsHelper.findBestMatchingApp(fakeApps, "chorme")?.packageName)
        assertEquals("com.google.android.apps.photos", InstalledAppsHelper.findBestMatchingApp(fakeApps, "galery")?.packageName)
        assertEquals("com.flipkart.android", InstalledAppsHelper.findBestMatchingApp(fakeApps, "filpkart")?.packageName)

        val chromeTerms = InstalledAppsHelper.resolveAppSearchTerms("chorme")
        assertTrue(FreefallAccessibilityService.scoreAppLabelMatch("Chrome", chromeTerms) >= 85)
    }

    @Test
    fun `orchestrator handles typos unconjunctioned open+search hinglish and fuzzy tap`() {
        val clauses1 = AgentOrchestrator.splitCommandClauses("opne chorme and serch virat kohli")
        assertEquals(listOf("open chorme", "search virat kohli"), clauses1)
        assertEquals(CommandType.OPEN_APPLICATION, AgentOrchestrator.parseDirectActions(clauses1[0], ExecutionMode.ASSISTED).first().type)
        assertEquals(CommandType.FIND_IN_APP, AgentOrchestrator.parseDirectActions(clauses1[1], ExecutionMode.ASSISTED).first().type)

        // Without "and"
        val clauses2 = AgentOrchestrator.splitCommandClauses("open chorme search cricket")
        assertEquals(listOf("open chorme", "search cricket"), clauses2)

        // Hinglish combined
        val hiCmds = AgentOrchestrator.parseDirectActions("chorme me football dhundo", ExecutionMode.ASSISTED)
        assertEquals(2, hiCmds.size)
        assertEquals(CommandType.OPEN_APPLICATION, hiCmds[0].type)
        assertEquals("chorme", hiCmds[0].args["app"])
        assertEquals(CommandType.FIND_IN_APP, hiCmds[1].type)
        assertEquals("football", hiCmds[1].args["query"])

        // Preposition variant
        val inGallery = AgentOrchestrator.parseDirectActions("in galery find a image that is about a dog", ExecutionMode.ASSISTED)
        assertEquals(2, inGallery.size)
        assertEquals(CommandType.OPEN_APPLICATION, inGallery[0].type)
        assertEquals(CommandType.FIND_IN_APP, inGallery[1].type)
        assertEquals("dog", inGallery[1].args["query"])

        // Fuzzy tap while still blocking password node
        val obs = ScreenObservation(
            source = ObservationSource.ACCESSIBILITY_TREE,
            packageName = "com.android.settings",
            nodes = listOf(
                UiNodeInfo(0, "EditText", "Bluetooth Password", "", "", 0, 0, 100, 100, isClickable = true, isEditable = true, isPassword = true, packageName = "com.android.settings"),
                UiNodeInfo(1, "TextView", "Bluetooth", "", "", 0, 120, 100, 220, isClickable = true, isEditable = false, isPassword = false, packageName = "com.android.settings"),
            ),
        )
        val tapCmds = AgentOrchestrator.parseDirectActions("tap blutooth", ExecutionMode.ASSISTED, obs)
        assertEquals(1, tapCmds.size)
        assertEquals(CommandType.ELEMENT_PRESS, tapCmds.first().type)
        assertEquals("1", tapCmds.first().args["element_id"])

        assertTrue(LocalOnDeviceProvider.isActionRequest("opne chorme"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("what is chrome?"))
    }

    @Test
    fun `orchestrator runs open+search sequence AND hands off complex second step to AI planner`() = runBlocking {
        val dao = InMemoryTaskDao()
        val engine = FakeInteractionEngine()
        val aiProvider = FakeStreamingProvider(
            listOf(
                "say \"Here is the headline summary from Chrome.\"\n",
                "done \"Summarized screen.\"\n",
            )
        )
        val orchestrator = AgentOrchestrator(
            providerRegistry = FakeSingleRegistry(aiProvider),
            interactionEngine = engine,
            taskRepository = TaskRepository(dao),
            voiceController = null,
        )

        // 1. Typo open + search executes both steps end-to-end
        orchestrator.startTask(
            prompt = "opne chorme and serch cricket",
            settings = AppSettings(executionMode = ExecutionMode.ASSISTED, saveTaskHistory = false),
        )
        val searchDone = withTimeout(8_000L) {
            orchestrator.session.first { it.state == SessionState.READY && it.prompt == "opne chorme and serch cricket" }
        }
        assertEquals(2, engine.executedCommands.size)
        assertEquals(CommandType.OPEN_APPLICATION, engine.executedCommands[0].type)
        assertEquals("chorme", engine.executedCommands[0].args["app"])
        assertEquals(CommandType.FIND_IN_APP, engine.executedCommands[1].type)
        assertEquals("cricket", engine.executedCommands[1].args["query"])
        assertTrue(searchDone.steps.none { it.status == "Failed" })

        // 2. Mixed: direct step 1 (open chorme) + agentic AI planner handoff for step 2!
        engine.executedCommands.clear()
        aiProvider.capturedRequests.clear()
        orchestrator.startTask(
            prompt = "opne chorme and summarize this article cleanly",
            settings = AppSettings(executionMode = ExecutionMode.ASSISTED, saveTaskHistory = false),
        )
        val handoffDone = withTimeout(8_000L) {
            orchestrator.session.first { it.state == SessionState.READY && it.prompt == "opne chorme and summarize this article cleanly" }
        }
        assertEquals(1, engine.executedCommands.size)
        assertEquals(CommandType.OPEN_APPLICATION, engine.executedCommands.first().type)
        assertTrue("AI planner must be invoked for remaining clause", aiProvider.capturedRequests.isNotEmpty())
        assertTrue(aiProvider.capturedRequests.first().prompt.contains("summarize this article cleanly"))
        assertTrue(handoffDone.assistantReply.contains("Here is the headline summary from Chrome."))
    }

    private class FakeInteractionEngine : AndroidInteractionEngine {
        val executedCommands = mutableListOf<AgentCommand>()
        override suspend fun execute(command: AgentCommand): ActionResult {
            executedCommands.add(command)
            return ActionResult(true, "Executed ${command.type.verb}")
        }
        override suspend fun observeScreen(): ScreenObservation =
            ScreenObservation(source = ObservationSource.ACCESSIBILITY_TREE, packageName = "com.android.chrome")
        override suspend fun pause() {}
        override suspend fun stop() {}
        override suspend fun resume() {}
    }

    private class FakeStreamingProvider(private val chunks: List<String>) : AIProvider {
        val capturedRequests = mutableListOf<AgentRequest>()
        override val descriptor = ProviderDescriptor(
            id = "local_offline",
            displayName = "Fake Offline AI",
            description = "Test",
            defaultModel = "test",
            defaultEndpoint = "",
            suggestedModels = listOf("test"),
            secretKeyName = null,
            capabilities = ProviderCapabilities(true, false, false, false, true, "Offline"),
        )
        override suspend fun validateConnection(modelId: String, timeoutSec: Int) = ProviderStatus.Connected(1L, "ok")
        override suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk> {
            capturedRequests.add(request)
            return flow { chunks.forEach { emit(AgentChunk(textDelta = it)) } }
        }
    }

    private class FakeSingleRegistry(private val provider: AIProvider) : ProviderRegistry(
        secretStore = KeystoreSecretStore(ApplicationProvider.getApplicationContext()),
        httpClient = OkHttpClient(),
        localGgufRuntime = LocalGgufRuntime(),
    ) {
        override fun providerFor(settings: AppSettings): AIProvider = provider
    }

    private class InMemoryTaskDao : TaskDao {
        private val items = MutableStateFlow<List<TaskEntity>>(emptyList())
        override fun observeAll(): Flow<List<TaskEntity>> = items
        override fun search(query: String): Flow<List<TaskEntity>> = items
        override suspend fun getById(id: String): TaskEntity? = items.value.firstOrNull { it.id == id }
        override suspend fun upsert(entity: TaskEntity) {
            items.value = items.value.filterNot { it.id == entity.id } + entity
        }
        override suspend fun deleteById(id: String) {
            items.value = items.value.filterNot { it.id == id }
        }
        override suspend fun deleteAll() {
            items.value = emptyList()
        }
    }
}
