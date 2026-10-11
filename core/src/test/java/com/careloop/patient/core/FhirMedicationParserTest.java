package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class FhirMedicationParserTest {
    private static final String STATEMENT = "{\"resourceType\":\"MedicationStatement\",\"status\":\"active\","
            + "\"medicationCodeableConcept\":{\"text\":\"Aspirin 81 mg\"},"
            + "\"dosage\":[{\"text\":\"Once daily\"}],"
            + "\"effectivePeriod\":{\"end\":\"2026-10-03T00:00:00Z\"}}";

    private static final String MED = "{\"resourceType\":\"Medication\",\"id\":\"m1\","
            + "\"code\":{\"coding\":[{\"display\":\"Metoprolol tartrate 25 mg\"}]}}";

    private static final String REQUEST = "{\"resourceType\":\"MedicationRequest\",\"status\":\"active\","
            + "\"medicationReference\":{\"reference\":\"Medication/m1\"},"
            + "\"dosageInstruction\":[{\"text\":\"Twice daily\"}]}";

    @Test public void statement() {
        List<Medication> m = FhirMedicationParser.parse(Collections.singletonList(STATEMENT));
        assertEquals(1, m.size());
        assertEquals("Aspirin 81 mg", m.get(0).name);
        assertEquals("Once daily", m.get(0).dose);
        assertEquals("2026-10-03", m.get(0).endDate);
    }

    @Test public void requestWithReference() {
        List<Medication> m = FhirMedicationParser.parse(Arrays.asList(MED, REQUEST));
        assertEquals(1, m.size());
        assertEquals("Metoprolol tartrate 25 mg", m.get(0).name);
        assertEquals("Twice daily", m.get(0).dose);
    }

    @Test public void enteredInErrorSkipped() {
        String bad = STATEMENT.replace("\"active\"", "\"entered-in-error\"");
        assertTrue(FhirMedicationParser.parse(Collections.singletonList(bad)).isEmpty());
    }

    @Test public void invalidAndNull() {
        assertTrue(FhirMedicationParser.parse(Collections.singletonList("{not json")).isEmpty());
        assertTrue(FhirMedicationParser.parse(null).isEmpty());
    }

    @Test public void dedupeAndSort() {
        List<Medication> m = FhirMedicationParser.parse(Arrays.asList(MED, REQUEST, STATEMENT, STATEMENT, REQUEST));
        assertEquals(2, m.size());
        assertEquals("Aspirin 81 mg", m.get(0).name);
        assertEquals("Metoprolol tartrate 25 mg", m.get(1).name);
    }
}
