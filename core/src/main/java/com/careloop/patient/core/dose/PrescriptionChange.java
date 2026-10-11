package com.careloop.patient.core.dose;

import com.careloop.patient.core.plan.Medicine;
import com.careloop.patient.core.plan.Prescription;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** What changed between two prescription versions, for the "Your medicines changed" screen. */
public final class PrescriptionChange {

    public static final class Changed {
        public final Medicine before;
        public final Medicine after;
        public final boolean nameChanged;
        public final boolean doseChanged;
        public final boolean timesChanged;
        public final boolean instructionsChanged;
        public final boolean startDateChanged;
        public final boolean endDateChanged;

        Changed(Medicine before, Medicine after) {
            this.before = before;
            this.after = after;
            this.nameChanged = !Objects.equals(before.name, after.name);
            this.doseChanged = !Objects.equals(before.dose, after.dose);
            this.timesChanged = !before.times.equals(after.times);
            this.instructionsChanged = !Objects.equals(before.instructions, after.instructions);
            this.startDateChanged = !Objects.equals(before.startDate, after.startDate);
            this.endDateChanged = !Objects.equals(before.endDate, after.endDate);
        }

        /** Every field the patient sees or the schedule uses, so a change that moves doses is never silent. */
        boolean any() {
            return nameChanged || doseChanged || timesChanged || instructionsChanged || startDateChanged || endDateChanged;
        }
    }

    public final int fromVersion;
    public final int toVersion;
    public final List<Medicine> added;
    public final List<Medicine> removed;
    public final List<Changed> changed;

    private PrescriptionChange(int fromVersion, int toVersion, List<Medicine> added, List<Medicine> removed,
                               List<Changed> changed) {
        this.fromVersion = fromVersion;
        this.toVersion = toVersion;
        this.added = Collections.unmodifiableList(added);
        this.removed = Collections.unmodifiableList(removed);
        this.changed = Collections.unmodifiableList(changed);
    }

    /** Medicines are matched by medicine_id. A new version with no visible difference is still a change. */
    public static PrescriptionChange between(Prescription before, Prescription after) {
        List<Medicine> added = new ArrayList<>();
        List<Medicine> removed = new ArrayList<>();
        List<Changed> changed = new ArrayList<>();
        for (Medicine m : after.medicines) {
            Medicine old = before.medicine(m.medicineId);
            if (old == null) {
                added.add(m);
            } else {
                Changed c = new Changed(old, m);
                if (c.any()) changed.add(c);
            }
        }
        for (Medicine m : before.medicines) if (after.medicine(m.medicineId) == null) removed.add(m);
        return new PrescriptionChange(before.version, after.version, added, removed, changed);
    }

    public boolean isEmpty() { return added.isEmpty() && removed.isEmpty() && changed.isEmpty(); }
}
