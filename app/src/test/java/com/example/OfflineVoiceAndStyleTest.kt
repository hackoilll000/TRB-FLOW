package com.example

import com.example.domain.voice.OfflineVoiceModelManager
import com.example.platform.overlay.CursorStylePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineVoiceAndStyleTest {

    @Test
    fun `voice pack catalog contains valid https zip links for indian english hindi and us english`() {
        val ids = OfflineVoiceModelManager.CATALOG.map { it.id }.toSet()
        assertTrue(ids.containsAll(setOf("en_in", "hi_in", "en_us")))
        OfflineVoiceModelManager.CATALOG.forEach { pack ->
            assertTrue("Expected https URL for ${pack.id}", pack.downloadUrl.startsWith("https://"))
            assertTrue("Expected .zip archive for ${pack.id}", pack.downloadUrl.endsWith(".zip"))
            assertTrue(pack.expectedZipBytes > 1_000_000L)
        }
    }

    @Test
    fun `vosk json hypothesis parser extracts text and partial safely`() {
        assertEquals("open settings", OfflineVoiceModelManager.parseVoskJsonText("""{"text" : "open settings"}""", "text"))
        assertEquals("youtube", OfflineVoiceModelManager.parseVoskJsonText("""{"partial" : "youtube"}""", "partial"))
        assertEquals("", OfflineVoiceModelManager.parseVoskJsonText("", "text"))
        assertEquals("", OfflineVoiceModelManager.parseVoskJsonText("not-json", "text"))
    }

    @Test
    fun `wake word filter passes direct speech when off and enforces customizable multi wake words when on`() {
        assertEquals("open settings", OfflineVoiceModelManager.filterByWakeWord("open settings", requireWakeWord = false))
        assertNull(OfflineVoiceModelManager.filterByWakeWord("open settings", requireWakeWord = true))
        assertEquals("open settings", OfflineVoiceModelManager.filterByWakeWord("Hey Fire, open settings", requireWakeWord = true))
        assertEquals("scroll down", OfflineVoiceModelManager.filterByWakeWord("ops scroll down", requireWakeWord = true))
        assertEquals("open youtube", OfflineVoiceModelManager.filterByWakeWord("ok trb open youtube", requireWakeWord = true))
        assertEquals("go home", OfflineVoiceModelManager.filterByWakeWord("teddy go home", requireWakeWord = true))
        assertEquals("यूट्यूब खोलो", OfflineVoiceModelManager.filterByWakeWord("सुनो यूट्यूब खोलो", requireWakeWord = true))
        assertEquals("open camera", OfflineVoiceModelManager.filterByWakeWord("hey nova open camera", requireWakeWord = true, customWakeWords = listOf("nova")))
        assertNull(OfflineVoiceModelManager.filterByWakeWord("teddy open camera", requireWakeWord = true, customWakeWords = listOf("nova")))
        assertNull(OfflineVoiceModelManager.filterByWakeWord("fire", requireWakeWord = true))
    }

    @Test
    fun `safe zip extractor unpacks valid vosk model structure and finds root`() {
        val tmpZip = File.createTempFile("vosk_valid", ".zip")
        val destDir = kotlin.io.path.createTempDirectory("vosk_dest").toFile()
        try {
            ZipOutputStream(FileOutputStream(tmpZip)).use { zos ->
                listOf(
                    "vosk-model-small-en-in-0.4/am/final.mdl",
                    "vosk-model-small-en-in-0.4/conf/model.conf",
                    "vosk-model-small-en-in-0.4/graph/Gr.fst",
                ).forEach { entryName ->
                    zos.putNextEntry(ZipEntry(entryName))
                    zos.write("ok".toByteArray())
                    zos.closeEntry()
                }
            }
            OfflineVoiceModelManager.extractZipSafely(tmpZip, destDir)
            val root = OfflineVoiceModelManager.findModelRoot(destDir)
            assertNotNull(root)
            assertTrue(OfflineVoiceModelManager.isValidVoskModelDir(root!!))
        } finally {
            tmpZip.delete()
            destDir.deleteRecursively()
        }
    }

    @Test(expected = SecurityException::class)
    fun `safe zip extractor blocks zip slip traversal entry`() {
        val tmpZip = File.createTempFile("vosk_evil", ".zip")
        val destDir = kotlin.io.path.createTempDirectory("vosk_evil_dest").toFile()
        try {
            ZipOutputStream(FileOutputStream(tmpZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../escape.txt"))
                zos.write("malicious".toByteArray())
                zos.closeEntry()
            }
            OfflineVoiceModelManager.extractZipSafely(tmpZip, destDir)
        } finally {
            tmpZip.delete()
            destDir.deleteRecursively()
        }
    }

    @Test
    fun `cursor style packs resolve all variants and default cleanly`() {
        assertEquals(CursorStylePack.AURORA_3D, CursorStylePack.fromId("aurora_3d"))
        assertEquals(CursorStylePack.OBSIDIAN_CHROME, CursorStylePack.fromId("obsidian_chrome"))
        assertEquals(CursorStylePack.NOVA_RETICLE, CursorStylePack.fromId("nova_reticle"))
        assertEquals(CursorStylePack.AURORA_3D, CursorStylePack.fromId("unknown_style"))
    }
}
