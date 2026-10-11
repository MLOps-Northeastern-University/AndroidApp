package com.careloop.patient.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class VoiceAnswerParser {
    private VoiceAnswerParser() {}

    public static final class Result {
        public final int value;          // CheckInTriage.UNSET when ambiguous
        public final boolean ambiguous;
        Result(int value, boolean ambiguous) { this.value = value; this.ambiguous = ambiguous; }
    }

    private static final class Phrase {
        final String text;
        final int value;
        Phrase(String text, int value) { this.text = text; this.value = value; }
    }

    private static final Map<String, List<Phrase>> PHRASES = new HashMap<>();
    private static final List<String> NUMBERS = Arrays.asList(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten");

    static {
        String T = CheckInQuestions.TIRED, B = CheckInQuestions.BREATH, S = CheckInQuestions.SWELLING,
                D = CheckInQuestions.DIZZINESS, F = CheckInQuestions.FEVER, I = CheckInQuestions.INCISION,
                A = CheckInQuestions.APPETITE;
        put(T, 0, "same", "the same", "about the same", "no different", "not more tired", "not any more tired",
                "fine", "normal", "okay", "ok");
        put(T, 1, "more tired", "a bit more tired", "a little more tired", "a bit more", "a little more",
                "a bit", "a little", "somewhat");
        put(T, 2, "much more tired", "a lot more tired", "much more", "a lot more", "very tired",
                "really tired", "so tired", "exhausted", "way more");
        put(B, 0, "no", "nope", "not at all", "not short of breath", "breathing fine", "breathing is fine",
                "breathing okay", "breathing ok", "not when resting", "not at rest", "not while resting");
        put(B, 1, "walking", "when i walk", "stairs", "the stairs", "climbing", "moving around",
                "when i move", "exercise", "exercising", "only when");
        put(B, 2, "resting", "at rest", "while resting", "sitting", "sitting still", "lying down",
                "laying down", "all the time", "even when", "right now");
        put(S, 0, "no", "nope", "none", "no swelling", "not swollen", "not really");
        put(S, 1, "yes", "yeah", "yep", "swollen", "swelling", "puffy", "a little", "some");
        put(D, 0, "no", "nope", "none", "not dizzy", "no dizziness", "not really");
        put(D, 1, "standing", "stand up", "standing up", "get up", "getting up", "sometimes", "now and then");
        put(D, 2, "all the time", "constantly", "always", "all day", "the whole time", "even sitting",
                "even lying down");
        put(F, 0, "no", "nope", "none", "no fever", "no chills", "no fever or chills", "normal temperature",
                "not really");
        put(F, 1, "yes", "yeah", "yep", "fever", "chills", "feverish", "hot", "shivering", "shaking",
                "temperature");
        put(I, 0, "fine", "good", "healing", "healing well", "looks fine", "looks good", "looks ok",
                "looks okay", "normal", "clean", "dry", "as expected", "not red", "no redness", "not leaking");
        put(I, 1, "red", "redness", "warm", "hot", "leaking", "oozing", "draining", "pus", "swollen", "infected");
        put(A, 0, "normal", "fine", "good", "eating well", "same", "the same", "as usual");
        put(A, 1, "less", "a bit less", "a little less", "not as much", "not hungry", "smaller");
        put(A, 2, "much less", "a lot less", "barely", "hardly", "not eating", "nothing", "almost nothing");
    }

    private static void put(String q, int v, String... phrases) {
        List<Phrase> l = PHRASES.computeIfAbsent(q, k -> new ArrayList<>());
        for (String p : phrases) l.add(new Phrase(normalize(p), v));
    }

    static String normalize(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        n = n.replace("'", "");
        return n.replaceAll("[^a-z0-9]+", " ").trim().replaceAll(" +", " ");
    }

    /** Returns null when nothing matched. */
    public static Result parse(String questionId, String transcript) {
        if (questionId == null || transcript == null) return null;
        String text = " " + normalize(transcript) + " ";
        if (CheckInQuestions.PAIN.equals(questionId)) {
            Integer n = firstNumber(text);
            return n == null ? null : new Result(n, false);
        }
        List<Phrase> phrases = new ArrayList<>(PHRASES.getOrDefault(questionId, new ArrayList<>()));
        if (phrases.isEmpty()) return null;
        phrases.sort((x, y) -> Integer.compare(y.text.length(), x.text.length()));
        Set<Integer> found = new LinkedHashSet<>();
        for (Phrase p : phrases) {
            String needle = " " + p.text + " ";
            int idx = text.indexOf(needle);
            while (idx >= 0) {
                found.add(p.value);
                text = text.substring(0, idx) + " ".repeat(needle.length()) + text.substring(idx + needle.length());
                idx = text.indexOf(needle);
            }
        }
        if (found.isEmpty()) return null;
        if (found.size() > 1) return new Result(CheckInTriage.UNSET, true);
        return new Result(found.iterator().next(), false);
    }

    private static Integer firstNumber(String text) {
        for (String t : text.trim().split(" ")) {
            if (t.matches("\\d{1,2}")) {
                int v = Integer.parseInt(t);
                return v <= 10 ? v : null;
            }
            int w = NUMBERS.indexOf(t);
            if (w >= 0) return w;
        }
        return null;
    }
}
