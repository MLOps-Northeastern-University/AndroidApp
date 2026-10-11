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

import java.time.Duration;
import java.time.Instant;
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

    /** The newest value of each reading fact from the last 6 hours. */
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
        return facts;
    }

    /** Matching rules, most urgent first. {@code extra} (answers or a typed reading) wins over older facts. */
    public static List<SafetyRule> check(CarePlan plan, Map<String, Object> base, Map<String, Object> extra) {
        Map<String, Object> facts = new LinkedHashMap<>(base);
        facts.putAll(extra);
        return SafetyRuleEvaluator.matching(plan.safetyRules(), facts);
    }

    /**
     * New device readings from a sync: shows the help notification for the most urgent rule that matches the
     * newest value of each fact. Only rules that read a fact one of the new readings carries count, so a
     * steps bucket never raises an alert again for a blood sugar from hours ago, and in a catch-up batch the
     * current value decides, not the first one that matched.
     */
    public static void checkDeviceReadings(Context app, CarePlan plan, Collection<Reading> fresh, Instant now) {
        SafetyRule rule = ruleForNewReadings(plan, recentFacts(LocalStore.get(app), now), fresh, now);
        if (rule == null) return;
        Log.i(Config.TAG, "safety rule matched on a device reading");
        Notifications.showHelp(app, rule);
    }

    /** The most urgent rule to show for {@code fresh}, judged on {@code facts} (already holding them), or null. */
    public static SafetyRule ruleForNewReadings(CarePlan plan, Map<String, Object> facts, Collection<Reading> fresh,
                                                Instant now) {
        Set<String> newFacts = new HashSet<>();
        for (Reading r : fresh) {
            if (!r.time.isBefore(now.minus(RECENT))) newFacts.addAll(r.facts().keySet());
        }
        if (newFacts.isEmpty()) return null;
        for (SafetyRule rule : check(plan, facts, Collections.emptyMap())) {
            if (!Collections.disjoint(SafetyRuleEvaluator.names(rule.when), newFacts)) return rule;
        }
        return null;
    }
}
