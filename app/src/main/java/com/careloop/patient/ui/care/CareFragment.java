package com.careloop.patient.ui.care;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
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
import com.google.android.material.snackbar.Snackbar;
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
        binding.requestNew.setOnClickListener(v -> chooseRequest());
        binding.labsOpen.setOnClickListener(v -> NavHostFragment.findNavController(this).navigate(R.id.labsFragment));
        vm.state().observe(getViewLifecycleOwner(), this::render);
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> vm.load());
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void chooseRequest() {
        String[] labels = {getString(R.string.request_appointment), getString(R.string.request_urgent),
                getString(R.string.request_call_back)};
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.request_type)
                .setItems(labels, (d, which) -> {
                    if (which == 1) {
                        // The urgent form always starts with the 911 screen.
                        NavHostFragment.findNavController(this).navigate(R.id.emergencyFragment);
                    } else {
                        NavHostFragment.findNavController(this).navigate(R.id.requestFormFragment, RequestFormFragment.args(
                                which == 0 ? PatientRequest.APPOINTMENT : PatientRequest.CALL_BACK));
                    }
                })
                .show();
    }

    private void render(CareViewModel.State s) {
        if (binding == null || s == null) return;
        CarePlan plan = s.plan;
        binding.teamDoctor.setText(plan.careTeam.doctor);
        binding.teamHospital.setText(plan.careTeam.hospital);
        binding.teamPhone.setText(plan.careTeam.clinicPhone);
        binding.teamHours.setText(plan.careTeam.hours == null ? null : getString(R.string.care_hours, plan.careTeam.hours));
        binding.teamCall.setOnClickListener(v -> Links.dial(this, plan.careTeam.dialNumber()));

        LayoutInflater inflater = getLayoutInflater();
        binding.appointmentsList.removeAllViews();
        if (s.upcoming.isEmpty()) binding.appointmentsList.addView(note(R.string.care_no_appointments));
        for (Appointment a : s.upcoming) {
            ItemAppointmentBinding b = ItemAppointmentBinding.inflate(inflater, binding.appointmentsList, true);
            b.apptWhen.setText(Format.dateTime(a.start));
            String with = a.with == null ? plan.careTeam.doctor : a.with;
            b.apptWhat.setText(getString(a.isVideo() ? R.string.appt_video : R.string.appt_in_person, with));
            String where = a.isVideo() ? null : a.location;
            if ("requested".equals(a.status)) where = where == null ? getString(R.string.appt_requested) : where + " · " + getString(R.string.appt_requested);
            b.apptWhere.setVisibility(where == null ? View.GONE : View.VISIBLE);
            b.apptWhere.setText(where);
            b.apptJoin.setVisibility(a.isVideo() ? View.VISIBLE : View.GONE);
            b.apptJoin.setOnClickListener(v -> {
                Uri u = Uri.parse(a.videoUrl);
                if ("https".equalsIgnoreCase(u.getScheme())) Links.open(this, u);
            });
            b.apptCalendar.setOnClickListener(v -> addToCalendar(a, with));
        }

        binding.requestsList.removeAllViews();
        if (s.requests.isEmpty()) binding.requestsList.addView(note(R.string.care_no_requests));
        for (LocalStore.RequestEntry r : s.requests) {
            ItemRequestBinding b = ItemRequestBinding.inflate(inflater, binding.requestsList, true);
            b.reqType.setText(typeLabel(r.type));
            b.reqStatus.setText(statusLabel(r.status));
            b.reqStatus.setTextColor(MaterialColors.getColor(b.getRoot(), statusColor(r.status)));
            b.reqReason.setVisibility(r.reason == null ? View.GONE : View.VISIBLE);
            b.reqReason.setText(r.reason);
            b.reqNote.setVisibility(r.note == null ? View.GONE : View.VISIBLE);
            b.reqNote.setText(r.note);
            b.reqWhen.setText(r.createdAt == null ? null : getString(R.string.request_sent_on, Format.dateTime(r.createdAt)));
        }
    }

    private void addToCalendar(Appointment a, String with) {
        Intent i = new Intent(Intent.ACTION_INSERT)
                .setData(CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a.start.toEpochMilli())
                .putExtra(CalendarContract.Events.TITLE, getString(R.string.appt_calendar_title, with));
        if (a.end != null) i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, a.end.toEpochMilli());
        if (a.isVideo()) i.putExtra(CalendarContract.Events.DESCRIPTION, a.videoUrl);
        else if (a.location != null) i.putExtra(CalendarContract.Events.EVENT_LOCATION, a.location);
        if (!Links.tryStart(this, i)) {
            Snackbar.make(binding.getRoot(), R.string.appt_no_calendar, Snackbar.LENGTH_SHORT).show();
        }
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
        if (LocalStore.REQUEST_NOT_SENT.equals(status)) return com.google.android.material.R.attr.colorError;
        if (PatientRequest.SCHEDULED.equals(status) || PatientRequest.CALLED_BACK.equals(status)) {
            return com.google.android.material.R.attr.colorPrimary;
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
