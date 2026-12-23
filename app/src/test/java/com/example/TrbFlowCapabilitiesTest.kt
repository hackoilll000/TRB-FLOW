package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.AgentCommand
import com.example.core.model.CommandType
import com.example.core.model.ExecutionMode
import com.example.core.model.ParsedLine
import com.example.core.security.AppIntegrityGuard
import com.example.core.security.IntegrityStatus
import com.example.domain.agent.AgentOrchestrator
import com.example.domain.commands.CommandParser
import com.example.domain.safety.SafetyGate
import com.example.domain.safety.SafetyVerdict
import com.example.platform.media.MobileMediaAndWebHelper
import com.example.platform.overlay.AgentCursorOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.example.core.database.DownloadedModelEntity
import com.example.core.diagnostics.DeviceHardwareSnapshot
import com.example.domain.providers.LocalGgufRuntime
import com.example.domain.providers.LocalOnDeviceProvider
import com.example.domain.remote.GitHubUpdateChecker
import com.example.platform.accessibility.FreefallAccessibilityService
import com.example.platform.overlay.CursorShowcaseRunner
import com.example.ui.screens.CREATOR_YOUTUBE_SUBSCRIBE_URL
import org.robolectric.util.ReflectionHelpers
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrbFlowCapabilitiesTest {

    @Test
    fun `brand rename strings resolve to TRB Flow`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("TRB Flow", context.getString(R.string.app_name))
    }

    @Test
    fun `command parser handles all new omnipotent verbs and aliases`() {
        val openUrl = CommandParser.parseLine("browse \"wikipedia.org\"", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.OPEN_URL, openUrl.command.type)
        assertEquals("wikipedia.org", openUrl.command.args["url"])

        val research = CommandParser.parseLine("research \"Solar System\"", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.RESEARCH, research.command.type)
        assertEquals("Solar System", research.command.args["text"])

        val dlImg = CommandParser.parseLine("save_image \"mountain sunset\"", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.DOWNLOAD_IMAGE, dlImg.command.type)
        assertEquals("mountain sunset", dlImg.command.args["target"])

        val cam = CommandParser.parseLine("click_photo", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.CAPTURE_PHOTO, cam.command.type)

        val recAudio = CommandParser.parseLine("record_audio", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.RECORD_MEDIA, recAudio.command.type)
        assertEquals("audio", recAudio.command.args["kind"])

        val recVid = CommandParser.parseLine("record video", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.RECORD_MEDIA, recVid.command.type)
        assertEquals("video", recVid.command.args["kind"])

        val sketch = CommandParser.parseLine("sketch \"heart\"", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.DRAW_SKETCH, sketch.command.type)
        assertEquals("heart", sketch.command.args["text"])

        val vNote = CommandParser.parseLine("dictate \"buy groceries\"", mode = ExecutionMode.ASSISTED) as ParsedLine.Valid
        assertEquals(CommandType.VOICE_NOTE, vNote.command.type)
        assertEquals("buy groceries", vNote.command.args["text"])
    }

    @Test
    fun `orchestrator routes natural commands for web research camera recording drawing and voice notes`() {
        val urlCmd = AgentOrchestrator.parseDirectActions("open wikipedia.org", ExecutionMode.ASSISTED)
        assertEquals(CommandType.OPEN_URL, urlCmd.single().type)
        assertEquals("wikipedia.org", urlCmd.single().args["url"])

        val webType = AgentOrchestrator.parseDirectActions("type hello world on website", ExecutionMode.ASSISTED)
        assertEquals(CommandType.TYPE_TEXT, webType.single().type)
        assertEquals("hello world", webType.single().args["text"])

        val researchCmd = AgentOrchestrator.parseDirectActions("do a research on black holes", ExecutionMode.ASSISTED)
        assertEquals(CommandType.RESEARCH, researchCmd.single().type)
        assertEquals("black holes", researchCmd.single().args["text"])

        val imgTopic = AgentOrchestrator.parseDirectActions("download image of sunset", ExecutionMode.ASSISTED)
        assertEquals(CommandType.DOWNLOAD_IMAGE, imgTopic.single().type)
        assertEquals("sunset", imgTopic.single().args["target"])

        val imgUrl = AgentOrchestrator.parseDirectActions("download https://example.com/cat.png", ExecutionMode.ASSISTED)
        assertEquals(CommandType.DOWNLOAD_IMAGE, imgUrl.single().type)
        assertEquals("https://example.com/cat.png", imgUrl.single().args["target"])

        val photo = AgentOrchestrator.parseDirectActions("click image using camera", ExecutionMode.ASSISTED)
        assertEquals(CommandType.CAPTURE_PHOTO, photo.single().type)

        val videoRec = AgentOrchestrator.parseDirectActions("record video", ExecutionMode.ASSISTED)
        assertEquals(CommandType.RECORD_MEDIA, videoRec.single().type)
        assertEquals("video", videoRec.single().args["kind"])

        val audioRec = AgentOrchestrator.parseDirectActions("record audio", ExecutionMode.ASSISTED)
        assertEquals(CommandType.RECORD_MEDIA, audioRec.single().type)
        assertEquals("audio", audioRec.single().args["kind"])

        val drawCmd = AgentOrchestrator.parseDirectActions("draw a heart on the note", ExecutionMode.ASSISTED)
        assertEquals(CommandType.DRAW_SKETCH, drawCmd.single().type)
        assertEquals("heart", drawCmd.single().args["text"])

        val voiceLive = AgentOrchestrator.parseDirectActions("write live voice into notes", ExecutionMode.ASSISTED)
        assertEquals(CommandType.VOICE_NOTE, voiceLive.single().type)

        // Ensure gallery visual search remains intact
        val clauses = AgentOrchestrator.splitCommandClauses("open gallery and find an image about a dog")
        assertEquals(2, clauses.size)
        assertEquals(CommandType.OPEN_APPLICATION, AgentOrchestrator.parseDirectActions(clauses[0], ExecutionMode.ASSISTED).single().type)
        val findCmd = AgentOrchestrator.parseDirectActions(clauses[1], ExecutionMode.ASSISTED).single()
        assertEquals(CommandType.FIND_IN_APP, findCmd.type)
        assertEquals("dog", findCmd.args["query"])
    }

    @Test
    fun `safety gate blocks SSRF local and file URLs and enforces dry-run mode on new capabilities`() {
        val localLoopback = AgentCommand(index = 0, type = CommandType.OPEN_URL, rawLine = "open_url \"http://127.0.0.1/admin\"", args = mapOf("url" to "http://127.0.0.1/admin"))
        assertTrue(SafetyGate.evaluate(localLoopback, ExecutionMode.ASSISTED, null) is SafetyVerdict.Block)

        val fileScheme = AgentCommand(index = 1, type = CommandType.DOWNLOAD_IMAGE, rawLine = "download_image \"file:///etc/passwd\"", args = mapOf("target" to "file:///etc/passwd"))
        assertTrue(SafetyGate.evaluate(fileScheme, ExecutionMode.ASSISTED, null) is SafetyVerdict.Block)

        val lanUrl = AgentCommand(index = 2, type = CommandType.OPEN_URL, rawLine = "open_url \"http://192.168.1.1\"", args = mapOf("url" to "192.168.1.1"))
        assertTrue(SafetyGate.evaluate(lanUrl, ExecutionMode.ASSISTED, null) is SafetyVerdict.Block)

        val passiveCommands = listOf(
            AgentCommand(index = 0, type = CommandType.OPEN_URL, rawLine = "open_url \"https://example.com\"", args = mapOf("url" to "https://example.com")),
            AgentCommand(index = 1, type = CommandType.RESEARCH, rawLine = "research \"Mars\"", args = mapOf("text" to "Mars")),
            AgentCommand(index = 2, type = CommandType.DOWNLOAD_IMAGE, rawLine = "download_image \"moon\"", args = mapOf("target" to "moon")),
            AgentCommand(index = 3, type = CommandType.CAPTURE_PHOTO, rawLine = "take_photo", args = emptyMap()),
            AgentCommand(index = 4, type = CommandType.RECORD_MEDIA, rawLine = "record video", args = mapOf("kind" to "video")),
            AgentCommand(index = 5, type = CommandType.DRAW_SKETCH, rawLine = "draw \"star\"", args = mapOf("text" to "star")),
            AgentCommand(index = 6, type = CommandType.VOICE_NOTE, rawLine = "voice_note \"hello\"", args = mapOf("text" to "hello")),
        )
        passiveCommands.forEach { cmd ->
            assertTrue("Expected DryRunOnly for ${cmd.type}", SafetyGate.evaluate(cmd, ExecutionMode.DRY_RUN, null) is SafetyVerdict.DryRunOnly)
            assertTrue("Expected DryRunOnly in Guide for ${cmd.type}", SafetyGate.evaluate(cmd, ExecutionMode.GUIDE, null) is SafetyVerdict.DryRunOnly)
            assertFalse("Expected non-block in Assisted for ${cmd.type}", SafetyGate.evaluate(cmd, ExecutionMode.ASSISTED, null) is SafetyVerdict.Block)
        }
    }

    @Test
    fun `canvas sketch generator renders and saves a non-empty PNG file`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = MobileMediaAndWebHelper.drawSketchImage(context, "heart")
        assertTrue("Expected sketch generation success, got ${result.exceptionOrNull()}", result.isSuccess)
        val saved = result.getOrThrow()
        assertTrue(saved.fileName.endsWith(".png"))
        assertTrue(saved.bytesWritten > 1024)
        assertTrue(saved.displayPath.contains("TRB Flow"))
        saved.uriString?.takeIf { it.startsWith("file://") }?.let { uriStr ->
            File(android.net.Uri.parse(uriStr).path!!).delete()
        }
    }

    @Test
    fun `integrity guard blocks repackaged applicationId and overlay detach is crash-safe`() {
        val repackaged = AppIntegrityGuard.evaluateIntegrity(
            actualPackageName = "com.clone.modded.trbflow",
            expectedPackageName = AppIntegrityGuard.EXPECTED_APPLICATION_ID,
            actualSha256 = "aabbcc11",
            expectedSha256 = "aabbcc11",
        )
        assertEquals(IntegrityStatus.TAMPER_DETECTED, repackaged.status)
        assertEquals(AppIntegrityGuard.TAMPER_MESSAGE, repackaged.message)

        val valid = AppIntegrityGuard.evaluateIntegrity(
            actualPackageName = AppIntegrityGuard.EXPECTED_APPLICATION_ID,
            expectedPackageName = AppIntegrityGuard.EXPECTED_APPLICATION_ID,
            actualSha256 = "AABBCC11",
            expectedSha256 = "aabbcc11",
        )
        assertEquals(IntegrityStatus.VERIFIED, valid.status)

        // Overlay detach when unattached should never throw
        AgentCursorOverlay.detach()
        assertFalse(AgentCursorOverlay.isVisible.value)
    }

    @Test
    fun `local gguf runtime validates model compatibility and low memory bounds accurately`() {
        val prevAbis = android.os.Build.SUPPORTED_ABIS
        ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_ABIS", arrayOf("arm64-v8a"))
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val tempModelFile = File(context.cacheDir, "qwen2.5-0.5b-instruct-q4_k_m.gguf").apply {
                writeBytes(ByteArray(64) { 0x47 })
            }
            try {
                val runtime = LocalGgufRuntime()
                val baseModel = DownloadedModelEntity(
                    id = "qwen-test",
                    repoId = "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
                    fileName = tempModelFile.name,
                    localPath = tempModelFile.absolutePath,
                    sizeBytes = tempModelFile.length(),
                    sha256Expected = null,
                    sha256Actual = null,
                    format = "GGUF",
                    architecture = "qwen2",
                    quantization = "Q4_K_M",
                    capability = "GENERAL",
                    license = "Apache-2.0",
                    contextLength = 2048,
                    ggufVersion = 3,
                    tensorCount = 100L,
                    isVerified = true,
                    estimatedRamMb = 420L,
                    installedAtMs = 1L,
                    isLoaded = false,
                    compatibilityNote = "OK",
                )
                val baseHw = DeviceHardwareSnapshot(
                    appVersion = "1.0",
                    manufacturer = "Google",
                    model = "Pixel",
                    androidVersion = "15",
                    apiLevel = 35,
                    supportedAbis = listOf("arm64-v8a"),
                    isArm64 = true,
                    totalRamMb = 4096L,
                    availableRamMb = 1200L,
                    isLowMemory = false,
                    freeStorageMb = 8000L,
                    totalStorageMb = 16000L,
                    isOnline = false,
                    recommendedMaxModelGb = 2.0,
                    isMiuiLikely = false,
                )

                // Should pass even if Android flags isLowMemory when availableRamMb > 200
                val (okLowFlag, _) = runtime.canLoadModel(baseModel, baseHw.copy(isLowMemory = true, availableRamMb = 650L))
                assertTrue(okLowFlag)

                // Should fail when availableRamMb is critically low (<= 200 MB) and isLowMemory = true
                val (okCritical, criticalMsg) = runtime.canLoadModel(baseModel, baseHw.copy(isLowMemory = true, availableRamMb = 150L))
                assertFalse(okCritical)
                assertTrue(criticalMsg.contains("critically low", ignoreCase = true))

                // Should reject split shards, auxiliary adapters, and missing files
                val (okSplit, _) = runtime.canLoadModel(baseModel.copy(fileName = "model-00001-of-00002.gguf"), baseHw)
                assertFalse(okSplit)
                val (okLora, _) = runtime.canLoadModel(baseModel.copy(fileName = "mmproj-model-f16.gguf"), baseHw)
                assertFalse(okLora)
                val (okMissing, _) = runtime.canLoadModel(baseModel.copy(localPath = File(context.cacheDir, "missing.gguf").absolutePath), baseHw)
                assertFalse(okMissing)

                // Should reject when device total RAM cannot fit even minimal 512-ctx KV cache
                val (okTinyRam, _) = runtime.canLoadModel(baseModel, baseHw.copy(totalRamMb = 256L))
                assertFalse(okTinyRam)
            } finally {
                tempModelFile.delete()
            }
        } finally {
            ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_ABIS", prevAbis)
        }
    }

    @Test
    fun `local gguf prompt formatter preserves native templates and formats model families`() {
        val runtime = LocalGgufRuntime()

        val nativeGemma = "<start_of_turn>user\nhi<end_of_turn>\n<start_of_turn>model\n"
        assertEquals(
            nativeGemma,
            runtime.formatPromptForModel("gemma-2-2b.gguf", "sys", "hi", nativeGemma),
        )

        val nativeChatMl = "<|im_start|>system\nsys<|im_end|>\n<|im_start|>user\nhi<|im_end|>\n<|im_start|>assistant\n"
        assertEquals(
            nativeChatMl,
            runtime.formatPromptForModel("qwen2.5.gguf", "sys", "hi", nativeChatMl),
        )

        val nativeMistral = "[INST] sys\n\nhi [/INST]"
        assertEquals(
            nativeMistral,
            runtime.formatPromptForModel("mistral-7b.gguf", "sys", "hi", nativeMistral),
        )

        val llama3Prompt = runtime.formatPromptForModel("Llama-3.2-1B-Instruct-Q4_K_M.gguf", "sys", "hi", null)
        assertTrue(llama3Prompt.contains("<|start_header_id|>assistant<|end_header_id|>"))

        val phi3Prompt = runtime.formatPromptForModel("Phi-3.5-mini-instruct.gguf", "sys", "hi", "")
        assertTrue(phi3Prompt.contains("<|assistant|>"))

        val qwenFallback = runtime.formatPromptForModel("Qwen2.5-0.5B-Instruct.gguf", "sys", "hi", "raw text without role marker")
        assertTrue(qwenFallback.contains("<|im_start|>assistant"))
    }

    @Test
    fun `local on-device provider distinguishes action requests from factual Q and A`() {
        assertTrue(LocalOnDeviceProvider.isActionRequest("open youtube"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("download image of sunset"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("research mars"))
        assertTrue(LocalOnDeviceProvider.isActionRequest("what's on screen?"))

        assertFalse(LocalOnDeviceProvider.isActionRequest("what is gravity?"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("how does Wi-Fi work?"))
        assertFalse(LocalOnDeviceProvider.isActionRequest("explain quantum physics"))
    }

    @Test
    fun `youtube cursor showcase classifies Subscribe vs Subscribed safely`() {
        assertEquals(
            FreefallAccessibilityService.Companion.SubscribeMatch.SUBSCRIBE,
            FreefallAccessibilityService.classifySubscribeNode("Subscribe", ""),
        )
        assertEquals(
            FreefallAccessibilityService.Companion.SubscribeMatch.SUBSCRIBE,
            FreefallAccessibilityService.classifySubscribeNode("", "Subscribe to TRB fireops"),
        )
        assertEquals(
            FreefallAccessibilityService.Companion.SubscribeMatch.ALREADY_SUBSCRIBED,
            FreefallAccessibilityService.classifySubscribeNode("Subscribed", ""),
        )
        assertEquals(
            FreefallAccessibilityService.Companion.SubscribeMatch.ALREADY_SUBSCRIBED,
            FreefallAccessibilityService.classifySubscribeNode("", "Unsubscribe from TRB fireops"),
        )
        assertEquals(
            FreefallAccessibilityService.Companion.SubscribeMatch.NONE,
            FreefallAccessibilityService.classifySubscribeNode("Watch video", "Channel card"),
        )
        assertEquals("TRB fireops", CursorShowcaseRunner.CHANNEL_SEARCH_QUERY)
        assertTrue(CREATOR_YOUTUBE_SUBSCRIBE_URL.contains("@trbfireops"))
        assertTrue(CREATOR_YOUTUBE_SUBSCRIBE_URL.contains("sub_confirmation=1"))
    }

    @Test
    fun `github update checker detects newer release tags accurately`() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.2.0", "1.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.0.1", "1.9.9"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("0.9.5", "1.0"))
        assertTrue(GitHubUpdateChecker.DEFAULT_GITHUB_UPDATE_REPO.startsWith("https://github.com/"))
    }
}
