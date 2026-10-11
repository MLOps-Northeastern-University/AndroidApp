package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VoiceAnswerParserTest {
    private static void expect(String q, String transcript, int value) {
        VoiceAnswerParser.Result r = VoiceAnswerParser.parse(q, transcript);
        assertNotNull(q + ": " + transcript, r);
        assertFalse(q + ": " + transcript, r.ambiguous);
        assertEquals(q + ": " + transcript, value, r.value);
    }

    private static void expectAmbiguous(String q, String transcript) {
        VoiceAnswerParser.Result r = VoiceAnswerParser.parse(q, transcript);
        assertNotNull(r);
        assertTrue(r.ambiguous);
        assertEquals(CheckInTriage.UNSET, r.value);
    }

    @Test public void tired() {
        expect("tired", "Much more tired than yesterday", 2);
        expect("tired", "I'm not more tired", 0);
        expect("tired", "a bit more", 1);
    }

    @Test public void breath() {
        expect("breath", "Only on the stairs", 1);
        expect("breath", "Not when resting", 0);
        expectAmbiguous("breath", "No, only on the stairs");
        expect("breath", "even when I'm sitting", 2);
    }

    @Test public void pain() {
        expect("pain", "about a seven", 7);
        expect("pain", "8 out of 10", 8);
        assertNull(VoiceAnswerParser.parse("pain", "it hurts"));
    }

    @Test public void otherQuestions() {
        expect("fever", "No fever or chills", 0);
        expect("incision", "it's not red", 0);
        expect("swelling", "a little swollen", 1);
        expect("appetite", "almost nothing", 2);
        assertNull(VoiceAnswerParser.parse("unknown", "yes"));
    }
}
