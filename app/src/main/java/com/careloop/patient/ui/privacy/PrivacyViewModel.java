package com.careloop.patient.ui.privacy;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import com.careloop.patient.R;
import com.careloop.patient.core.DailySummary;
import com.careloop.patient.core.RecoveryWindow;
import com.careloop.patient.data.CarePlan;
import com.careloop.patient.data.RecoveryRepository;
import com.careloop.patient.health.SourceNames;
import com.careloop.patient.privacy.WindowGuard;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PrivacyViewModel extends AndroidViewModel {

    public static final class PrivacyState {
        public String windowText;
        public String sharedTitle;
        public String untilText;
        public String endTitle;
        public String careTeamName;
        public String sourcesText;   // null when no source has been seen yet
    }

    private final LiveData<CarePlan> plan;
    private final LiveData<List<DailySummary>> summaries;
    private final MediatorLiveData<PrivacyState> state = new MediatorLiveData<>();

    public PrivacyViewModel(@NonNull Application app) {
        super(app);
        RecoveryRepository repo = RecoveryRepository.get(app);
        plan = repo.observeCarePlan();
        summaries = repo.observeSummaries();
        state.addSource(plan, p -> recompute());
        state.addSource(summaries, s -> recompute());
    }

    public LiveData<PrivacyState> state() { return state; }

    private void recompute() {
        CarePlan p = plan.getValue();
        Application app = getApplication();
        RecoveryWindow w = WindowGuard.window(app);
        if (p == null || w == null) return;
        LocalDate today = LocalDate.now();
        DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault());
        String end = w.endDate().format(f);

        PrivacyState s = new PrivacyState();
        s.careTeamName = p.careTeamName;
        s.windowText = app.getString(R.string.data_window_text, w.dayNumber(today), w.lengthDays, end);
        s.sharedTitle = app.getString(R.string.data_shared_title, p.careTeamName);
        s.untilText = app.getString(R.string.data_until, end);
        s.endTitle = app.getString(R.string.data_end_title, w.shredDate().format(f));

        Set<String> labels = new LinkedHashSet<>();
        List<DailySummary> list = summaries.getValue();
        if (list != null) {
            for (DailySummary d : list) for (String pkg : d.sources) labels.add(SourceNames.friendly(app, pkg));
        }
        if (!labels.isEmpty()) {
            s.sourcesText = app.getString(R.string.data_sources, String.join(", ", new ArrayList<>(labels)));
        }
        state.setValue(s);
    }

}
