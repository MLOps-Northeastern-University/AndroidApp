package com.careloop.patient.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

public class CheckInQuestionsTest {
    @Test public void cardiacSurgeryWithIncision() {
        assertEquals(Arrays.asList("tired", "breath", "swelling", "dizziness", "pain", "fever", "incision"),
                CheckInQuestions.forPlan("cardiac_surgery", true, null));
    }

    @Test public void orthopedicWithIncision() {
        assertEquals(Arrays.asList("tired", "breath", "pain", "fever", "incision"),
                CheckInQuestions.forPlan("orthopedic", true, null));
    }

    @Test public void heartFailureNoIncision() {
        assertEquals(Arrays.asList("tired", "breath", "swelling", "dizziness", "pain", "fever", "appetite"),
                CheckInQuestions.forPlan("heart_failure", false, null));
    }

    @Test public void nullGroup() {
        assertEquals(Arrays.asList("tired", "breath", "pain", "fever"),
                CheckInQuestions.forPlan(null, false, null));
    }

    @Test public void configuredList() {
        assertEquals(Arrays.asList("tired", "breath", "pain"),
                CheckInQuestions.forPlan("cardiac_surgery", false, Arrays.asList("pain", "bogus")));
    }

    @Test public void maxValues() {
        assertEquals(10, CheckInQuestions.maxValue("pain"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void unknownQuestionThrows() { CheckInQuestions.maxValue("x"); }
}
