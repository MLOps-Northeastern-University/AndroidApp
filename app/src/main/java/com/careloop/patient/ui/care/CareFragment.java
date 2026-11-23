package com.careloop.patient.ui.care;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.core.plan.CareTeam;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentCareBinding;
import com.careloop.patient.databinding.ItemCareRowBinding;
import com.careloop.patient.databinding.ItemCareTileBinding;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Care, most useful first: the next appointment (or the request waiting for a time, or the way to ask), three
 * things to do, what is coming up or waiting, and the care team and lab results as short rows.
 */
public class CareFragment extends Fragment {
    /** Answered without a booking this many days ago, a request still shows, with the care team's note. */
    private static final int RECENT_DAYS = 14;

    private FragmentCareBinding binding;
    private CareViewModel vm;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCareBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        vm = new ViewModelProvider(this).get(CareViewModel.class);
        binding.careRefresh.setOnRefreshListener(() -> {
            WorkScheduler.syncNow(requireContext(), WorkScheduler.REASON_MANUAL, false, false);
            binding.careRefresh.setRefreshing(false);
        });
        tile(binding.tileAppointment, R.drawable.ic_event, R.string.care_tile_appointment, v -> ask(PatientRequest.APPOINTMENT));
        tile(binding.tileCallBack, R.drawable.ic_phone_callback, R.string.care_tile_call_back, v -> ask(PatientRequest.CALL_BACK));
        tile(binding.tileClinic, R.drawable.ic_call, R.string.care_tile_clinic, null);
        vm.state().observe(getViewLifecycleOwner(), this::render);
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void ask(String type) {
        NavHostFragment.findNavController(this).navigate(R.id.requestFormFragment, RequestFormFragment.args(type));
    }

    private static void tile(ItemCareTileBinding t, @DrawableRes int icon, int label, @Nullable View.OnClickListener click) {
        t.tileIcon.setImageResource(icon);
        t.tileLabel.setText(label);
        t.getRoot().setContentDescription(t.getRoot().getContext().getString(label));
        if (click != null) t.getRoot().setOnClickListener(click);
    }

    private void render(CareViewModel.State s) {
        if (binding == null || s == null) return;
        CarePlan plan = s.plan;
        CareTeam team = plan.careTeam;

        // A booking's note from the care team, by appointment id; and the appointment request still waiting
        Map<String, String> notes = new HashMap<>();
        LocalStore.RequestEntry waiting = null;
        for (LocalStore.RequestEntry r : s.requests) {
            if (isCallBack(r)) continue;
            if (r.appointmentId != null && r.note != null) notes.put(r.appointmentId, r.note);
            if (waiting == null && isWaiting(r.status)) waiting = r;
        }
        Appointment next = s.upcoming.isEmpty() ? null : s.upcoming.get(0);
        renderNext(next, waiting, notes, team);

        String phone = team.dialNumber();
        binding.tileClinic.getRoot().setVisibility(phone == null ? View.GONE : View.VISIBLE);
        binding.tileClinic.getRoot().setOnClickListener(v -> Links.dial(this, phone));

        renderList(s, next, waiting, notes, team);
        renderMore(team);
    }

    // ---- The top card ----

    private void renderNext(@Nullable Appointment next, @Nullable LocalStore.RequestEntry waiting,
                            Map<String, String> notes, CareTeam team) {
        binding.nextNote.setVisibility(View.GONE);
        binding.nextSecondary.setVisibility(View.GONE);
        binding.nextPrimary.setVisibility(View.VISIBLE);
        binding.nextPrimary.setIcon(null);
        if (next != null) {
            ZonedDateTime z = next.start.atZone(ZoneId.systemDefault());
            binding.nextLabel.setText(R.string.care_next_label);
            binding.nextDate.setText(Format.dayDate(z.toLocalDate()));
            binding.nextTime.setText(getString(R.string.care_next_time, Format.time(z.toLocalTime()), whenFromNow(z.toLocalDate())));
            binding.nextDetail.setText(withAndWhere(next, team));
            String note = notes.get(next.id);
            if (note != null) {
                binding.nextNote.setVisibility(View.VISIBLE);
                binding.nextNote.setText(getString(R.string.appt_team_note, note));
            }
            if (next.isVideo()) {
                binding.nextPrimary.setText(R.string.appt_join);
                binding.nextPrimary.setOnClickListener(v -> join(next));
                binding.nextSecondary.setVisibility(View.VISIBLE);
                binding.nextSecondary.setText(R.string.appt_calendar);
                binding.nextSecondary.setOnClickListener(v -> calendar(next, team));
            } else {
                binding.nextPrimary.setText(R.string.appt_calendar);
                binding.nextPrimary.setIconResource(R.drawable.ic_event);
                binding.nextPrimary.setOnClickListener(v -> calendar(next, team));
            }
        } else if (waiting != null) {
            binding.nextLabel.setText(PatientRequest.URGENT_APPOINTMENT.equals(waiting.type)
                    ? R.string.care_waiting_urgent_label : R.string.care_waiting_label);
            binding.nextDate.setText(waiting.reason);
            String suggested = suggested(waiting.preferredTimes);
            binding.nextTime.setText(suggested == null ? getString(R.string.care_waiting_any)
                    : getString(R.string.request_you_suggested, suggested));
            binding.nextDetail.setText(waiting.createdAt == null ? null
                    : getString(R.string.care_waiting_sent, Format.dateTime(waiting.createdAt)));
            binding.nextPrimary.setVisibility(View.GONE);
        } else {
            binding.nextLabel.setText(R.string.care_appointments);
            binding.nextDate.setText(R.string.care_none_title);
            binding.nextTime.setText(R.string.care_none_body);
            binding.nextDetail.setText(null);
            binding.nextPrimary.setText(R.string.care_ask_appointment);
            binding.nextPrimary.setIconResource(R.drawable.ic_event);
            binding.nextPrimary.setOnClickListener(v -> ask(PatientRequest.APPOINTMENT));
        }
        binding.nextDetail.setVisibility(binding.nextDetail.getText().length() == 0 ? View.GONE : View.VISIBLE);
    }

    private String whenFromNow(LocalDate day) {
        long days = ChronoUnit.DAYS.between(LocalDate.now(), day);
        if (days <= 0) return getString(R.string.today_appt_today);
        if (days == 1) return getString(R.string.today_appt_tomorrow);
        return getResources().getQuantityString(R.plurals.today_appt_in_days, (int) days, (int) days);
    }

    private String withAndWhere(Appointment a, CareTeam team) {
        String with = a.with == null ? team.doctor : a.with;
        String what = with == null || with.isEmpty() ? getString(a.isVideo() ? R.string.appt_video_plain : R.string.appt_in_person_plain)
                : getString(a.isVideo() ? R.string.appt_video : R.string.appt_in_person, with);
        return a.isVideo() || a.location == null ? what : what + " · " + a.location;
    }

    private void join(Appointment a) {
        Uri u = Uri.parse(a.videoUrl);
        if ("https".equalsIgnoreCase(u.getScheme())) Links.open(this, u);
    }

    private void calendar(Appointment a, CareTeam team) {
        AppointmentRows.addToCalendar(this, binding.getRoot(), a, a.with == null ? team.doctor : a.with);
    }

    // ---- Coming up and waiting ----

    private void renderList(CareViewModel.State s, @Nullable Appointment next, @Nullable LocalStore.RequestEntry waiting,
                            Map<String, String> notes, CareTeam team) {
        ViewGroup list = binding.careList;
        list.removeAllViews();
        ZoneId zone = ZoneId.systemDefault();
        for (Appointment a : s.upcoming) {
            if (a == next) continue;
            ZonedDateTime z = a.start.atZone(zone);
            ItemCareRowBinding r = row(list, R.drawable.ic_event,
                    Format.dayDate(z.toLocalDate()) + " · " + Format.time(z.toLocalTime()), withAndWhere(a, team));
            String note = notes.get(a.id);
            if (note != null) status(r, getString(R.string.appt_team_note, note), com.google.android.material.R.attr.colorOnSurfaceVariant);
            r.getRoot().setOnClickListener(v -> details(a, team, notes.get(a.id)));
        }
        Instant recent = Instant.now().minus(Duration.ofDays(RECENT_DAYS));
        for (LocalStore.RequestEntry q : s.requests) {
            if (q == waiting && next == null) continue;   // it is the top card
            boolean callBack = isCallBack(q);
            boolean open = isWaiting(q.status);
            if (!open && (PatientRequest.SCHEDULED.equals(q.status) || q.updatedAt != null && q.updatedAt.isBefore(recent))) continue;
            ItemCareRowBinding r = row(list, callBack ? R.drawable.ic_phone_callback : R.drawable.ic_event,
                    typeLabel(q.type), q.reason);
            r.rowChevron.setVisibility(View.INVISIBLE);
            String label = open ? getString(callBack ? R.string.care_waiting_call : R.string.care_waiting_time)
                    : getString(CareFragment.statusLabelRes(q.status));
            if (q.note != null && !open) label = label + " · " + q.note;
            status(r, label, open || PatientRequest.CALLED_BACK.equals(q.status)
                    ? androidx.appcompat.R.attr.colorPrimary : com.google.android.material.R.attr.colorOnSurfaceVariant);
        }
        for (Appointment a : s.cancelled) {
            ZonedDateTime z = a.start.atZone(zone);
            ItemCareRowBinding r = row(list, R.drawable.ic_event,
                    Format.dayDate(z.toLocalDate()) + " · " + Format.time(z.toLocalTime()), withAndWhere(a, team));
            r.rowChevron.setVisibility(View.INVISIBLE);
            r.rowTitle.setAlpha(0.6f);
            status(r, getString(R.string.care_cancelled), androidx.appcompat.R.attr.colorError);
        }
        boolean any = list.getChildCount() > 0;
        binding.careListTitle.setVisibility(any ? View.VISIBLE : View.GONE);
        binding.careListCard.setVisibility(any ? View.VISIBLE : View.GONE);
    }

    private ItemCareRowBinding row(ViewGroup into, @DrawableRes int icon, CharSequence title, @Nullable CharSequence detail) {
        if (into.getChildCount() > 0) {
            View line = new View(requireContext());
            line.setBackgroundColor(MaterialColors.getColor(into, com.google.android.material.R.attr.colorOutlineVariant));
            into.addView(line, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        ItemCareRowBinding r = ItemCareRowBinding.inflate(getLayoutInflater(), into, true);
        r.rowIcon.setImageResource(icon);
        r.rowTitle.setText(title);
        r.rowDetail.setText(detail);
        r.rowDetail.setVisibility(detail == null || detail.length() == 0 ? View.GONE : View.VISIBLE);
        return r;
    }

    private static void status(ItemCareRowBinding r, CharSequence text, int colorAttr) {
        r.rowStatus.setVisibility(View.VISIBLE);
        r.rowStatus.setText(text);
        r.rowStatus.setTextColor(MaterialColors.getColor(r.getRoot(), colorAttr));
    }

    private void details(Appointment a, CareTeam team, @Nullable String note) {
        ZonedDateTime z = a.start.atZone(ZoneId.systemDefault());
        String body = withAndWhere(a, team) + (note == null ? "" : "\n\n" + getString(R.string.appt_team_note, note));
        MaterialAlertDialogBuilder d = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(Format.dayDate(z.toLocalDate()) + " · " + Format.time(z.toLocalTime()))
                .setMessage(body)
                .setPositiveButton(R.string.appt_calendar, (x, w) -> calendar(a, team))
                .setNegativeButton(android.R.string.cancel, null);
        if (a.isVideo()) d.setNeutralButton(R.string.appt_join, (x, w) -> join(a));
        d.show();
    }

    // ---- The care team and labs ----

    private void renderMore(CareTeam team) {
        ViewGroup more = binding.careMore;
        more.removeAllViews();
        String clinic = team.hospital == null || team.hospital.isEmpty() ? getString(R.string.care_team_not_set) : team.hospital;
        String detail = team.hours == null ? clinic : clinic + " · " + team.hours;
        ItemCareRowBinding t = row(more, R.drawable.ic_people,
                team.doctor == null || team.doctor.isEmpty() ? getString(R.string.care_team_row) : team.doctor, detail);
        t.getRoot().setOnClickListener(v -> teamDetails(team));
        ItemCareRowBinding l = row(more, R.drawable.ic_lab, getString(R.string.care_labs_row), getString(R.string.care_labs_detail));
        l.getRoot().setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.labsFragment));
    }

    private void teamDetails(CareTeam team) {
        StringBuilder body = new StringBuilder();
        if (team.doctor != null && !team.doctor.isEmpty()) body.append(team.doctor).append('\n');
        if (team.hospital != null && !team.hospital.isEmpty()) body.append(team.hospital).append('\n');
        if (team.clinicPhone != null && !team.clinicPhone.isEmpty()) body.append(team.clinicPhone).append('\n');
        if (team.hours != null && !team.hours.isEmpty()) body.append(getString(R.string.care_hours, team.hours));
        MaterialAlertDialogBuilder d = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.care_team_row)
                .setMessage(body.length() == 0 ? getString(R.string.care_team_not_set) : body.toString().trim())
                .setNegativeButton(android.R.string.cancel, null);
        if (team.dialNumber() != null) d.setPositiveButton(R.string.care_tile_clinic, (x, w) -> Links.dial(this, team.dialNumber()));
        d.show();
    }

    // ---- Words ----

    private static boolean isCallBack(LocalStore.RequestEntry r) { return PatientRequest.CALL_BACK.equals(r.type); }

    private static boolean isWaiting(String status) {
        return PatientRequest.OPEN.equals(status) || LocalStore.REQUEST_SENDING.equals(status)
                || LocalStore.REQUEST_NOT_SENT.equals(status);
    }

    private String typeLabel(String type) {
        if (PatientRequest.URGENT_APPOINTMENT.equals(type)) return getString(R.string.request_urgent);
        if (PatientRequest.CALL_BACK.equals(type)) return getString(R.string.request_call_back);
        return getString(R.string.request_appointment);
    }

    static int statusLabelRes(String status) {
        if (LocalStore.REQUEST_SENDING.equals(status)) return R.string.request_status_sending;
        if (LocalStore.REQUEST_NOT_SENT.equals(status)) return R.string.request_status_not_sent;
        if (PatientRequest.SCHEDULED.equals(status)) return R.string.request_status_scheduled;
        if (PatientRequest.CALLED_BACK.equals(status)) return R.string.request_status_called_back;
        if (PatientRequest.CLOSED.equals(status)) return R.string.request_status_closed;
        return R.string.request_status_open;
    }

    /** "Tue, Nov 24 morning · Wed, Nov 25 afternoon", as the form offered them. */
    private String suggested(@Nullable List<Instant> times) {
        if (times == null || times.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        ZoneId zone = ZoneId.systemDefault();
        for (Instant t : times) {
            ZonedDateTime z = t.atZone(zone);
            if (sb.length() > 0) sb.append(" · ");
            sb.append(Format.dayDate(z.toLocalDate())).append(" ").append(getString(z.getHour() < 12
                    ? R.string.request_morning_lower : R.string.request_afternoon_lower));
        }
        return sb.toString();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
