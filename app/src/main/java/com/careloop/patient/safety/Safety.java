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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    /** New device readings from a sync: if one matches a rule, show the help notification for the most urgent. */
    public static void checkDeviceReadings(Context app, CarePlan plan, Collection<Reading> fresh, Instant now) {
        for (Reading r : fresh) {
            if (r.time.isBefore(now.minus(RECENT))) continue;
            List<SafetyRule> hits = check(plan, recentFacts(LocalStore.get(app), now), r.facts());
            if (!hits.isEmpty()) {
                Log.i(Config.TAG, "safety rule matched on a device reading");
                Notifications.showHelp(app, hits.get(0));
                return;
            }
        }
    }
}
