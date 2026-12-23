package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.DownloadedModelDao
import com.example.core.database.DownloadedModelEntity
import com.example.data.model_registry.LocalModelRepository
import com.example.domain.huggingface.DownloadStatus
import com.example.domain.huggingface.HfGgufFile
import com.example.domain.huggingface.HfModelSummary
import com.example.domain.huggingface.HuggingFaceApiClient
import com.example.domain.huggingface.ModelDownloadManager
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import java.io.File
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelDownloadManagerTest {

    private lateinit var context: Context
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var fakeDao: InMemoryDownloadedModelDao
    private lateinit var manager: ModelDownloadManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val net = cm.activeNetwork
        if (net != null) {
            val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
            org.robolectric.Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
            org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(net, caps)
        }
        val filesDir = context.filesDir.apply { mkdirs() }
        ShadowStatFs.registerStats(filesDir.absolutePath, 1_000_000, 1_000_000, 1_000_000)
        // Clean models dir before each test
        File(filesDir, "models").deleteRecursively()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"

        fakeDao = InMemoryDownloadedModelDao()
        manager = ModelDownloadManager(
            context = context,
            baseClient = OkHttpClient(),
            tokenProvider = { null },
            modelRepository = LocalModelRepository(fakeDao),
        )
    }

    @After
    fun tearDown() {
        server.stop(0)
        File(context.filesDir, "models").deleteRecursively()
    }

    @Test
    fun `hf api client parses lfs sha256 and url encodes nested resolve paths`() {
        val sha = "a".repeat(64)
        val oid = "b".repeat(64)
        val json = """
            {
              "id": "AtomicChat/Qwen4-35B-A3B-Uncensored-GGUF",
              "downloads": 1200,
              "likes": 45,
              "pipeline_tag": "text-generation",
              "tags": ["gguf", "license:apache-2.0"],
              "siblings": [
                {
                  "rfilename": "sub dir/model+v1.gguf",
                  "size": 100,
                  "lfs": {
                    "sha256": "$sha",
                    "size": 107287392,
                    "pointerSize": 134
                  }
                },
                {
                  "rfilename": "legacy.gguf",
                  "lfs": {
                    "oid": "$oid",
                    "size": 2048
                  }
                },
                {
                  "rfilename": "README.md",
                  "size": 500
                }
              ]
            }
        """.trimIndent()

        val client = HuggingFaceApiClient(OkHttpClient()) { null }
        val detail = client.parseModelDetailJson("AtomicChat/Qwen4-35B-A3B-Uncensored-GGUF", json)
        assertEquals(2, detail.ggufFiles.size)

        val legacy = detail.ggufFiles[0]
        assertEquals("legacy.gguf", legacy.fileName)
        assertEquals(2048L, legacy.sizeBytes)
        assertEquals(oid, legacy.sha256Oid)

        val nested = detail.ggufFiles[1]
        assertEquals("sub dir/model+v1.gguf", nested.fileName)
        assertEquals(107287392L, nested.sizeBytes)
        assertEquals(sha, nested.sha256Oid)
        assertEquals(
            "https://huggingface.co/AtomicChat/Qwen4-35B-A3B-Uncensored-GGUF/resolve/main/sub%20dir/model+v1.gguf",
            nested.downloadUrl,
        )
    }

    @Test
    fun `content range and gguf magic helpers behave accurately`() {
        assertEquals(107287392L, ModelDownloadManager.parseTotalFromContentRange("bytes */107287392"))
        assertEquals(107287392L, ModelDownloadManager.parseTotalFromContentRange("bytes 0-63/107287392"))
        assertEquals(64L, ModelDownloadManager.parseStartFromContentRange("bytes 64-127/256"))
        assertTrue(ModelDownloadManager.isGgufMagic("GGUF".toByteArray()))
        assertFalse(ModelDownloadManager.isGgufMagic("<!DO".toByteArray()))
    }

    @Test
    fun `http 416 retries cleanly from byte 0 instead of truncating to invalid gguf header error`() = runBlocking {
        val validGguf = buildValidGgufBytes(size = 64)
        val expectedSha = sha256Hex(validGguf)
        val requests = AtomicInteger(0)

        server.createContext("/model.gguf") { ex ->
            val attempt = requests.incrementAndGet()
            val range = ex.requestHeaders.getFirst("Range")
            if (attempt == 1 && range != null) {
                ex.responseHeaders.add("Content-Range", "bytes */${validGguf.size}")
                ex.sendResponseHeaders(416, -1)
                ex.close()
            } else {
                ex.responseHeaders.add("Content-Type", "application/octet-stream")
                ex.sendResponseHeaders(200, validGguf.size.toLong())
                ex.responseBody.use { it.write(validGguf) }
            }
        }

        // Seed a stale .part file that triggers HTTP 416 on resume
        val modelsDir = File(context.filesDir, "models").apply { mkdirs() }
        val stalePart = File(modelsDir, "AtomicChat_Test-GGUF_model.gguf.part")
        stalePart.writeBytes(ByteArray(32) { 0x01 })

        val summary = testSummary("AtomicChat/Test-GGUF")
        val file = HfGgufFile(
            fileName = "model.gguf",
            sizeBytes = validGguf.size.toLong(),
            sha256Oid = expectedSha,
            quantization = "Q4_K_M",
            downloadUrl = "$baseUrl/model.gguf",
        )
        manager.startDownload(summary, file)

        val terminal = awaitTerminal("${summary.repoId}::${file.fileName}")
        assertEquals(DownloadStatus.COMPLETED, terminal.status)
        assertEquals(2, requests.get())
        assertNotNull(fakeDao.getById("${summary.repoId}::${file.fileName}"))
    }

    @Test
    fun `empty 200 response reports clear byte-count error instead of missing gguf header`() = runBlocking {
        server.createContext("/empty.gguf") { ex ->
            ex.responseHeaders.add("Content-Type", "application/octet-stream")
            ex.sendResponseHeaders(200, 0)
            ex.close()
        }

        val summary = testSummary("AtomicChat/Empty-GGUF")
        val file = HfGgufFile("empty.gguf", 0L, null, "UNKNOWN", "$baseUrl/empty.gguf")
        manager.startDownload(summary, file)

        val terminal = awaitTerminal("${summary.repoId}::${file.fileName}")
        assertEquals(DownloadStatus.FAILED, terminal.status)
        assertTrue(terminal.message.contains("0 bytes"), )
        assertFalse(terminal.message.contains("too small to contain a valid GGUF header"))
    }

    @Test
    fun `html error page is rejected and part file is removed`() = runBlocking {
        val html = "<html><body>Access denied</body></html>".toByteArray()
        server.createContext("/html.gguf") { ex ->
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            ex.sendResponseHeaders(200, html.size.toLong())
            ex.responseBody.use { it.write(html) }
        }

        val summary = testSummary("AtomicChat/Html-GGUF")
        val file = HfGgufFile("html.gguf", html.size.toLong(), null, "UNKNOWN", "$baseUrl/html.gguf")
        manager.startDownload(summary, file)

        val terminal = awaitTerminal("${summary.repoId}::${file.fileName}")
        assertEquals(DownloadStatus.FAILED, terminal.status)
        assertTrue(terminal.message.contains("text/html"))
        assertFalse(File(context.filesDir, "models/AtomicChat_Html-GGUF_html.gguf.part").exists())
    }

    @Test
    fun `incomplete transfer preserves part file for resume`() = runBlocking {
        val partialGguf = buildValidGgufBytes(size = 64)
        server.createContext("/partial.gguf") { ex ->
            ex.responseHeaders.add("Content-Type", "application/octet-stream")
            ex.sendResponseHeaders(200, partialGguf.size.toLong())
            ex.responseBody.use { it.write(partialGguf) }
        }

        val summary = testSummary("AtomicChat/Partial-GGUF")
        val file = HfGgufFile("partial.gguf", 1024L, null, "Q4_K_M", "$baseUrl/partial.gguf")
        manager.startDownload(summary, file)

        val terminal = awaitTerminal("${summary.repoId}::${file.fileName}")
        assertEquals(DownloadStatus.FAILED, terminal.status)
        assertTrue(terminal.message.contains("Incomplete download"))
        val part = File(context.filesDir, "models/AtomicChat_Partial-GGUF_partial.gguf.part")
        assertTrue(part.exists())
        assertEquals(64L, part.length())
    }

    @Test
    fun `hf parser groups multi-part split shards and hides lora adapters`() {
        val json = """
            {
              "id": "AtomicChat/Qwen4-35B-A3B-Uncensored-GGUF",
              "downloads": 500,
              "likes": 20,
              "tags": ["gguf"],
              "siblings": [
                { "rfilename": "Qwen4-35B-LoRA.gguf", "lfs": { "size": 107287392 } },
                { "rfilename": "Qwen4-35B-IQ2_XS-00001-of-00002.gguf", "lfs": { "size": 1000000000 } },
                { "rfilename": "Qwen4-35B-IQ2_XS-00002-of-00002.gguf", "lfs": { "size": 2000000000 } },
                { "rfilename": "mmproj-model-f16.gguf", "lfs": { "size": 500000 } },
                { "rfilename": "qwen-small-Q4_K_M.gguf", "lfs": { "size": 400000000, "sha256": "${"c".repeat(64)}" } }
              ]
            }
        """.trimIndent()

        val client = HuggingFaceApiClient(OkHttpClient()) { null }
        val detail = client.parseModelDetailJson("AtomicChat/Qwen4-35B-A3B-Uncensored-GGUF", json)

        // Only the standalone single-file model should be offered for mobile download.
        assertEquals(1, detail.ggufFiles.size)
        assertEquals("qwen-small-Q4_K_M.gguf", detail.ggufFiles[0].fileName)

        // The two split shards must be grouped into ONE merged entry with combined size.
        assertEquals(1, detail.splitGroups.size)
        assertEquals(2, detail.splitGroups[0].partCount)
        assertEquals(3_000_000_000L, detail.splitGroups[0].totalSizeBytes)

        // LoRA and mmproj files hidden.
        assertEquals(2, detail.hiddenAuxiliaryCount)
    }

    @Test
    fun `split shard and lora downloads are rejected before touching network`() = runBlocking {
        val summary = testSummary("AtomicChat/Test-Split")
        val shard = HfGgufFile("model-Q4_K_M-00001-of-00002.gguf", 1000L, null, "Q4_K_M", "$baseUrl/nope.gguf")
        manager.startDownload(summary, shard)
        val shardState = awaitTerminal("${summary.repoId}::${shard.fileName}")
        assertEquals(DownloadStatus.FAILED, shardState.status)
        assertTrue(shardState.message.contains("Split multi-part"))

        val lora = HfGgufFile("model-LoRA.gguf", 1000L, null, "UNKNOWN", "$baseUrl/lora.gguf")
        manager.startDownload(summary, lora)
        val loraState = awaitTerminal("${summary.repoId}::${lora.fileName}")
        assertEquals(DownloadStatus.FAILED, loraState.status)
        assertTrue(loraState.message.contains("LoRA"))
    }

    @Test
    fun `recommended offline catalog entries are all ungated single-file ggufs with sha256`() {
        val catalog = com.example.domain.huggingface.RecommendedOfflineModels.catalog
        assertTrue(catalog.size >= 3)
        catalog.forEach { item ->
            assertFalse(item.summary.gated)
            assertTrue(item.file.fileName.endsWith(".gguf", ignoreCase = true))
            assertFalse(com.example.domain.huggingface.GgufInspector.isSplitShardFile(item.file.fileName))
            assertFalse(com.example.domain.huggingface.GgufInspector.isAuxiliaryFile(item.file.fileName))
            assertEquals(64, item.file.sha256Oid?.length)
            assertTrue(item.file.sizeBytes > 100_000_000L)
            assertTrue(item.file.downloadUrl.startsWith("https://huggingface.co/"))
        }
    }

    @Test
    fun `download proceeds even when connectivity manager reports no active network`() = runBlocking {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        org.robolectric.Shadows.shadowOf(cm).setDefaultNetworkActive(false)
        org.robolectric.Shadows.shadowOf(cm).clearAllNetworks()

        val validGguf = buildValidGgufBytes(size = 64)
        val expectedSha = sha256Hex(validGguf)
        server.createContext("/no-cm.gguf") { ex ->
            ex.responseHeaders.add("Content-Type", "binary/octet-stream")
            ex.sendResponseHeaders(200, validGguf.size.toLong())
            ex.responseBody.use { it.write(validGguf) }
        }

        val summary = testSummary("Freefall/NoCmTest")
        val file = HfGgufFile("no-cm.gguf", validGguf.size.toLong(), expectedSha, "Q4_K_M", "$baseUrl/no-cm.gguf")
        manager.startDownload(summary, file)
        assertEquals(DownloadStatus.QUEUED, manager.downloads.value["${summary.repoId}::${file.fileName}"]?.status)

        val terminal = awaitTerminal("${summary.repoId}::${file.fileName}")
        assertEquals(DownloadStatus.COMPLETED, terminal.status)
    }

    @Test
    fun `public model retries anonymously when saved token gets http 401`() = runBlocking {
        val validGguf = buildValidGgufBytes(size = 64)
        val expectedSha = sha256Hex(validGguf)
        val requests = AtomicInteger(0)

        server.createContext("/auth-fallback.gguf") { ex ->
            requests.incrementAndGet()
            val auth = ex.requestHeaders.getFirst("Authorization")
            if (auth != null) {
                ex.sendResponseHeaders(401, -1)
                ex.close()
            } else {
                // Intentionally omit Content-Type to verify blank type is accepted
                ex.sendResponseHeaders(200, validGguf.size.toLong())
                ex.responseBody.use { it.write(validGguf) }
            }
        }

        val tokenManager = ModelDownloadManager(
            context = context,
            baseClient = OkHttpClient(),
            tokenProvider = { "hf_stale_invalid_token_12345" },
            modelRepository = LocalModelRepository(fakeDao),
        )
        val summary = testSummary("Freefall/AuthFallback")
        val file = HfGgufFile("auth-fallback.gguf", validGguf.size.toLong(), expectedSha, "Q4_K_M", "$baseUrl/auth-fallback.gguf")
        tokenManager.startDownload(summary, file)

        val terminal = withTimeout(5_000L) {
            tokenManager.downloads.first { map ->
                val state = map["${summary.repoId}::${file.fileName}"]
                state != null && state.status in setOf(DownloadStatus.COMPLETED, DownloadStatus.FAILED, DownloadStatus.CANCELLED)
            }.getValue("${summary.repoId}::${file.fileName}")
        }
        assertEquals(DownloadStatus.COMPLETED, terminal.status)
        assertEquals(2, requests.get())
    }

    @Test
    fun `describeDownloadError translates network exceptions clearly`() {
        assertTrue(ModelDownloadManager.describeDownloadError(java.net.UnknownHostException("huggingface.co")).contains("DNS"))
        assertTrue(ModelDownloadManager.describeDownloadError(java.net.ConnectException("refused")).contains("refused"))
        assertTrue(ModelDownloadManager.describeDownloadError(java.net.SocketTimeoutException("timeout")).contains("timed out"))
        assertTrue(ModelDownloadManager.describeDownloadError(javax.net.ssl.SSLHandshakeException("cert")).contains("HTTPS"))
        assertTrue(ModelDownloadManager.describeDownloadError(java.io.IOException("ENOSPC: No space left on device")).contains("storage is full"))
    }

    @Test
    fun `zero statfs reading does not falsely block downloads`() = runBlocking {
        ShadowStatFs.registerStats(context.filesDir.absolutePath, 0, 0, 0)
        val validGguf = buildValidGgufBytes(size = 64)
        val expectedSha = sha256Hex(validGguf)
        server.createContext("/zero-stat.gguf") { ex ->
            ex.responseHeaders.add("Content-Type", "application/octet-stream")
            ex.sendResponseHeaders(200, validGguf.size.toLong())
            ex.responseBody.use { it.write(validGguf) }
        }
        val summary = testSummary("Freefall/ZeroStat")
        val file = HfGgufFile("zero-stat.gguf", validGguf.size.toLong(), expectedSha, "Q4_K_M", "$baseUrl/zero-stat.gguf")
        manager.startDownload(summary, file)
        val terminal = awaitTerminal("${summary.repoId}::${file.fileName}")
        assertEquals(DownloadStatus.COMPLETED, terminal.status)
    }

    private suspend fun awaitTerminal(id: String) = withTimeout(5_000L) {
        manager.downloads.first { map ->
            val state = map[id]
            state != null && state.status in setOf(
                DownloadStatus.COMPLETED,
                DownloadStatus.FAILED,
                DownloadStatus.CANCELLED,
            )
        }.getValue(id)
    }

    private fun testSummary(repoId: String) = HfModelSummary(
        repoId = repoId,
        author = repoId.substringBefore('/'),
        modelName = repoId.substringAfter('/'),
        downloads = 10L,
        likes = 1L,
        pipelineTag = "text-generation",
        capability = "Text",
        architecture = "qwen",
        license = "apache-2.0",
        gated = false,
        isGguf = true,
        tags = listOf("gguf"),
        lastModified = null,
    )

    private fun buildValidGgufBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x46554747) // GGUF
        buf.putInt(3)
        buf.putLong(244L)
        buf.putLong(17L)
        return bytes
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private class InMemoryDownloadedModelDao : DownloadedModelDao {
        private val state = MutableStateFlow<Map<String, DownloadedModelEntity>>(emptyMap())
        private val listFlow = MutableStateFlow<List<DownloadedModelEntity>>(emptyList())

        override fun observeAll(): Flow<List<DownloadedModelEntity>> = listFlow

        override suspend fun getById(id: String): DownloadedModelEntity? = state.value[id]

        override suspend fun upsert(entity: DownloadedModelEntity) {
            state.value = state.value + (entity.id to entity)
            listFlow.value = state.value.values.toList()
        }

        override suspend fun setLoadedModel(loadedId: String?) {
            state.value = state.value.mapValues { (k, v) -> v.copy(isLoaded = k == loadedId) }
            listFlow.value = state.value.values.toList()
        }

        override suspend fun deleteById(id: String) {
            state.value = state.value - id
            listFlow.value = state.value.values.toList()
        }
    }
}
