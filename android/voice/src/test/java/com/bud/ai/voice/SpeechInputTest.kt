package com.bud.ai.voice

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechInputTest {

    @Test fun rmsIsNormalised() {
        assertEquals(0f, SpeechInput.normalizeRms(-10f), 0f)
        assertEquals(0.5f, SpeechInput.normalizeRms(4f), 0.001f)
        assertEquals(1f, SpeechInput.normalizeRms(20f), 0f)
    }

    @Test fun bestHypothesisWins() {
        val r = SpeechInput.parseResults(listOf(" open camera ", "open camera", "open the camera"), floatArrayOf(0.91f, 0.4f))!!
        assertEquals("open camera", r.text)
        assertEquals(0.91f, r.confidence!!, 0.0001f)
        assertEquals(listOf("open the camera"), r.alternatives)
    }

    @Test fun unknownConfidenceIsNull() {
        assertNull(SpeechInput.parseResults(listOf("hello"), floatArrayOf(-1f))!!.confidence)
        assertNull(SpeechInput.parseResults(listOf("hello"), null)!!.confidence)
        assertNull(SpeechInput.parseResults(listOf("  "), null))
    }

    @Test fun errorsMapToHonestMessages() {
        assertEquals(RecognitionError.NO_MATCH, RecognitionError.fromCode(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals(RecognitionError.PERMISSION, RecognitionError.fromCode(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertEquals(RecognitionError.LANGUAGE_UNAVAILABLE, RecognitionError.fromCode(13))
        assertEquals(RecognitionError.UNKNOWN, RecognitionError.fromCode(999))
    }

    @Test fun onlyRecogniserProblemsTriggerFallback() {
        assertTrue(RecognitionError.shouldFallBackFromOnDevice(12))
        assertTrue(RecognitionError.shouldFallBackFromOnDevice(SpeechRecognizer.ERROR_CLIENT))
        assertFalse(RecognitionError.shouldFallBackFromOnDevice(SpeechRecognizer.ERROR_NO_MATCH))
        assertFalse(RecognitionError.shouldFallBackFromOnDevice(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
    }
}
