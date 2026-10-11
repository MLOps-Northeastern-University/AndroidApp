package com.careloop.patient.net;

import android.content.Context;
import android.util.Log;

import com.careloop.patient.Config;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.Finding;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offline demo backend. Reads the enrollment response from assets and accepts uploads without sending them. */
public final class FakeCareLoopApi implements CareLoopApi {
    private static final String ASSET = "demo/enroll_DEMO-HK.json";
    private static final Pattern RELATIVE_DT = Pattern.compile("RELATIVE_DT:([+-]\\d+)T(\\d{2}):(\\d{2})");
    private static final Pattern RELATIVE = Pattern.compile("RELATIVE:([+-]\\d+)");

    private final Context app;

    public FakeCareLoopApi(Context ctx) {
        this.app = ctx.getApplicationContext();
    }

    @Override
    public EnrollResult enroll(String code) throws ApiException {
        String normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (!Config.DEMO_CODE.equals(normalized)) throw new ApiException(404, "unknown code");
        try {
            String text = readAsset();
            text = resolveRelative(text);
            JSONObject o = new JSONObject(text);
            CarePlan plan = CarePlan.fromEnrollJson(o);
            Thread.sleep(600);
            return new EnrollResult(plan.enrollmentId, plan.token, plan);
        } catch (IOException e) {
            throw new ApiException(ApiException.NETWORK, String.valueOf(e.getMessage()));
        } catch (JSONException e) {
            throw new ApiException(ApiException.BAD_RESPONSE, String.valueOf(e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(ApiException.NETWORK, "interrupted");
        }
    }

    /** "RELATIVE:+N" becomes a date N days from today; "RELATIVE_DT:+NTHH:MM" an ISO offset date-time. */
    static String resolveRelative(String text) {
        Matcher dt = RELATIVE_DT.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (dt.find()) {
            int days = Integer.parseInt(dt.group(1).replace("+", ""));
            ZonedDateTime at = LocalDate.now().plusDays(days)
                    .atTime(Integer.parseInt(dt.group(2)), Integer.parseInt(dt.group(3)))
                    .atZone(ZoneId.systemDefault());
            dt.appendReplacement(sb, at.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        }
        dt.appendTail(sb);
        Matcher d = RELATIVE.matcher(sb.toString());
        StringBuffer out = new StringBuffer();
        while (d.find()) {
            int days = Integer.parseInt(d.group(1).replace("+", ""));
            d.appendReplacement(out, LocalDate.now().plusDays(days).toString());
        }
        d.appendTail(out);
        return out.toString();
    }

    private String readAsset() throws IOException {
        try (InputStream is = app.getAssets().open(ASSET)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public void uploadSummaries(String enrollmentId, String token, List<DailySummary> summaries) {
        Log.i(Config.TAG, "fake upload: " + summaries.size() + " summaries");
    }

    @Override
    public void uploadFindings(String enrollmentId, String token, List<Finding> findings) {
        Log.i(Config.TAG, "fake upload: " + findings.size() + " findings");
    }

    @Override
    public void uploadCheckIn(String enrollmentId, String token, long createdAtMs,
                              Map<String, Integer> answers, String mode, int outcome) {
        Log.i(Config.TAG, "fake upload: 1 check-in (" + mode + ")");
    }

    @Override
    public void uploadDoses(String enrollmentId, String token, List<RecoveryRepository.PendingDose> items) {
        Log.i(Config.TAG, "fake upload: " + items.size() + " medicine records");
    }

    /** Demo: the care team "reviews" at 09:20 on any day the phone has synced. */
    @Override
    public String fetchReviewedAt(String enrollmentId, String token) {
        LocalTime reviewAt = LocalTime.of(9, 20);
        if (Prefs.get(app).getLastSyncMs() > 0 && LocalTime.now().isAfter(reviewAt)) {
            return LocalDate.now().atTime(reviewAt).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        }
        return null;
    }

    @Override
    public void closeEnrollment(String enrollmentId, String token, String reason) {
        Log.i(Config.TAG, "fake close: " + reason);
    }
}
