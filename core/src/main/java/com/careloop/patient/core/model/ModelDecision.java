package com.careloop.patient.core.model;

import java.util.Collection;
import java.util.Set;

/** What the phone does with one assignment from endpoint 14, given what it already has. */
public final class ModelDecision {
    private ModelDecision() {}

    public static final int KEEP = 0;          // already the active version
    public static final int SWITCH_BACK = 1;   // the assignment is the kept previous version: roll back, no download
    public static final int DOWNLOAD = 2;      // a new version this app can run
    public static final int UNSUPPORTED = 3;   // needs a newer app (feature spec, minimum app version, or inputs)
    public static final int SKIP = 4;          // this file already failed its checks: do not try it again

    public static int decide(ModelAssignment a, String activeModelId, String previousModelId,
                             Collection<String> failedModelIds, Set<Integer> supportedFeatureSpecs,
                             String appVersion) {
        if (a.modelId == null) return SKIP;
        if (a.modelId.equals(activeModelId)) return KEEP;
        if (!supportedFeatureSpecs.contains(a.featureSpecVersion) || !AppVersion.atLeast(appVersion, a.minAppVersion)
                || !Features.supports(a.inputs)) {
            return UNSUPPORTED;
        }
        if (a.modelId.equals(previousModelId)) return SWITCH_BACK;
        if (failedModelIds != null && failedModelIds.contains(a.modelId)) return SKIP;
        return DOWNLOAD;
    }
}
