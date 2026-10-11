package com.careloop.patient.data;

import android.content.Context;
import android.os.Looper;
import android.util.Log;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import com.careloop.patient.Config;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.core.AdherenceRules;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.Finding;
import com.careloop.patient.core.SummaryJson;
import com.careloop.patient.crypto.VaultCipher;
import com.careloop.patient.crypto.VaultException;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Single entry point for stored data. Every health value is encrypted before it reaches Room. */
public final class RecoveryRepository {

    public static final class PendingFinding {
        public long id;
        public Finding finding;
    }

    public static final class PendingCheckIn {
        public long id;
        public long createdAtMs;
        public Map<String, Integer> answers;   // always has tired, breath, swelling, incision
        public String mode;                    // "tap" or "voice"
        public int outcome;
    }

    public static final class PendingDose {
        public long id;
        public String doseId;
        public String date;
        public String slot;
        public String name;
        public int status;
        public long atMs;
    }

    public static final class ManualVital {
        public LocalDate date;
        public long createdAtMs;
        public Double weightKg;
        public Integer sys;
        public Integer dia;
        public Integer pulse;
    }

    private static volatile RecoveryRepository instance;

    private final Context app;

    private RecoveryRepository(Context app) { this.app = app; }

    public static RecoveryRepository get(Context ctx) {
        RecoveryRepository r = instance;
        if (r == null) {
            synchronized (RecoveryRepository.class) {
                r = instance;
                if (r == null) {
                    r = new RecoveryRepository(ctx.getApplicationContext());
                    instance = r;
                }
            }
        }
        return r;
    }

    /** Looked up per call: the database is deleted and recreated on shred. */
    private AppDatabase db() { return AppDatabase.get(app); }

    private static void offMain() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("repository *Sync call on the main thread");
        }
    }

    private static byte[] seal(JSONObject o) {
        return VaultCipher.encrypt(o.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static JSONObject open(byte[] blob) throws JSONException {
        return new JSONObject(new String(VaultCipher.decrypt(blob), StandardCharsets.UTF_8));
    }

    private static VaultException wrap(JSONException e) {
        return new VaultException("payload json invalid", e);
    }

    // Care plan

    public void saveCarePlanSync(CarePlan p) {
        offMain();
        try {
            CarePlanEntity e = new CarePlanEntity();
            e.id = 1;
            e.enrollmentId = p.enrollmentId;
            e.dischargeDate = p.dischargeDate.toString();
            e.windowDays = p.windowDays;
            e.payload = seal(p.toJson());
            db().carePlanDao().upsert(e);
        } catch (JSONException e) {
            throw wrap(e);
        }
    }

    /** Null if none. Throws VaultShreddedException if the key is gone. */
    public CarePlan getCarePlanSync() {
        offMain();
        CarePlanEntity e = db().carePlanDao().getSync();
        if (e == null) return null;
        return decodePlan(e);
    }

    private static CarePlan decodePlan(CarePlanEntity e) {
        try {
            return CarePlan.fromJson(open(e.payload));
        } catch (JSONException ex) {
            throw wrap(ex);
        }
    }

    // Daily summaries

    public void upsertSummarySync(DailySummary s) {
        offMain();
        try {
            DailySummaryEntity e = new DailySummaryEntity();
            e.date = s.date.toString();
            e.updatedAtMs = System.currentTimeMillis();
            e.uploaded = false;
            e.payload = seal(SummaryJson.toJson(s));
            db().dailySummaryDao().upsert(e);
        } catch (JSONException e) {
            throw wrap(e);
        }
    }

    public List<DailySummary> getSummariesSync(LocalDate from, LocalDate to) {
        offMain();
        return decodeSummaries(db().dailySummaryDao().getRangeSync(from.toString(), to.toString()), true);
    }

    public List<DailySummary> getPendingSummariesSync() {
        offMain();
        return decodeSummaries(db().dailySummaryDao().getPendingSync(), true);
    }

    public void markSummariesUploadedSync(List<LocalDate> dates, long uploadStartedMs) {
        offMain();
        if (dates.isEmpty()) return;
        List<String> keys = new ArrayList<>();
        for (LocalDate d : dates) keys.add(d.toString());
        db().dailySummaryDao().markUploaded(keys, uploadStartedMs);
    }

    /** strict = rethrow decrypt failures (sync paths); otherwise skip bad rows and log the count. */
    private static List<DailySummary> decodeSummaries(List<DailySummaryEntity> rows, boolean strict) {
        List<DailySummary> out = new ArrayList<>();
        int failed = 0;
        for (DailySummaryEntity e : rows) {
            try {
                out.add(SummaryJson.fromJson(open(e.payload)));
            } catch (JSONException ex) {
                if (strict) throw wrap(ex);
                failed++;
            } catch (VaultException ex) {
                if (strict) throw ex;
                failed++;
            }
        }
        if (failed > 0) Log.w(Config.TAG, "skipped rows that failed to decrypt: " + failed);
        return out;
    }

    // Findings

    public boolean insertFindingIfNewSync(Finding f) {
        offMain();
        try {
            JSONObject p = new JSONObject();
            p.put("value", f.value);
            p.put("detail", f.detail);
            FindingEntity e = new FindingEntity();
            e.date = f.date.toString();
            e.code = f.code;
            e.severity = f.severity;
            e.createdAtMs = System.currentTimeMillis();
            e.uploaded = false;
            e.payload = seal(p);
            return db().findingDao().insert(e) != -1L;
        } catch (JSONException e) {
            throw wrap(e);
        }
    }

    public List<PendingFinding> getPendingFindingsSync() {
        offMain();
        List<PendingFinding> out = new ArrayList<>();
        for (FindingEntity e : db().findingDao().getPendingSync()) {
            try {
                JSONObject p = open(e.payload);
                PendingFinding pf = new PendingFinding();
                pf.id = e.id;
                pf.finding = new Finding(LocalDate.parse(e.date), e.code, e.severity,
                        p.getDouble("value"), p.getString("detail"));
                out.add(pf);
            } catch (JSONException ex) {
                throw wrap(ex);
            }
        }
        return out;
    }

    public void markFindingsUploadedSync(List<Long> ids) {
        offMain();
        if (ids.isEmpty()) return;
        db().findingDao().markUploaded(ids);
    }

    // Check-ins

    /** Answers must already contain the 4 legacy keys. Mode is "tap" or "voice". */
    public long insertCheckInSync(Map<String, Integer> answers, String mode, int outcome) {
        offMain();
        try {
            JSONObject p = new JSONObject();
            for (Map.Entry<String, Integer> e : answers.entrySet()) p.put(e.getKey(), e.getValue().intValue());
            p.put("mode", mode);
            CheckInEntity e = new CheckInEntity();
            e.date = LocalDate.now().toString();
            e.createdAtMs = System.currentTimeMillis();
            e.outcome = outcome;
            e.uploaded = false;
            e.payload = seal(p);
            return db().checkInDao().insert(e);
        } catch (JSONException e) {
            throw wrap(e);
        }
    }

    public List<PendingCheckIn> getPendingCheckInsSync() {
        offMain();
        List<PendingCheckIn> out = new ArrayList<>();
        for (CheckInEntity e : db().checkInDao().getPendingSync()) {
            try {
                JSONObject p = open(e.payload);
                PendingCheckIn c = new PendingCheckIn();
                c.id = e.id;
                c.createdAtMs = e.createdAtMs;
                c.mode = p.optString("mode", "tap");
                c.answers = new LinkedHashMap<>();
                for (String k : new String[] {"tired", "breath", "swelling", "incision"}) c.answers.put(k, p.optInt(k, 0));
                Iterator<String> keys = p.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    if (!"mode".equals(k)) c.answers.put(k, p.getInt(k));
                }
                c.outcome = e.outcome;
                out.add(c);
            } catch (JSONException ex) {
                throw wrap(ex);
            }
        }
        return out;
    }

    public void markCheckInsUploadedSync(List<Long> ids) {
        offMain();
        if (ids.isEmpty()) return;
        db().checkInDao().markUploaded(ids);
    }

    public boolean hasCheckInOnSync(LocalDate date) {
        offMain();
        return db().checkInDao().countOnDateSync(date.toString()) > 0;
    }

    // Medicine doses

    public void setDoseStatusSync(LocalDate date, String slot, int medIndex, String medName, int status) {
        offMain();
        try {
            DoseDao dao = db().doseDao();
            DoseEntity existing = dao.findSync(date.toString(), slot, medIndex);
            long now = System.currentTimeMillis();
            DoseEntity e = new DoseEntity();
            if (existing != null) e.id = existing.id;
            e.doseId = existing != null ? existing.doseId : UUID.randomUUID().toString();
            e.date = date.toString();
            e.slot = slot;
            e.medIndex = medIndex;
            e.status = status;
            e.updatedAtMs = now;
            e.uploaded = false;
            JSONObject p = new JSONObject();
            p.put("name", medName);
            p.put("atMs", now);
            e.payload = seal(p);
            dao.upsert(e);
        } catch (JSONException e) {
            throw wrap(e);
        }
    }

    private static List<AdherenceRules.DoseRecord> toRecords(List<DoseEntity> rows) {
        List<AdherenceRules.DoseRecord> out = new ArrayList<>();
        if (rows == null) return out;
        for (DoseEntity e : rows) out.add(new AdherenceRules.DoseRecord(LocalDate.parse(e.date), e.slot, e.medIndex, e.status));
        return out;
    }

    public List<AdherenceRules.DoseRecord> getDoseRecordsSync(LocalDate from, LocalDate to) {
        offMain();
        return toRecords(db().doseDao().getRangeSync(from.toString(), to.toString()));
    }

    /** Dose status only (no names), so nothing needs decrypting. */
    public LiveData<List<AdherenceRules.DoseRecord>> observeDoses(LocalDate from, LocalDate to) {
        MediatorLiveData<List<AdherenceRules.DoseRecord>> out = new MediatorLiveData<>();
        out.addSource(db().doseDao().observeRange(from.toString(), to.toString()), rows -> out.setValue(toRecords(rows)));
        return out;
    }

    /** Time a dose was last changed (for "Taken 8:12 AM"), keyed by date|slot|medIndex. */
    public Map<String, Long> getDoseTimesSync(LocalDate date) {
        offMain();
        Map<String, Long> out = new HashMap<>();
        for (DoseEntity e : db().doseDao().getRangeSync(date.toString(), date.toString())) {
            out.put(e.date + "|" + e.slot + "|" + e.medIndex, e.updatedAtMs);
        }
        return out;
    }

    public List<PendingDose> getPendingDosesSync() {
        offMain();
        List<PendingDose> out = new ArrayList<>();
        for (DoseEntity e : db().doseDao().getPendingSync()) {
            try {
                JSONObject p = open(e.payload);
                PendingDose d = new PendingDose();
                d.id = e.id;
                d.doseId = e.doseId;
                d.date = e.date;
                d.slot = e.slot;
                d.name = p.getString("name");
                d.status = e.status;
                d.atMs = p.getLong("atMs");
                out.add(d);
            } catch (JSONException ex) {
                throw wrap(ex);
            }
        }
        return out;
    }

    public void markDosesUploadedSync(List<Long> ids, long startedMs) {
        offMain();
        if (ids.isEmpty()) return;
        db().doseDao().markUploaded(ids, startedMs);
    }

    // Manually entered readings (kept only in the app, never written to Health Connect)

    public void insertManualVitalSync(LocalDate date, Double weightKg, Integer sys, Integer dia, Integer pulse) {
        offMain();
        try {
            JSONObject p = new JSONObject();
            if (weightKg != null) p.put("weightKg", weightKg.doubleValue());
            if (sys != null) p.put("bpSystolic", sys.intValue());
            if (dia != null) p.put("bpDiastolic", dia.intValue());
            if (pulse != null) p.put("pulse", pulse.intValue());
            ManualVitalEntity e = new ManualVitalEntity();
            e.date = date.toString();
            e.createdAtMs = System.currentTimeMillis();
            e.payload = seal(p);
            db().manualVitalDao().insert(e);
        } catch (JSONException e) {
            throw wrap(e);
        }
    }

    private static List<ManualVital> decodeManual(List<ManualVitalEntity> rows, boolean strict) {
        List<ManualVital> out = new ArrayList<>();
        int failed = 0;
        if (rows == null) return out;
        for (ManualVitalEntity e : rows) {
            try {
                JSONObject p = open(e.payload);
                ManualVital v = new ManualVital();
                v.date = LocalDate.parse(e.date);
                v.createdAtMs = e.createdAtMs;
                v.weightKg = p.has("weightKg") ? p.getDouble("weightKg") : null;
                v.sys = p.has("bpSystolic") ? p.getInt("bpSystolic") : null;
                v.dia = p.has("bpDiastolic") ? p.getInt("bpDiastolic") : null;
                v.pulse = p.has("pulse") ? p.getInt("pulse") : null;
                out.add(v);
            } catch (JSONException ex) {
                if (strict) throw wrap(ex);
                failed++;
            } catch (VaultException ex) {
                if (strict) throw ex;
                failed++;
            }
        }
        if (failed > 0) Log.w(Config.TAG, "skipped manual rows that failed to decrypt: " + failed);
        return out;
    }

    public List<ManualVital> getManualVitalsSync(LocalDate date) {
        offMain();
        return decodeManual(db().manualVitalDao().getOnDateSync(date.toString()), true);
    }

    public LiveData<List<ManualVital>> observeManualVitals(LocalDate from) {
        MediatorLiveData<List<ManualVital>> out = new MediatorLiveData<>();
        out.addSource(db().manualVitalDao().observeSince(from.toString()),
                rows -> CareLoopApp.db(() -> out.postValue(decodeManual(rows, false))));
        return out;
    }

    // Observers (decrypt off the main thread)

    public LiveData<List<DailySummary>> observeSummaries() {
        MediatorLiveData<List<DailySummary>> out = new MediatorLiveData<>();
        out.addSource(db().dailySummaryDao().observeAll(), rows -> CareLoopApp.db(() -> {
            List<DailySummaryEntity> safe = rows == null ? new ArrayList<DailySummaryEntity>() : rows;
            out.postValue(decodeSummaries(safe, false));
        }));
        return out;
    }

    public LiveData<CarePlan> observeCarePlan() {
        MediatorLiveData<CarePlan> out = new MediatorLiveData<>();
        out.addSource(db().carePlanDao().observe(), e -> CareLoopApp.db(() -> {
            if (e == null) {
                out.postValue(null);
                return;
            }
            try {
                out.postValue(decodePlan(e));
            } catch (VaultException ex) {
                Log.w(Config.TAG, "care plan unreadable: " + ex.getClass().getSimpleName());
                out.postValue(null);
            }
        }));
        return out;
    }
}
