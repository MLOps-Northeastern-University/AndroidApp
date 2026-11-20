package com.careloop.patient.core.pack;

import java.util.List;

/**
 * The few-taps movement check-in, for a pack that asks about one hour and has the kinesia question (Parkinson's).
 * The patient answers in plain words; the answers are the pack's own options, picked by their scores, so the
 * response is an ordinary check-in the Backend checks and the model reads (kinesia -3 to 3, tremor 0 to 2).
 */
public final class QuickCheckIn {
    public static final String KINESIA = "kinesia";
    public static final String TREMOR = "tremor";
    public static final String FREEZING = "freezing";
    public static final String FALL = "fall";

    /** How much stiffness or extra movement: the size of the kinesia score. */
    public static final int A_LITTLE = 1, BOTHERED = 2, SEVERE = 3;
    /** Tremor, as the pack scores it. */
    public static final int TREMOR_NONE = 0, TREMOR_SLIGHT = 1, TREMOR_SEVERE = 2;

    public final Pack pack;
    public final Question kinesia;
    public final Question tremor;     // null when the pack does not ask
    public final Question freezing;   // null when the pack does not ask
    public final Question fall;       // null when the pack does not ask

    private QuickCheckIn(Pack pack, Question kinesia, Question tremor, Question freezing, Question fall) {
        this.pack = pack;
        this.kinesia = kinesia;
        this.tremor = tremor;
        this.freezing = freezing;
        this.fall = fall;
    }

    /** The first pack it fits, or null: an hourly pack whose kinesia question scores every step from -3 to 3. */
    public static QuickCheckIn of(List<Pack> packs) {
        for (Pack p : packs) {
            if (!p.asksAboutOneHour()) continue;
            Question k = find(p, KINESIA);
            if (k == null || !Question.CHOICE.equals(k.type)) continue;
            boolean all = true;
            for (int s = -SEVERE; s <= SEVERE; s++) if (k.optionScored(s) == null) all = false;
            if (!all) continue;
            Question t = find(p, TREMOR);
            if (t != null && (!Question.CHOICE.equals(t.type) || t.optionScored(TREMOR_NONE) == null
                    || t.optionScored(TREMOR_SLIGHT) == null || t.optionScored(TREMOR_SEVERE) == null)) t = null;
            return new QuickCheckIn(p, k, t, yesNo(find(p, FREEZING)), yesNo(find(p, FALL)));
        }
        return null;
    }

    private static Question find(Pack p, String id) {
        for (Question q : p.questions) if (id.equals(q.id)) return q;
        return null;
    }

    /** A choice question with a Yes and a No option, else null (the quick check-in leaves it out). */
    private static Question yesNo(Question q) {
        if (q == null || !Question.CHOICE.equals(q.type)) return null;
        return option(q, "yes") != null && option(q, "no") != null ? q : null;
    }

    private static String option(Question q, String word) {
        for (String o : q.options) if (o.equalsIgnoreCase(word)) return o;
        return null;
    }

    /** True when the pack has an option for "asleep" (no score). */
    public boolean asksAsleep() {
        return kinesia.optionScored(null) != null;
    }

    /** What the patient said, in the quick check-in's terms. Null fields were not asked or not answered. */
    public static final class Reply {
        /** -3 to 3: below 0 stiff or slow, 0 good, above 0 extra movement. Null when asleep. */
        public Integer movement;
        public boolean asleep;
        public Integer tremor;    // TREMOR_NONE to TREMOR_SEVERE
        public Boolean froze;
        public Boolean fell;
    }

    /** The reply as the pack's answers. Unanswered questions are left out, which the Backend allows. */
    public Answers answers(Reply r) {
        Answers a = new Answers();
        if (r.asleep) a.set(kinesia.id, kinesia.optionScored(null));
        else if (r.movement != null) a.set(kinesia.id, kinesia.optionScored(r.movement));
        if (tremor != null && r.tremor != null) a.set(tremor.id, tremor.optionScored(r.tremor));
        if (freezing != null && r.froze != null) a.set(freezing.id, option(freezing, r.froze ? "yes" : "no"));
        if (fall != null && r.fell != null) a.set(fall.id, option(fall, r.fell ? "yes" : "no"));
        return a;
    }
}
