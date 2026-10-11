package com.careloop.patient;

/** Maps an "open" value (from a notification or a message's action) to a screen. Unknown values open Today. */
final class OpenTargets {
    private OpenTargets() {}

    static int destination(String open) {
        switch (open) {
            case Config.OPEN_TODAY: return R.id.todayFragment;
            case Config.OPEN_MEDICINES: return R.id.medicinesFragment;
            case Config.OPEN_MEDICINES_CHANGED: return R.id.medicinesChangedFragment;
            default: return R.id.todayFragment;
        }
    }
}
