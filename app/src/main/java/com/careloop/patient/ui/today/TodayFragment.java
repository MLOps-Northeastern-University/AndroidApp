package com.careloop.patient.ui.today;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.R;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.Monitoring;
import com.careloop.patient.core.reading.DataCheck;
import com.careloop.patient.Prefs;
import com.careloop.patient.core.reading.Metric;
import com.careloop.patient.core.reading.Reading;
import com.careloop.patient.core.reading.Units;
import com.google.android.material.color.MaterialColors;
import com.careloop.patient.core.summary.Compare;
import com.careloop.patient.core.summary.DaySummary;
import com.careloop.patient.core.summary.SleepSummary;
import com.careloop.patient.ui.widget.StageBarView;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentTodayBinding;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.databinding.ItemAppointmentBinding;
import com.careloop.patient.databinding.ItemDoseBinding;
import com.careloop.patient.ui.care.AppointmentRows;
import com.careloop.patient.databinding.ItemMessageBinding;
import com.careloop.patient.ui.messages.MessagesFragment;
import com.careloop.patient.ui.meds.DoseRows;
import com.careloop.patient.readings.ManualReadings;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;
import com.careloop.patient.ui.checkin.QuickCheckInPanel;
import com.careloop.patient.ui.help.HelpFragment;
import com.careloop.patient.core.pack.CheckInResponse;
import com.careloop.patient.core.pack.SafetyRule;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

public class TodayFragment extends Fragment {
    private FragmentTodayBinding binding;
    private TodayViewModel vm;
    private QuickCheckInPanel quick;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTodayBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(TodayViewModel.class);
        binding.todayRefresh.setOnRefreshListener(this::syncNow);
        binding.todaySyncNow.setOnClickListener(v -> syncNow());
        binding.checkFix.setOnClickListener(v -> Links.openHealthConnect(this));
        binding.checkinNow.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.checkInFragment));
        binding.addReading.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.manualReadingFragment));
        binding.latestAll.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.readingsFragment));
        binding.apptAll.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.careFragment));
        binding.todayMessagesAll.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.messagesFragment));
        binding.todayMedsAll.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.medicinesFragment));
        binding.todayMedsChanged.medsChangedOpen.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.medicinesChangedFragment));
        vm.state().observe(getViewLifecycleOwner(), this::render);
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
        WorkManager.getInstance(requireContext()).getWorkInfosForUniqueWorkLiveData(Config.WORK_SYNC_NOW)
                .observe(getViewLifecycleOwner(), this::renderSyncing);
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void syncNow() {
        WorkScheduler.syncNow(requireContext(), WorkScheduler.REASON_MANUAL, false, false);
    }

    private void renderSyncing(List<WorkInfo> infos) {
        if (binding == null) return;
        boolean running = false;
        for (WorkInfo w : infos) if (w.getState() == WorkInfo.State.RUNNING) running = true;
        binding.todayRefresh.setRefreshing(running);
        binding.todaySyncNow.setEnabled(!running);
        binding.todaySyncNow.setText(running ? R.string.today_syncing : R.string.today_sync_now);
    }

    private void render(TodayViewModel.State s) {
        if (binding == null || s == null || s.plan == null) return;
        CarePlan plan = s.plan;
        int hour = LocalTime.now().getHour();
        // Late at night and before dawn, just "Hello": "Good evening" at 2 AM reads wrong, "Good night" like goodbye.
        int hello = hour >= 5 && hour < 12 ? R.string.today_morning
                : hour >= 12 && hour < 18 ? R.string.today_afternoon
                : hour >= 18 && hour < 22 ? R.string.today_evening : R.string.today_hello;
        binding.todayHello.setText(getString(hello, plan.patient.displayName()));

        StringBuilder synced = new StringBuilder();
        if (s.lastSyncMs == 0) synced.append(getString(R.string.today_synced_never));
        else synced.append(getString(R.string.today_synced, Format.ago(requireContext(), s.lastSyncMs)));
        if (s.waiting > 0) synced.append(" · ").append(getResources().getQuantityString(R.plurals.today_waiting, s.waiting, s.waiting));
        if (!s.lastSyncOk) synced.append('\n').append(getString(R.string.today_synced_failed));
        binding.todaySynced.setText(synced);

        renderWindow(plan);
        renderMedicines(s);
        renderCheckIn(s);
        renderAppointment(s);
        binding.addReading.setVisibility(ManualReadings.offered(plan) ? View.VISIBLE : View.GONE);
        renderQuick(s);
        renderLatest(s.latest);
        renderSleep(s.sleep);
        renderDay(s.plan, s.day);
        renderWatch(s);
        com.careloop.patient.debugtools.DemoMode.today(this, binding.todayDemo);   // debug and staging: demo mode
        binding.todayMessages.setVisibility(s.messages.isEmpty() ? View.GONE : View.VISIBLE);
        binding.todayMessagesList.removeAllViews();
        for (LocalStore.MessageEntry e : s.messages) {
            MessagesFragment.bind(this, ItemMessageBinding.inflate(getLayoutInflater(), binding.todayMessagesList, true), e);
        }
        renderCheck(s.problems);
    }

    private void renderWindow(CarePlan plan) {
        Monitoring m = plan.monitoring;
        LocalDate today = LocalDate.now();
        int length = m.lengthDays();
        if (m.state(today) == Monitoring.STATE_NOT_STARTED) {
            binding.windowDay.setText(getString(R.string.window_not_started, Format.shortDate(m.startDate)));
            binding.windowOf.setText(null);
            binding.windowLeft.setText(null);
            binding.windowTicks.setWindow(length, 0);
        } else {
            int day = m.dayNumber(today);
            int left = m.daysLeft(today);
            binding.windowDay.setText(getString(R.string.window_day, day));
            binding.windowOf.setText(getString(R.string.window_of, length));
            binding.windowLeft.setText(left <= 0 ? getString(R.string.window_last_day) : getResources().getQuantityString(R.plurals.window_left, left, left));
            binding.windowTicks.setWindow(length, day);
        }
        String doctor = plan.careTeam.doctor;
        binding.windowWith.setText(doctor == null || doctor.trim().isEmpty()
                ? getString(R.string.window_with_team, Format.shortDate(m.endDate))   // the Backend sends no care team yet
                : getString(R.string.window_with, doctor, Format.shortDate(m.endDate)));
    }

    /** The next pending dose only, so Today says what to do now; the rest are on Medicines. "All done" once every dose today is marked. */
    private void renderMedicines(TodayViewModel.State s) {
        binding.todayMedsChanged.getRoot().setVisibility(s.medicinesChanged ? View.VISIBLE : View.GONE);
        binding.todayMedsCard.setVisibility(s.dosesToday.isEmpty() ? View.GONE : View.VISIBLE);
        binding.todayMedsList.removeAllViews();
        int shown = 0;
        for (LocalStore.DoseEntry e : s.dosesToday) {
            if (!e.isPending() || shown == 1) continue;
            ItemDoseBinding row = ItemDoseBinding.inflate(getLayoutInflater(), binding.todayMedsList, true);
            DoseRows.bind(row, e, s.plan.prescription.medicine(e.dose.medicineId));
            shown++;
        }
        if (shown == 0 && !s.dosesToday.isEmpty()) {
            TextView done = new TextView(requireContext());
            done.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            done.setText(R.string.today_meds_done);
            done.setPadding(0, 16, 0, 0);
            binding.todayMedsList.addView(done);
        }
    }

    private void renderCheckIn(TodayViewModel.State s) {
        boolean hasQuestions = !s.plan.questions().isEmpty();
        if (s.checkInAsked) binding.checkinText.setText(R.string.today_checkin_asked);
        else if (s.checkInDone) binding.checkinText.setText(R.string.today_checkin_done);
        else if (s.checkInTime != null) binding.checkinText.setText(getString(R.string.today_checkin_at, Format.time(s.checkInTime)));
        else binding.checkinText.setText(R.string.today_checkin_any);
        binding.checkinNow.setVisibility(hasQuestions && !s.checkInDone && !s.demoReplay ? View.VISIBLE : View.GONE);
    }

    /**
     * The movement check-in about the last full hour. Made again when the hour moves on; left alone on any other
     * refresh, so a sync mid-answer does not start it over. Told already: a thank-you until the next hour.
     */
    private void renderQuick(TodayViewModel.State s) {
        boolean on = s.quick != null;
        binding.quickCard.setVisibility(on ? View.VISIBLE : View.GONE);
        // The daily check-in card is for the other packs; with the movement check-in it keeps only Add a reading.
        // A demo replay asks nothing either: it sends the diary's check-ins itself.
        boolean noAsk = on || s.demoReplay;
        binding.checkinTitle.setVisibility(noAsk ? View.GONE : View.VISIBLE);
        binding.checkinText.setVisibility(noAsk ? View.GONE : View.VISIBLE);
        if (noAsk) binding.checkinNow.setVisibility(View.GONE);
        binding.checkinCard.setVisibility(noAsk && binding.addReading.getVisibility() != View.VISIBLE ? View.GONE : View.VISIBLE);
        if (!on) {
            quick = null;
            return;
        }
        boolean fresh = quick == null || !quick.hour.equals(s.quickHour);
        if (fresh) quick = new QuickCheckInPanel(binding.quick, s.quick, s.quickHour, CheckInResponse.TRIGGER_PATIENT, this::quickSent);
        if (s.quickAnswered) {
            if (quick.step() != QuickCheckInPanel.STEP_DONE) quick.showDone(false);
        } else if (fresh || quick.step() == QuickCheckInPanel.STEP_DONE) {
            quick.start(null);
        }
    }

    private void quickSent(List<SafetyRule> hits) {
        if (hits.isEmpty() || !isAdded() || isStateSaved()) return;
        NavHostFragment.findNavController(this).navigate(R.id.helpFragment, HelpFragment.args(hits.get(0).id));
    }

    /** The patient's own newest values, with when they were taken. No judgement of the numbers. */
    private void renderLatest(List<Reading> latest) {
        binding.latestCard.setVisibility(latest.isEmpty() ? View.GONE : View.VISIBLE);
        binding.latestList.removeAllViews();
        Context c = requireContext();
        NumberFormat one = NumberFormat.getNumberInstance();
        one.setMaximumFractionDigits(1);
        boolean lb = !Prefs.UNIT_KG.equals(Prefs.get(c).weightUnit());
        for (Reading r : latest) {
            if (r.value() == null || Metric.BLOOD_PRESSURE.equals(r.metric) && r.diastolic() == null) continue;
            String what;
            switch (r.metric) {
                case Metric.BLOOD_GLUCOSE: what = getString(R.string.latest_glucose, one.format(r.value())); break;
                case Metric.BLOOD_PRESSURE:
                    what = getString(R.string.latest_bp, r.value().intValue(), r.diastolic().intValue());
                    break;
                default:
                    what = lb ? getString(R.string.latest_weight_lb, one.format(Units.kgToLb(r.value())))
                            : getString(R.string.latest_weight_kg, one.format(r.value()));
                    break;
            }
            String when = Format.ago(c, r.time.toEpochMilli()).toString();
            StringBuilder line = new StringBuilder(when);
            if (Reading.ENTRY_MANUAL.equals(r.entry())) line.append(" · ").append(getString(R.string.latest_typed));
            String meal = mealLabel(r.meal());
            if (meal != null) line.append(" · ").append(meal);
            TextView a = new TextView(c);
            a.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
            a.setText(what);
            a.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, 0);
            TextView b = new TextView(c);
            b.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
            b.setTextColor(MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant));
            b.setText(line);
            binding.latestList.addView(a);
            binding.latestList.addView(b);
        }
    }

    private String mealLabel(String meal) {
        if ("after_meal".equals(meal)) return getString(R.string.reading_meal_after);
        if ("before_meal".equals(meal)) return getString(R.string.reading_meal_before);
        if ("fasting".equals(meal)) return getString(R.string.reading_meal_fasting);
        return null;
    }

    /** The contract's Today shows the next appointment: when, with whom, where or a Join button. */
    private void renderAppointment(TodayViewModel.State s) {
        Appointment a = s.nextAppointment;
        binding.apptCard.setVisibility(a == null ? View.GONE : View.VISIBLE);
        binding.apptSlot.removeAllViews();
        if (a == null) return;
        ZoneId z = ZoneId.systemDefault();
        long days = ChronoUnit.DAYS.between(LocalDate.now(z), a.start.atZone(z).toLocalDate());
        String when = days <= 0 ? getString(R.string.today_appt_today) : days == 1 ? getString(R.string.today_appt_tomorrow)
                : getResources().getQuantityString(R.plurals.today_appt_in_days, (int) days, (int) days);
        binding.apptTitle.setText(getString(R.string.today_appt_title, when));
        ItemAppointmentBinding row = ItemAppointmentBinding.inflate(getLayoutInflater(), binding.apptSlot, true);
        // The row is a card of its own on Care; inside this card it drops its outline and margin.
        row.getRoot().setStrokeWidth(0);
        row.getRoot().setCardBackgroundColor(android.graphics.Color.TRANSPARENT);
        ((ViewGroup.MarginLayoutParams) row.getRoot().getLayoutParams()).topMargin = 0;
        AppointmentRows.bind(this, row, a, s.plan.careTeam.doctor);
    }

    /**
     * Descriptive only: what the most recent finished night was, next to the patient's usual. No score. Before
     * waking up (or with no new session yet) this is the night before, named by its date.
     */
    private void renderSleep(SleepSummary sl) {
        binding.sleepCard.setVisibility(sl == null || sl.asleepMin == 0 ? View.GONE : View.VISIBLE);
        if (sl == null || sl.asleepMin == 0) return;
        Context c = requireContext();
        ZoneId z = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(z);
        binding.sleepTitle.setText(sl.endedOn(today, z) ? getString(R.string.sleep_title)
                : getString(R.string.sleep_title_date, Format.dayDate(sl.end.atZone(z).toLocalDate())));
        binding.sleepAsleep.setText(getString(R.string.sleep_asleep, Format.duration(c, sl.asleepMin)));
        ZoneId zone = ZoneId.systemDefault();
        String times = getString(R.string.sleep_times, Format.time(sl.start.atZone(zone).toLocalTime()),
                Format.time(sl.end.atZone(zone).toLocalTime()));
        if (sl.wakeCount != null) {
            times += " · " + getResources().getQuantityString(R.plurals.sleep_wakes, sl.wakeCount, sl.wakeCount);
        }
        binding.sleepTimes.setText(times);
        binding.sleepBar.setStages(sl.deepMin, sl.lightMin, sl.remMin, sl.awakeMin);
        binding.sleepLegend.setText(legend(c, sl));
        StringBuilder cmp = new StringBuilder();
        String usual = sl.usualAsleepMin == null ? null : Format.duration(c, (int) Math.round(sl.usualAsleepMin));
        int diff = sl.usualAsleepMin == null ? 0 : (int) Math.round(Math.abs(sl.asleepMin - sl.usualAsleepMin));
        switch (sl.asleepCompared()) {
            case Compare.SAME: cmp.append(getString(R.string.sleep_same, usual)); break;
            case Compare.LESS: cmp.append(getString(R.string.sleep_less, Format.duration(c, diff), usual)); break;
            case Compare.MORE: cmp.append(getString(R.string.sleep_more, Format.duration(c, diff), usual)); break;
            default: cmp.append(getString(R.string.sleep_no_usual)); break;
        }
        if (sl.deepCompared() == Compare.LESS) cmp.append(' ').append(getString(R.string.sleep_deep_less));
        else if (sl.deepCompared() == Compare.MORE) cmp.append(' ').append(getString(R.string.sleep_deep_more));
        binding.sleepCompare.setText(cmp);
    }

    /** "Deep 1 h 40 min · Light ..." with a coloured square before each stage, matching the bar. */
    private CharSequence legend(Context c, SleepSummary sl) {
        String text = getString(R.string.sleep_legend, Format.duration(c, sl.deepMin), Format.duration(c, sl.lightMin),
                Format.duration(c, sl.remMin), Format.duration(c, sl.awakeMin));
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int[] colors = StageBarView.colors(binding.getRoot());
        String[] parts = text.split(" · ");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append("   ");
            int at = sb.length();
            sb.append("\u25A0\u00A0");   // the square stays with its stage
            if (i < colors.length) sb.setSpan(new ForegroundColorSpan(colors[i]), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(parts[i].replace(' ', '\u00A0'));   // wrap between stages, never inside one
        }
        return sb;
    }

    /** The watch's wrist movement today: minutes worn, and when the newest data came, or what to do when none has. */
    private void renderWatch(TodayViewModel.State s) {
        binding.watchCard.setVisibility(s.watch ? View.VISIBLE : View.GONE);
        if (!s.watch) return;
        String wrist = Format.wrist(requireContext(), s.plan.settings.watch.wrist);
        String last;
        if (s.watchLastEnd == null) {
            binding.watchWorn.setText(getString(R.string.watch_none_yet, wrist));
            last = getString(R.string.watch_hours, Format.time(s.plan.settings.watch.from), Format.time(s.plan.settings.watch.to));
        } else {
            binding.watchWorn.setText(getString(R.string.watch_worn_today, Format.duration(requireContext(), s.watchWornMinutes)));
            last = getString(R.string.watch_last_data,
                    Format.time(s.watchLastEnd.atZone(java.time.ZoneId.systemDefault()).toLocalTime()));
        }
        // Demo mode: the replayed patient is the watch
        binding.watchLast.setText(s.demoWatch == null ? last : s.demoWatch + "\n" + last);
    }

    private void renderDay(CarePlan plan, DaySummary d) {
        boolean show = d != null && (d.hasHeart() || d.steps > 0);
        binding.dayCard.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        boolean heart = plan.metrics().contains(Metric.HEART_RATE);
        binding.dayHeart.setVisibility(heart && d.hrAverage != null ? View.VISIBLE : View.GONE);
        if (d.hrAverage != null) binding.dayHeart.setText(getString(R.string.day_heart, d.hrLow, d.hrHigh, d.hrAverage));
        binding.dayHeartAsleep.setVisibility(heart && d.hrAsleep != null ? View.VISIBLE : View.GONE);
        if (d.hrAsleep != null) {
            int usual = d.usualHrAsleep == null ? 0 : (int) Math.round(d.usualHrAsleep);
            switch (d.asleepHrCompared()) {
                case Compare.SAME: binding.dayHeartAsleep.setText(getString(R.string.day_heart_asleep_same, d.hrAsleep)); break;
                case Compare.MORE: binding.dayHeartAsleep.setText(getString(R.string.day_heart_asleep_more, d.hrAsleep, usual)); break;
                case Compare.LESS: binding.dayHeartAsleep.setText(getString(R.string.day_heart_asleep_less, d.hrAsleep, usual)); break;
                default: binding.dayHeartAsleep.setText(getString(R.string.day_heart_asleep, d.hrAsleep)); break;
            }
        }
        boolean steps = plan.metrics().contains(Metric.STEPS);
        binding.daySteps.setVisibility(steps ? View.VISIBLE : View.GONE);
        NumberFormat nf = NumberFormat.getIntegerInstance();
        String now = nf.format(d.steps);
        switch (d.stepsCompared()) {
            case Compare.SAME: binding.daySteps.setText(getString(R.string.day_steps_same, now)); break;
            case Compare.LESS:
            case Compare.MORE:
                binding.daySteps.setText(getString(R.string.day_steps_usual, now, nf.format(Math.round(d.usualStepsByNow))));
                break;
            default: binding.daySteps.setText(getString(R.string.day_steps, now)); break;
        }
    }

    private void renderCheck(List<DataCheck.Problem> problems) {
        if (problems.isEmpty()) {
            binding.checkText.setText(R.string.check_ok);
            binding.checkFix.setVisibility(View.GONE);
            return;
        }
        StringBuilder sb = new StringBuilder();
        boolean fixable = false;
        for (DataCheck.Problem p : problems) {
            if (sb.length() > 0) sb.append("\n\n");
            switch (p.code) {
                case DataCheck.HC_UNAVAILABLE: sb.append(getString(R.string.check_hc_unavailable)); break;
                case DataCheck.PERMISSION_OFF:
                    sb.append(getString(R.string.check_permission_off, Format.metric(requireContext(), p.metric)));
                    fixable = true;
                    break;
                case DataCheck.BACKGROUND_OFF: sb.append(getString(R.string.check_background_off)); fixable = true; break;
                case DataCheck.BATTERY_RESTRICTED: sb.append(getString(R.string.check_battery)); break;
                case DataCheck.WATCH_SILENT: sb.append(getString(R.string.check_watch_silent)); break;
                case DataCheck.NO_WATCH_MOVEMENT: sb.append(getString(R.string.check_no_watch_movement)); break;
                default: break;
            }
        }
        binding.checkText.setText(sb);
        binding.checkFix.setVisibility(fixable ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        quick = null;
        binding = null;
    }
}
