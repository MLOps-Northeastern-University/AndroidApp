package com.careloop.patient.ui.care;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.core.plan.Appointment;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentCareBinding;
import com.careloop.patient.databinding.ItemAppointmentBinding;
import com.careloop.patient.databinding.ItemRequestBinding;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;
import com.careloop.patient.ui.Links;

/** Care team, appointments, requests, and the way to lab results. */
public class CareFragment extends Fragment {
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
        binding.appointmentAsk.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(R.id.requestFormFragment, RequestFormFragment.args(PatientRequest.APPOINTMENT)));
        binding.requestNew.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(R.id.requestFormFragment, RequestFormFragment.args(PatientRequest.CALL_BACK)));
        binding.labsOpen.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.labsFragment));
        vm.state().observe(getViewLifecycleOwner(), this::render);
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void render(CareViewModel.State s) {
        if (binding == null || s == null) return;
        CarePlan plan = s.plan;
        boolean team = plan.careTeam.isSet();
        binding.teamDoctor.setText(team ? plan.careTeam.doctor : getString(R.string.care_team_not_set));
        binding.teamHospital.setText(plan.careTeam.hospital);
        binding.teamPhone.setText(plan.careTeam.clinicPhone);
        binding.teamHours.setText(plan.careTeam.hours == null ? null : getString(R.string.care_hours, plan.careTeam.hours));
        binding.teamCall.setVisibility(plan.careTeam.dialNumber() == null ? View.GONE : View.VISIBLE);
        binding.teamCall.setOnClickListener(v -> Links.dial(this, plan.careTeam.dialNumber()));

        LayoutInflater inflater = getLayoutInflater();
        java.util.Map<String, String> notes = new java.util.HashMap<>();   // a booking's note, by appointment id
        binding.appointmentsWaiting.removeAllViews();
        binding.requestsList.removeAllViews();
        java.time.Instant recent = java.time.Instant.now().minus(java.time.Duration.ofDays(RECENT_DAYS));
        for (LocalStore.RequestEntry r : s.requests) {
            boolean appointment = !PatientRequest.CALL_BACK.equals(r.type);
            if (appointment && r.appointmentId != null && r.note != null) notes.put(r.appointmentId, r.note);
            if (!appointment) {
                request(inflater, binding.requestsList, r);
            } else if (!PatientRequest.SCHEDULED.equals(r.status)
                    && (isWaiting(r.status) || r.updatedAt == null || r.updatedAt.isAfter(recent))) {
                // Waiting for a booking, or answered without one lately (closed, with the team's note)
                request(inflater, binding.appointmentsWaiting, r);
            }
        }

        binding.appointmentsList.removeAllViews();
        boolean none = s.upcoming.isEmpty() && s.cancelled.isEmpty() && binding.appointmentsWaiting.getChildCount() == 0;
        if (none) binding.appointmentsList.addView(note(R.string.care_no_appointments));
        for (Appointment a : s.upcoming) {
            ItemAppointmentBinding b = ItemAppointmentBinding.inflate(inflater, binding.appointmentsList, true);
            AppointmentRows.bind(this, b, a, plan.careTeam.doctor);
            String note = notes.get(a.id);
            b.apptNote.setVisibility(note == null ? View.GONE : View.VISIBLE);
            b.apptNote.setText(note == null ? null : getString(R.string.appt_team_note, note));
        }
        for (Appointment a : s.cancelled) {
            ItemAppointmentBinding b = ItemAppointmentBinding.inflate(inflater, binding.appointmentsList, true);
            AppointmentRows.bind(this, b, a, plan.careTeam.doctor);
            b.apptNote.setVisibility(View.VISIBLE);
            b.apptNote.setText(R.string.appt_cancelled);
            b.apptNote.setTextColor(MaterialColors.getColor(b.getRoot(), androidx.appcompat.R.attr.colorError));
            b.apptActions.setVisibility(View.GONE);
            b.apptWhen.setAlpha(0.6f);
            b.apptWhat.setAlpha(0.6f);
        }
        if (binding.requestsList.getChildCount() == 0) binding.requestsList.addView(note(R.string.care_no_call_backs));
    }

    /** Answered without a booking this many days ago, a request still shows, with the care team's note. */
    private static final int RECENT_DAYS = 14;

    private static boolean isWaiting(String status) {
        return PatientRequest.OPEN.equals(status) || LocalStore.REQUEST_SENDING.equals(status)
                || LocalStore.REQUEST_NOT_SENT.equals(status);
    }

    private void request(LayoutInflater inflater, android.view.ViewGroup into, LocalStore.RequestEntry r) {
        ItemRequestBinding b = ItemRequestBinding.inflate(inflater, into, true);
        boolean appointment = !PatientRequest.CALL_BACK.equals(r.type);
        b.reqType.setText(typeLabel(r.type));
        b.reqStatus.setText(appointment && PatientRequest.OPEN.equals(r.status)
                ? getString(R.string.request_status_waiting_booking) : statusLabel(r.status));
        b.reqStatus.setTextColor(MaterialColors.getColor(b.getRoot(), statusColor(r.status)));
        b.reqReason.setVisibility(r.reason == null ? View.GONE : View.VISIBLE);
        b.reqReason.setText(r.reason);
        String suggested = suggested(r.preferredTimes);
        b.reqTimes.setVisibility(suggested == null ? View.GONE : View.VISIBLE);
        b.reqTimes.setText(suggested == null ? null : getString(appointment ? R.string.request_you_suggested
                : R.string.request_call_when, suggested));
        b.reqNote.setVisibility(r.note == null ? View.GONE : View.VISIBLE);
        b.reqNote.setText(r.note == null ? null : getString(R.string.appt_team_note, r.note));
        b.reqWhen.setText(r.createdAt == null ? null : getString(R.string.request_sent_on, Format.dateTime(r.createdAt)));
    }

    /** "Tue, Nov 24 morning · Wed, Nov 25 afternoon", as the form offered them. */
    private String suggested(java.util.List<java.time.Instant> times) {
        if (times == null || times.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        for (java.time.Instant t : times) {
            java.time.ZonedDateTime z = t.atZone(zone);
            if (sb.length() > 0) sb.append(" · ");
            sb.append(Format.dayDate(z.toLocalDate())).append(" ").append(getString(z.getHour() < 12
                    ? R.string.request_morning_lower : R.string.request_afternoon_lower));
        }
        return sb.toString();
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

    private String statusLabel(String status) { return getString(statusLabelRes(status)); }

    private static int statusColor(String status) {
        if (LocalStore.REQUEST_NOT_SENT.equals(status)) return androidx.appcompat.R.attr.colorError;
        if (PatientRequest.SCHEDULED.equals(status) || PatientRequest.CALLED_BACK.equals(status)) {
            return androidx.appcompat.R.attr.colorPrimary;
        }
        return com.google.android.material.R.attr.colorOnSurfaceVariant;
    }

    private TextView note(int res) {
        TextView t = new TextView(requireContext());
        t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        t.setText(res);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        t.setPadding(0, pad, 0, pad);
        return t;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
