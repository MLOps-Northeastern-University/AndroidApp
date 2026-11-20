package com.careloop.patient.ui.widget;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

/** How the dose ring turns today's doses into breaks: one per time, or per doses close together. */
public class DoseRingViewTest {
    private static DoseRingView.Mark mark(int h, int m, int state) {
        return new DoseRingView.Mark(LocalTime.of(h, m), state);
    }

    @Test public void oneBreakPerDoseTime() {
        List<DoseRingView.Break> b = DoseRingView.group(Arrays.asList(
                mark(8, 0, DoseRingView.TAKEN), mark(12, 0, DoseRingView.LATER),
                mark(16, 0, DoseRingView.LATER), mark(20, 0, DoseRingView.LATER)));
        assertEquals(4, b.size());
        assertEquals(DoseRingView.TAKEN, b.get(0).state);
        assertEquals(LocalTime.of(12, 0), b.get(1).at);
    }

    @Test public void twoMedicinesAtOneTimeShareABreakHalfFilledUntilBothAreTaken() {
        List<DoseRingView.Break> some = DoseRingView.group(Arrays.asList(
                mark(8, 0, DoseRingView.TAKEN), mark(8, 0, DoseRingView.DUE)));
        assertEquals(1, some.size());
        assertEquals(DoseRingView.SOME_TAKEN, some.get(0).state);

        List<DoseRingView.Break> both = DoseRingView.group(Arrays.asList(
                mark(8, 0, DoseRingView.TAKEN), mark(8, 0, DoseRingView.TAKEN)));
        assertEquals(DoseRingView.TAKEN, both.get(0).state);
    }

    @Test public void dosesCloseTogetherMergeAndTheMarkSitsBetweenThem() {
        List<DoseRingView.Break> b = DoseRingView.group(Arrays.asList(
                mark(8, 20, DoseRingView.LATER), mark(8, 0, DoseRingView.LATER), mark(9, 30, DoseRingView.LATER)));
        assertEquals(2, b.size());                          // 8:00 and 8:20 together; 9:30 is 70 minutes on
        assertEquals(LocalTime.of(8, 0), b.get(0).first);
        assertEquals(LocalTime.of(8, 20), b.get(0).last);
        assertEquals(LocalTime.of(8, 10), b.get(0).at);
    }

    @Test public void aBreakIsMissedOrSkippedOnlyWhenNothingInItIsDueOrTaken() {
        assertEquals(DoseRingView.MISSED, DoseRingView.group(Arrays.asList(
                mark(8, 0, DoseRingView.MISSED), mark(8, 0, DoseRingView.SKIPPED))).get(0).state);
        assertEquals(DoseRingView.SKIPPED, DoseRingView.group(Arrays.asList(
                mark(8, 0, DoseRingView.SKIPPED))).get(0).state);
        assertEquals(DoseRingView.DUE, DoseRingView.group(Arrays.asList(
                mark(8, 0, DoseRingView.DUE), mark(8, 0, DoseRingView.MISSED))).get(0).state);
    }

    @Test public void noDosesNoBreaks() {
        assertEquals(0, DoseRingView.group(Arrays.asList()).size());
    }
}
