package io.github.hackoilll000.trbflow

import io.github.hackoilll000.trbflow.domain.voice.OfflineVoiceModelManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceWakeWordTest {

    private val wakeWords = listOf("fire", "ops", "trb", "teddy")

    @Test
    fun `when wake word disabled direct speech dispatches immediately`() {
        val cmd = OfflineVoiceModelManager.extractCommandIfWakeWordMatches(
            transcript = "ZArchiver me python code likh",
            wakeWords = wakeWords,
            wakeWordRequired = false,
        )
        assertEquals("ZArchiver me python code likh", cmd)
    }

    @Test
    fun `strips optional leading wake word cleanly`() {
        val cmd = OfflineVoiceModelManager.extractCommandIfWakeWordMatches(
            transcript = "hey trb open gallery and find dog",
            wakeWords = wakeWords,
            wakeWordRequired = false,
        )
        assertEquals("open gallery and find dog", cmd)
    }

    @Test
    fun `when wake word enabled filters noise without wake word and keeps wake commands`() {
        assertNull(
            OfflineVoiceModelManager.extractCommandIfWakeWordMatches(
                transcript = "random background chatter",
                wakeWords = wakeWords,
                wakeWordRequired = true,
            )
        )
        assertEquals(
            "write html code",
            OfflineVoiceModelManager.extractCommandIfWakeWordMatches(
                transcript = "fire write html code",
                wakeWords = wakeWords,
                wakeWordRequired = true,
            ),
        )
    }
}
