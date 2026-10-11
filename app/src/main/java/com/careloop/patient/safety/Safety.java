package com.careloop.patient.safety;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.core.pack.SafetyRule;
import com.careloop.patient.core.pack.SafetyRuleEvaluator;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.notify.Notifications;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The pack's fixed safety rules, run on the phone with no network: on check-in answers, on typed readings, and
 * on new device readings. The server runs its own checks again; the phone only shows help at once.
 */
public final class Safety {
    private Safety() {}

    /** Readings older than this are not used as facts, so an old value never raises an alert. */
    public static final Duration RECENT = Duration.ofHours(6);

    /** The last check-in's answers (sealed), so a reading that comes after it is checked with them. */
    static final String STATE_LAST_ANSWERS = "safety_last_answers";
    /** The last help alert from a device reading (sealed), so a reading that stays high does not ring every time. */
    static final String STATE_LAST_ALERT = "safety_last_alert";
    /** The same rule alerts again after this long; a different or more urgent rule alerts at once. */
    public static final Duration REPEAT_ALERT = Duration.ofHours(1);

    /**
     * The newest value of each reading fact from the last 6 hours, and the answers of a check-in from the same
     * window, so a rule such as "blood pressure over 180 and a headache of 7 or more" can match whichever comes
     * second.
     */
    public static Map<String, Object> recentFacts(LocalStore store, Instant now) {
        Map<String, Object> facts = new HashMap<>();
        Map<String, Instant> when = new HashMap<>();
        for (Reading r : store.readingsSince(now.minus(RECENT))) {
            for (Map.Entry<String, Object> f : r.facts().entrySet()) {
                Instant seen = when.get(f.getKey());
                if (seen == null || r.time.isAfter(seen)) {
                    facts.put(f.getKey(), f.getValue());
                    when.put(f.getKey(), r.time);
                }
            }
        }
        facts.putAll(lastAnswers(store, now.minus(RECENT)));
        return facts;
    }

    /** Keeps a check-in's answers for {@link #recentFacts}. */
    public static void saveAnswers(LocalStore store, Map<String, Object> answerFacts, Instant at) {
        try {
            JSONObject f = new JSONObject();
            for (Map.Entry<String, Object> e : answerFacts.entrySet()) {
                Object v = e.getValue();
                f.put(e.getKey(), v instanceof Collection ? new JSONArray((Collection<?>) v) : v);
            }
            store.setSealedState(STATE_LAST_ANSWERS, new JSONObject().put("at_ms", at.toEpochMilli()).put("facts", f));
        } catch (JSONException e) {
            Log.w(Config.TAG, "answers not kept for the safety rules: bad shape");
        }
    }

    static Map<String, Object> lastAnswers(LocalStore store, Instant since) {
        Map<String, Object> out = new HashMap<>();
        JSONObject o = store.sealedState(STATE_LAST_ANSWERS);
        if (o == null || o.optLong("at_ms") < since.toEpochMilli()) return out;
        JSONObject f = o.optJSONObject("facts");
        if (f == null) return out;
        for (java.util.Iterator<String> it = f.keys(); it.hasNext(); ) {
            String k = it.next();
            Object v = f.opt(k);
            if (v instanceof JSONArray) {
                List<String> list = new ArrayList<>();
                for (int i = 0; i < ((JSONArray) v).length(); i++) list.add(((JSONArray) v).optString(i));
                out.put(k, list);
            } else if (v instanceof Number) {
                out.put(k, ((Number) v).doubleValue());
            } else if (v instanceof String) {
                out.put(k, v);
            }
        }
        return out;
    }

    /** Matching rules, most urgent first. {@code extra} (answers or a typed reading) wins over older facts. */
    public static List<SafetyRule> check(CarePlan plan, Map<String, Object> base, Map<String, Object> extra) {
        Map<String, Object> facts = new LinkedHashMap<>(base);
        facts.putAll(extra);
        return SafetyRuleEvaluator.matching(plan.safetyRules(), facts);
    }

    /**
     * New device readings from a sync: shows the help notification for the most urgent rule that matches the
     * newest value of each fact and needs the new readings to match. A rule that older facts match on their own
     * (a blood sugar from hours ago, an answer from the last check-in) was shown when those came, so a steps
     * bucket never raises it again, and in a catch-up batch the current value decides, not the first one that
     * matched.
     */
    public static void checkDeviceReadings(Context app, CarePlan plan, Collection<Reading> fresh, Instant now) {
        LocalStore store = LocalStore.get(app);
        SafetyRule rule = ruleForNewReadings(plan, recentFacts(store, now), fresh, now);
        if (rule == null) return;
        JSONObject last = store.sealedState(STATE_LAST_ALERT);
        if (!shouldAlert(rule, last, now)) {
            Log.i(Config.TAG, "safety rule matched on a device reading; alerted within the hour");
            return;
        }
        Log.i(Config.TAG, "safety rule matched on a device reading");
        try {
            store.setSealedState(STATE_LAST_ALERT, new JSONObject().put("rule", rule.id)
                    .put("urgency", rule.urgency()).put("at_ms", now.toEpochMilli()));
        } catch (JSONException ignored) {
            // Alert anyway; the next match may alert again.
        }
        Notifications.showHelp(app, rule);
    }

    /** False for the same rule again within {@link #REPEAT_ALERT}; a more urgent or a different rule always alerts. */
    static boolean shouldAlert(SafetyRule rule, JSONObject last, Instant now) {
        if (last == null) return true;
        if (rule.urgency() > last.optInt("urgency", -1)) return true;
        if (!rule.id.equals(last.optString("rule"))) return true;
        return !now.isBefore(Instant.ofEpochMilli(last.optLong("at_ms")).plus(REPEAT_ALERT));
    }

    /** The most urgent rule to show for {@code fresh}, judged on {@code facts} (already holding them), or null. */
    public static SafetyRule ruleForNewReadings(CarePlan plan, Map<String, Object> facts, Collection<Reading> fresh,
                                                Instant now) {
        Set<String> newFacts = new HashSet<>();
        for (Reading r : fresh) {
            if (!r.time.isBefore(now.minus(RECENT))) newFacts.addAll(r.facts().keySet());
        }
        if (newFacts.isEmpty()) return null;
        Map<String, Object> without = new HashMap<>(facts);
        without.keySet().removeAll(newFacts);
        for (SafetyRule rule : check(plan, facts, Collections.emptyMap())) {
            if (!SafetyRuleEvaluator.matches(rule.when, without)) return rule;
        }
        return null;
    }
}
