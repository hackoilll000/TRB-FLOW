package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.DownloadedModelEntity
import com.example.core.database.TaskDao
import com.example.core.database.TaskEntity
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.core.model.ActionResult
import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ErrorCodes
import com.example.core.model.ExecutionMode
import com.example.core.model.ObservationSource
import com.example.core.model.ParsedLine
import com.example.core.model.RiskLevel
import com.example.core.model.ScreenObservation
import com.example.core.model.SessionState
import com.example.core.model.UiNodeInfo
import com.example.core.permissions.PermissionStatusHelper
import com.example.core.security.KeystoreSecretStore
import com.example.core.security.SecretRedactor
import com.example.data.history.TaskRepository
import com.example.data.preferences.AppSettings
import com.example.domain.agent.AgentOrchestrator
import com.example.domain.agent.AndroidInteractionEngine
import com.example.domain.commands.CommandParser
import com.example.domain.decision.DecisionKind
import com.example.domain.decision.DecisionRequest
import com.example.domain.decision.HeuristicDecisionEngine
import com.example.domain.huggingface.ModelDownloadManager
import com.example.domain.providers.AIProvider
import com.example.domain.providers.AgentChunk
import com.example.domain.providers.AgentRequest
import com.example.domain.providers.LocalGgufRuntime
import com.example.domain.providers.LocalOnDeviceProvider
import com.example.domain.providers.ProviderCapabilities
import com.example.domain.providers.ProviderDescriptor
import com.example.domain.providers.ProviderRegistry
import com.example.domain.providers.ProviderStatus
import com.example.domain.safety.SafetyGate
import com.example.domain.safety.SafetyVerdict
import com.example.platform.overlay.AgentCursorOverlay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FreefallQaTest {

    @Test
    fun `provider registry automatically falls back to local offline when cloud key is absent`() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val secretStore = KeystoreSecretStore(ctx)
        val registry = ProviderRegistry(
            secretStore = secretStore,
            httpClient = OkHttpClient(),
            localGgufRuntime = LocalGgufRuntime(),
        )
        val provider = registry.providerFor(AppSettings(selectedProviderId = "openai"))
        assertEquals("local_offline", provider.descriptor.id)
    }

    @Test
    fun `local runtime canLoadModel validates missing unverified split lora and fitting files`() {
        val hw = DeviceHardwareSnapshot(
            appVersion = "1.0",
            manufacturer = "Xiaomi",
            model = "Redmi Note 9 Pro",
            androidVersion = "11",
            apiLevel = 30,
            supportedAbis = listOf("arm64-v8a"),
            isArm64 = true,
            totalRamMb = 6144L,
            availableRamMb = 3200L,
            isLowMemory = false,
            freeStorageMb = 12_000L,
            totalStorageMb = 64_000L,
            isOnline = true,
            recommendedMaxModelGb = 2.2,
            isMiuiLikely = true,
        )
        val runtime = LocalGgufRuntime()

        val missing = dummyEntity(id = "m1", path = "/nonexistent/model.gguf")
        assertFalse(runtime.canLoadModel(missing, hw).first)

        val tmp = File.createTempFile("freefall_qa", ".gguf").apply {
            writeBytes(ByteArray(128))
            deleteOnExit()
        }
        val unverified = dummyEntity(id = "m2", path = tmp.absolutePath, verified = false)
        assertFalse(runtime.canLoadModel(unverified, hw).first)

        val split = dummyEntity(
            id = "m3",
            path = tmp.absolutePath,
            fileName = "Qwen-Q4_K_M-00001-of-00002.gguf",
        )
        assertFalse(runtime.canLoadModel(split, hw).first)

        val lora = dummyEntity(
            id = "m4",
            path = tmp.absolutePath,
            fileName = "adapter-LoRA.gguf",
        )
        assertFalse(runtime.canLoadModel(lora, hw).first)

        val valid = dummyEntity(
            id = "m5",
            path = tmp.absolutePath,
            fileName = "Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 491_400_032L,
        )
        assertTrue(runtime.canLoadModel(valid, hw).first)
    }

    @Test
    fun `safety gate blocks password nodes excluded packages and flags multilingual risk`() {
        val obsWithPassword = ScreenObservation(
            source = ObservationSource.ACCESSIBILITY_TREE,
            packageName = "com.example.bank",
            nodes = listOf(
                UiNodeInfo(
                    index = 0,
                    role = "EditText",
                    text = "",
                    contentDescription = "Password",
                    viewId = "pw",
                    boundsLeft = 0,
                    boundsTop = 0,
                    boundsRight = 100,
                    boundsBottom = 100,
                    isClickable = true,
                    isEditable = true,
                    isPassword = true,
                    packageName = "com.example.bank",
                )
            ),
        )
        val typePwCmd = AgentCommand(
            index = 0,
            rawLine = "el_type 0 \"secret\"",
            type = CommandType.ELEMENT_TYPE,
            args = mapOf("element_id" to "0", "text" to "secret"),
        )
        assertTrue(
            SafetyGate.evaluate(typePwCmd, ExecutionMode.ASSISTED, obsWithPassword, requireConfirmations = true) is SafetyVerdict.Block
        )

        val tapInExcluded = AgentCommand(
            index = 0,
            rawLine = "click 500 500",
            type = CommandType.TAP,
            args = mapOf("x" to "500", "y" to "500"),
        )
        assertTrue(
            SafetyGate.evaluate(
                tapInExcluded,
                ExecutionMode.ASSISTED,
                obsWithPassword,
                requireConfirmations = true,
                excludedPackages = setOf("com.example.bank"),
            ) is SafetyVerdict.Block
        )

        val hindiPayment = AgentCommand(
            index = 1,
            rawLine = "type \"रुपये भेजें\"",
            type = CommandType.TYPE_TEXT,
            args = mapOf("text" to "रुपये भेजें"),
        )
        val hiVerdict = SafetyGate.evaluate(hindiPayment, ExecutionMode.ASSISTED, null, requireConfirmations = true)
        assertTrue(hiVerdict is SafetyVerdict.RequireConfirmation)

        val bengaliDelete = AgentCommand(
            index = 2,
            rawLine = "type \"মুছে ফেলুন\"",
            type = CommandType.TYPE_TEXT,
            args = mapOf("text" to "মুছে ফেলুন"),
        )
        val bnVerdict = SafetyGate.evaluate(bengaliDelete, ExecutionMode.ASSISTED, null, requireConfirmations = true)
        assertTrue(bnVerdict is SafetyVerdict.RequireConfirmation)
    }

    @Test
    fun `command parser handles aliases streaming splits and dangerous verb rejection`() {
        val parser = CommandParser.LineParser(ExecutionMode.ASSISTED)
        val part1 = parser.feed("tap 50")
        assertTrue(part1.isEmpty())
        val part2 = parser.feed("0 600\nscroll down 1\nshell rm -rf /\n")
        assertEquals(3, part2.size)
        val flushed = parser.flush()
        assertTrue(flushed.isEmpty())

        assertTrue(part2[0] is ParsedLine.Valid)
        val tap = (part2[0] as ParsedLine.Valid).command
        assertEquals(CommandType.TAP, tap.type)
        assertEquals("500", tap.args["x"])
        assertEquals("600", tap.args["y"])

        assertTrue(part2[2] is ParsedLine.Rejected)
    }

    @Test
    fun `orchestrator handles natural reply without spam blocks shell and enforces dry run`() = runBlocking {
        val fakeDao = InMemoryTaskDao()
        val fakeEngine = FakeInteractionEngine()
        val fakeProvider = FakeStreamingProvider(
            chunks = listOf(
                "Hello from offline AI!\n",
                "shell rm -rf /\n",
                "click 500 500\n",
            )
        )
        val registry = FakeSingleProviderRegistry(fakeProvider)
        val orchestrator = AgentOrchestrator(
            providerRegistry = registry,
            interactionEngine = fakeEngine,
            taskRepository = TaskRepository(fakeDao),
            voiceController = null,
        )

        orchestrator.startTask(
            prompt = "Hello test",
            settings = AppSettings(executionMode = ExecutionMode.DRY_RUN, saveTaskHistory = true),
        )

        val done = withTimeout(5_000L) {
            orchestrator.session.first { it.state == SessionState.READY }
        }
        assertTrue(done.assistantReply.contains("Hello from offline AI!"))
        assertTrue(done.steps.any { it.riskLevel == RiskLevel.BLOCKED && it.rawCommand.contains("shell") })
        assertTrue(done.steps.any { it.verb == "click" && it.status == "Dry-run" })
        // Dry-run must NEVER invoke interactionEngine.execute
        assertTrue(fakeEngine.executedCommands.isEmpty())
    }

    @Test
    fun `cursor overlay toggle and permission snapshot network readiness work cleanly`() {
        AgentCursorOverlay.setEnabled(false)
        assertFalse(AgentCursorOverlay.isEnabled.value)
        AgentCursorOverlay.setEnabled(true)
        assertTrue(AgentCursorOverlay.isEnabled.value)

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        if (net != null) {
            val caps = ShadowNetworkCapabilities.newInstance()
            shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowOf(cm).setNetworkCapabilities(net, caps)
        }
        val snapshot = PermissionStatusHelper.inspect(ctx)
        assertTrue(snapshot.networkConnected || net == null)
    }

    @Test
    fun `download manager formatSize formats bytes kb mb and gb accurately`() {
        assertEquals("512 B", ModelDownloadManager.formatSize(512L))
        assertEquals("2.0 KB", ModelDownloadManager.formatSize(2048L))
        assertEquals("1.5 MB", ModelDownloadManager.formatSize(1_572_864L))
        assertEquals("1.00 GB", ModelDownloadManager.formatSize(1_073_741_824L))
    }

    @Test
    fun `secret redactor masks registered secrets cleanly`() {
        SecretRedactor.registerSecret("sk-test-secret-value-9999")
        val redacted = SecretRedactor.redact("Authorization: Bearer sk-test-secret-value-9999")
        assertFalse(redacted.contains("sk-test-secret-value-9999"))
    }

    @Test
    fun `decision engine accepts short greetings in english and hindi`() {
        val engine = HeuristicDecisionEngine()
        assertTrue(engine.decide(DecisionRequest(DecisionKind.IS_FOR_ASSISTANT, userPrompt = "hi")).answer)
        assertTrue(engine.decide(DecisionRequest(DecisionKind.IS_FOR_ASSISTANT, userPrompt = "ok")).answer)
        assertTrue(engine.decide(DecisionRequest(DecisionKind.IS_FOR_ASSISTANT, userPrompt = "जी")).answer)
        assertFalse(engine.decide(DecisionRequest(DecisionKind.IS_FOR_ASSISTANT, userPrompt = "")).answer)
        assertFalse(engine.decide(DecisionRequest(DecisionKind.IS_FOR_ASSISTANT, userPrompt = "nevermind")).answer)
    }

    @Test
    fun `local provider distinguishes chat from multilingual action requests`() {
        assertFalse(LocalOnDeviceProvider.isActionRequest("hi"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("Explain gravity simply"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("भारत की राजधानी क्या है?"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("Open Settings"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("सेटिंग खोलो"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("youtube kholo"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("scroll down"))
    }

    @Test
    fun `orchestrator preserves SAY reply text instead of overwriting with done count`() = runBlocking {
        val fakeDao = InMemoryTaskDao()
        val fakeEngine = FakeInteractionEngine()
        val fakeProvider = FakeStreamingProvider(
            chunks = listOf(
                "say \"Namaste! Main offline AI hoon.\"\n",
                "done \"\"\n",
            )
        )
        val orchestrator = AgentOrchestrator(
            providerRegistry = FakeSingleProviderRegistry(fakeProvider),
            interactionEngine = fakeEngine,
            taskRepository = TaskRepository(fakeDao),
            voiceController = null,
        )

        orchestrator.startTask(
            prompt = "hi",
            settings = AppSettings(executionMode = ExecutionMode.ASSISTED, saveTaskHistory = true),
        )

        val done = withTimeout(5_000L) {
            orchestrator.session.first { it.state == SessionState.READY }
        }
        assertEquals("Namaste! Main offline AI hoon.", done.assistantReply)
        assertFalse(done.assistantReply.contains("Done ("))
        assertTrue(done.steps.any { it.verb == "say" && it.status == "Replied" })
    }

    @Test
    fun `orchestrator direct action router runs safe commands in assisted mode and blocks in dry run`() = runBlocking {
        val fakeDao = InMemoryTaskDao()
        val fakeEngine = FakeInteractionEngine()
        val orchestrator = AgentOrchestrator(
            providerRegistry = FakeSingleProviderRegistry(FakeStreamingProvider(emptyList())),
            interactionEngine = fakeEngine,
            taskRepository = TaskRepository(fakeDao),
            voiceController = null,
        )

        // Assisted mode executes safe open command directly without needing slow model roundtrip
        orchestrator.startTask(
            prompt = "सेटिंग खोलो",
            settings = AppSettings(executionMode = ExecutionMode.ASSISTED, saveTaskHistory = false),
        )
        val assistedDone = withTimeout(5_000L) {
            orchestrator.session.first { it.state == SessionState.READY }
        }
        assertEquals(1, fakeEngine.executedCommands.size)
        assertEquals(CommandType.OPEN_APPLICATION, fakeEngine.executedCommands.first().type)
        assertEquals("सेटिंग", fakeEngine.executedCommands.first().args["app"])
        assertTrue(assistedDone.assistantReply.contains("Executed"))

        // Dry-run mode must NOT execute the command
        fakeEngine.executedCommands.clear()
        orchestrator.startTask(
            prompt = "Open Settings",
            settings = AppSettings(executionMode = ExecutionMode.DRY_RUN, saveTaskHistory = false),
        )
        val dryRunDone = withTimeout(5_000L) {
            orchestrator.session.first { it.state == SessionState.READY && it.prompt == "Open Settings" }
        }
        assertTrue(fakeEngine.executedCommands.isEmpty())
        assertTrue(dryRunDone.steps.any { it.status == "Dry-run" })
        assertTrue(dryRunDone.assistantReply.contains("Ask & Act"))
    }

    @Test
    fun `direct action parser ignores questions and general prose`() {
        assertEquals(null, AgentOrchestrator.parseDirectAction("how do I open settings?", ExecutionMode.ASSISTED))
        assertEquals(null, AgentOrchestrator.parseDirectAction("open source AI models", ExecutionMode.ASSISTED))
        assertEquals(null, AgentOrchestrator.parseDirectAction("Explain gravity simply", ExecutionMode.ASSISTED))
        assertEquals(CommandType.SCROLL, AgentOrchestrator.parseDirectAction("नीचे स्क्रॉल करो", ExecutionMode.ASSISTED)?.type)
        assertEquals(CommandType.BACK, AgentOrchestrator.parseDirectAction("go back", ExecutionMode.ASSISTED)?.type)
    }

    @Test
    fun `local provider recognizes extended english hindi and hinglish screen actions`() {
        assertTrue(LocalOnDeviceProvider.isActionRequest("youtube par song search karo"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("notifications dikhao"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("wifi settings kholo"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("search cats"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("turn on bluetooth"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("how do I turn on wifi?"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("what is bluetooth?"))
    }

    @Test
    fun `orchestrator splits chained commands across english hindi and hinglish conjunctions`() {
        val en = AgentOrchestrator.splitCommandClauses("Open Settings and tap Bluetooth")
        assertEquals(listOf("Open Settings", "tap Bluetooth"), en)

        val hi = AgentOrchestrator.splitCommandClauses("YouTube kholo aur search Arijit")
        assertEquals(listOf("YouTube kholo", "search Arijit"), hi)
    }

    @Test
    fun `direct action parser taps visible non password nodes and ignores password nodes`() {
        val obs = ScreenObservation(
            source = ObservationSource.ACCESSIBILITY_TREE,
            packageName = "com.android.settings",
            nodes = listOf(
                UiNodeInfo(
                    index = 0,
                    role = "EditText",
                    text = "Bluetooth Password",
                    contentDescription = "Bluetooth Password",
                    viewId = "pw_field",
                    boundsLeft = 0,
                    boundsTop = 0,
                    boundsRight = 400,
                    boundsBottom = 100,
                    isClickable = true,
                    isEditable = true,
                    isPassword = true,
                    packageName = "com.android.settings",
                ),
                UiNodeInfo(
                    index = 1,
                    role = "TextView",
                    text = "Bluetooth",
                    contentDescription = "Bluetooth",
                    viewId = "bt_row",
                    boundsLeft = 0,
                    boundsTop = 120,
                    boundsRight = 400,
                    boundsBottom = 220,
                    isClickable = true,
                    isEditable = false,
                    isPassword = false,
                    packageName = "com.android.settings",
                ),
            ),
        )
        val btCmds = AgentOrchestrator.parseDirectActions("tap Bluetooth", ExecutionMode.ASSISTED, obs)
        assertEquals(1, btCmds.size)
        assertEquals(CommandType.ELEMENT_PRESS, btCmds.first().type)
        assertEquals("1", btCmds.first().args["element_id"])

        val pwOnlyObs = obs.copy(nodes = listOf(obs.nodes.first()))
        val pwCmds = AgentOrchestrator.parseDirectActions("tap Bluetooth Password", ExecutionMode.ASSISTED, pwOnlyObs)
        assertTrue(pwCmds.isEmpty())
    }

    @Test
    fun `orchestrator runs chained commands in assisted mode with re-observation and blocks in dry run`() = runBlocking {
        val fakeDao = InMemoryTaskDao()
        val fakeEngine = FakeInteractionEngine()
        val orchestrator = AgentOrchestrator(
            providerRegistry = FakeSingleProviderRegistry(FakeStreamingProvider(emptyList())),
            interactionEngine = fakeEngine,
            taskRepository = TaskRepository(fakeDao),
            voiceController = null,
        )

        orchestrator.startTask(
            prompt = "Open Settings and scroll down",
            settings = AppSettings(executionMode = ExecutionMode.ASSISTED, saveTaskHistory = false),
        )
        withTimeout(5_000L) {
            orchestrator.session.first { it.state == SessionState.READY && it.prompt == "Open Settings and scroll down" }
        }
        assertEquals(2, fakeEngine.executedCommands.size)
        assertEquals(CommandType.OPEN_APPLICATION, fakeEngine.executedCommands[0].type)
        assertEquals(CommandType.SCROLL, fakeEngine.executedCommands[1].type)
        assertTrue(fakeEngine.observeCount >= 2)

        fakeEngine.executedCommands.clear()
        orchestrator.startTask(
            prompt = "Open Settings and scroll down",
            settings = AppSettings(executionMode = ExecutionMode.DRY_RUN, saveTaskHistory = false),
        )
        val dryDone = withTimeout(5_000L) {
            orchestrator.session.first {
                it.state == SessionState.READY &&
                    it.prompt == "Open Settings and scroll down" &&
                    it.steps.any { step -> step.status == "Dry-run" }
            }
        }
        assertTrue(fakeEngine.executedCommands.isEmpty())
        assertTrue(dryDone.steps.any { it.status == "Dry-run" })
    }

    @Test
    fun `orchestrator flags needsAccessibilityPrompt when engine reports accessibility stopped`() = runBlocking {
        val fakeDao = InMemoryTaskDao()
        val fakeEngine = FakeInteractionEngine(
            forcedResult = ActionResult(
                success = false,
                message = "Accessibility service is not enabled.",
                errorCode = ErrorCodes.ACCESSIBILITY_STOPPED,
            ),
        )
        val orchestrator = AgentOrchestrator(
            providerRegistry = FakeSingleProviderRegistry(FakeStreamingProvider(emptyList())),
            interactionEngine = fakeEngine,
            taskRepository = TaskRepository(fakeDao),
            voiceController = null,
        )

        orchestrator.startTask(
            prompt = "scroll down",
            settings = AppSettings(executionMode = ExecutionMode.ASSISTED, saveTaskHistory = false),
        )
        val done = withTimeout(5_000L) {
            orchestrator.session.first { it.state == SessionState.READY && it.prompt == "scroll down" }
        }
        assertTrue(done.needsAccessibilityPrompt)
    }

    @Test
    fun `command parser accepts notifications and quick_settings press keys`() {
        val notif = CommandParser.parseLine("press notifications", mode = ExecutionMode.ASSISTED)
        assertTrue(notif is ParsedLine.Valid)
        assertEquals(CommandType.PRESS_KEY, (notif as ParsedLine.Valid).command.type)
        assertEquals("notifications", notif.command.args["key"])

        val qs = CommandParser.parseLine("press quick_settings", mode = ExecutionMode.ASSISTED)
        assertTrue(qs is ParsedLine.Valid)
        assertEquals(CommandType.PRESS_KEY, (qs as ParsedLine.Valid).command.type)
        assertEquals("quick_settings", qs.command.args["key"])
    }

    @Test
    fun `command parser parses create_file and find_in_app variants cleanly`() {
        val createPipe = CommandParser.parseLine("create_file \"notes.md\" | \"hello world\"", mode = ExecutionMode.ASSISTED)
        assertTrue(createPipe is ParsedLine.Valid)
        val createCmd = (createPipe as ParsedLine.Valid).command
        assertEquals(CommandType.CREATE_FILE, createCmd.type)
        assertEquals("notes.md", createCmd.args["name"])
        assertEquals("hello world", createCmd.args["content"])

        val findCmd = CommandParser.parseLine("find_in_app \"dog\"", mode = ExecutionMode.ASSISTED)
        assertTrue(findCmd is ParsedLine.Valid)
        assertEquals(CommandType.FIND_IN_APP, (findCmd as ParsedLine.Valid).command.type)
        assertEquals("dog", findCmd.command.args["query"])
    }

    @Test
    fun `orchestrator parses gallery visual dog search and mobile file creation requests`() {
        assertEquals("dog", AgentOrchestrator.extractSearchSubject("a image that is about a dog"))
        assertEquals("sunset", AgentOrchestrator.extractSearchSubject("photos of a sunset"))

        val clauses = AgentOrchestrator.splitCommandClauses("open gallery and find a image that is about a dog")
        assertEquals(listOf("open gallery", "find a image that is about a dog"), clauses)

        val openCmds = AgentOrchestrator.parseDirectActions(clauses[0], ExecutionMode.ASSISTED)
        assertEquals(1, openCmds.size)
        assertEquals(CommandType.OPEN_APPLICATION, openCmds.first().type)
        assertEquals("gallery", openCmds.first().args["app"])

        val findCmds = AgentOrchestrator.parseDirectActions(clauses[1], ExecutionMode.ASSISTED)
        assertEquals(1, findCmds.size)
        assertEquals(CommandType.FIND_IN_APP, findCmds.first().type)
        assertEquals("dog", findCmds.first().args["query"])

        val createSimple = AgentOrchestrator.parseDirectActions("create a file in mobile", ExecutionMode.ASSISTED)
        assertEquals(1, createSimple.size)
        assertEquals(CommandType.CREATE_FILE, createSimple.first().type)

        val createRich = AgentOrchestrator.parseDirectActions("make a note file named workout.txt with pushups and squats", ExecutionMode.ASSISTED)
        assertEquals(1, createRich.size)
        assertEquals(CommandType.CREATE_FILE, createRich.first().type)
        assertEquals("workout.txt", createRich.first().args["name"])
        assertEquals("pushups and squats", createRich.first().args["content"])
    }

    @Test
    fun `mobile file creator sanitizes path traversal and writes scoped documents cleanly`() {
        val safeName = com.example.platform.files.MobileFileCreator.sanitizeFileName("../../evil\\name?.md")
        assertFalse(safeName.contains(".."))
        assertFalse(safeName.contains('/'))
        assertFalse(safeName.contains('\\'))
        assertTrue(safeName.endsWith(".md"))

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val result = com.example.platform.files.MobileFileCreator.createTextDocument(
            context = ctx,
            rawFileName = "trbflow_qa_note.txt",
            rawContent = "Milk, eggs, offline AI test",
        )
        assertTrue("Expected file creation success, got ${result.exceptionOrNull()}", result.isSuccess)
        val created = result.getOrThrow()
        assertEquals("trbflow_qa_note.txt", created.fileName)
        assertTrue(created.bytesWritten > 0)
    }

    @Test
    fun `safety gate enforces dry run vs assisted mode for create_file and find_in_app`() {
        val createCmd = AgentCommand(
            index = 0,
            rawLine = "create_file \"todo.txt\" \"test\"",
            type = CommandType.CREATE_FILE,
            args = mapOf("name" to "todo.txt", "content" to "test"),
        )
        val findCmd = AgentCommand(
            index = 1,
            rawLine = "find_in_app \"dog\"",
            type = CommandType.FIND_IN_APP,
            args = mapOf("query" to "dog"),
        )
        assertTrue(SafetyGate.evaluate(createCmd, ExecutionMode.DRY_RUN, null, true) is SafetyVerdict.DryRunOnly)
        assertTrue(SafetyGate.evaluate(findCmd, ExecutionMode.DRY_RUN, null, true) is SafetyVerdict.DryRunOnly)
        assertTrue(SafetyGate.evaluate(createCmd, ExecutionMode.ASSISTED, null, true) is SafetyVerdict.Allow)
        assertTrue(SafetyGate.evaluate(findCmd, ExecutionMode.ASSISTED, null, true) is SafetyVerdict.Allow)
    }

    private fun dummyEntity(
        id: String,
        path: String,
        fileName: String = "model.gguf",
        sizeBytes: Long = 1024L,
        verified: Boolean = true,
    ) = DownloadedModelEntity(
        id = id,
        repoId = "org/repo",
        fileName = fileName,
        localPath = path,
        sizeBytes = sizeBytes,
        sha256Expected = null,
        sha256Actual = null,
        format = "GGUF",
        architecture = "qwen2",
        quantization = "Q4_K_M",
        capability = "Text",
        license = "apache-2.0",
        contextLength = 2048,
        ggufVersion = 3,
        tensorCount = 100L,
        isVerified = verified,
        estimatedRamMb = 600L,
        installedAtMs = 1L,
        isLoaded = false,
        compatibilityNote = "OK",
    )

    private class FakeInteractionEngine(
        private val forcedResult: ActionResult? = null,
    ) : AndroidInteractionEngine {
        val executedCommands = mutableListOf<AgentCommand>()
        var observeCount: Int = 0
        override suspend fun execute(command: AgentCommand): ActionResult {
            executedCommands.add(command)
            return forcedResult ?: ActionResult(true, "Executed ${command.type.verb}")
        }
        override suspend fun observeScreen(): ScreenObservation {
            observeCount++
            return ScreenObservation(source = ObservationSource.NONE)
        }
        override suspend fun pause() {}
        override suspend fun stop() {}
        override suspend fun resume() {}
    }

    private class FakeStreamingProvider(private val chunks: List<String>) : AIProvider {
        override val descriptor = ProviderDescriptor(
            id = "local_offline",
            displayName = "Fake Local",
            description = "Test provider",
            defaultModel = "test-model",
            defaultEndpoint = "",
            suggestedModels = listOf("test-model"),
            secretKeyName = null,
            capabilities = ProviderCapabilities(
                supportsStreaming = true,
                supportsVision = false,
                supportsStructuredOutput = false,
                requiresApiKey = false,
                isLocalEndpoint = true,
                billingNotice = "Offline test",
            ),
        )
        override suspend fun validateConnection(modelId: String, timeoutSec: Int) =
            ProviderStatus.Connected(1L, "ok")
        override suspend fun generatePlan(request: AgentRequest): Flow<AgentChunk> = flow {
            chunks.forEach { emit(AgentChunk(textDelta = it)) }
        }
    }

    private class FakeSingleProviderRegistry(private val provider: AIProvider) : ProviderRegistry(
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
