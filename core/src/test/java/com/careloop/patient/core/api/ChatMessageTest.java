package com.careloop.patient.core.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;

/** The thread as the app reads it: who wrote each message, and which are chat bubbles. */
public class ChatMessageTest {
    @Test public void aCareTeamMemberNoteIsAChatWithItsAuthor() throws Exception {
        Message m = Message.parse(new JSONObject().put("id", "msg_1").put("type", "review")
                .put("title", "Message from Dr Rivera").put("body", "How are the mornings?"));
        assertFalse(m.fromPatient());
        assertTrue(m.isChat());
        assertEquals("Dr Rivera", m.author());
    }

    @Test public void updatesAreNotChats() throws Exception {
        Message lab = Message.parse(new JSONObject().put("id", "msg_2").put("type", "lab_result").put("title", "New lab result"));
        Message review = Message.parse(new JSONObject().put("id", "msg_3").put("type", "review")
                .put("title", "Dr. Raman's team reviewed your readings"));
        assertFalse(lab.isChat());
        assertFalse(review.isChat());
        assertNull(review.author());
        assertEquals(Message.SENDER_CARE_TEAM, lab.sender);   // an older Backend sends no sender
    }

    @Test public void thePatientsOwnMessageKeptLocallyHasTheServersShape() throws Exception {
        JSONObject o = Message.local("c-1", "Stiff until my 8 am dose", Instant.parse("2026-11-20T07:30:00Z"));
        Message m = Message.parse(o);
        assertTrue(m.fromPatient());
        assertTrue(m.isLocal());
        assertTrue(m.isChat());
        assertEquals("c-1", m.clientId);
        JSONObject send = Message.sendBody("c-1", m.body);
        assertEquals(2, send.length());   // the Backend forbids anything else
        assertEquals("c-1", send.getString("client_id"));
        assertEquals("Stiff until my 8 am dose", send.getString("body"));
        Message saved = Message.parse(new JSONObject(o.toString()).put("id", "msg_9"));
        assertFalse(saved.isLocal());
    }
}
