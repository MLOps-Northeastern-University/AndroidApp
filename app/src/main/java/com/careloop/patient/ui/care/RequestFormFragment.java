package com.careloop.patient.ui.care;

import android.content.Context;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.careloop.patient.CareLoopApp;
import com.careloop.patient.R;
import com.careloop.patient.core.api.PatientRequest;
import com.careloop.patient.databinding.FragmentRequestFormBinding;
import com.careloop.patient.requests.Requests;
import com.careloop.patient.ui.Format;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/** The reason (up to 500 characters) and up to 3 preferred times. Saved to the outbox, then sent. */
public class RequestFormFragment extends Fragment {
    private static final String ARG_TYPE = "type";

    public static Bundle args(String type) {
        Bundle b = new Bundle();
        b.putString(ARG_TYPE, type);
        return b;
    }

    private static final String STATE_TIMES = "times";
    private static final String STATE_DAY = "picking_day";

    private FragmentRequestFormBinding binding;
    private String type;
    private final List<Instant> times = new ArrayList<>();
    private boolean sending;
    private LocalDate pickingDay;   // the day the open time picker is for

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRequestFormBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        type = getArguments() == null ? PatientRequest.APPOINTMENT : getArguments().getString(ARG_TYPE, PatientRequest.APPOINTMENT);
        binding.requestKind.setText(PatientRequest.URGENT_APPOINTMENT.equals(type) ? R.string.request_urgent
                : PatientRequest.CALL_BACK.equals(type) ? R.string.request_call_back : R.string.request_appointment);
        binding.requestAddTime.setOnClickListener(v -> pickDate());
        binding.requestSend.setOnClickListener(v -> send());
        if (savedInstanceState != null) {
            times.clear();
            long[] saved = savedInstanceState.getLongArray(STATE_TIMES);
            if (saved != null) for (long ms : saved) times.add(Instant.ofEpochMilli(ms));
            String day = savedInstanceState.getString(STATE_DAY);
            pickingDay = day == null ? null : LocalDate.parse(day);
        }
        // Pickers that were open survive a rotation, but their listeners do not: attach them again.
        Fragment date = getChildFragmentManager().findFragmentByTag("date");
        if (date instanceof MaterialDatePicker) listenDate(castDate(date));
        Fragment time = getChildFragmentManager().findFragmentByTag("time");
        if (time instanceof MaterialTimePicker && pickingDay != null) listenTime((MaterialTimePicker) time);
        renderTimes();
    }

    @SuppressWarnings("unchecked")
    private static MaterialDatePicker<Long> castDate(Fragment f) { return (MaterialDatePicker<Long>) f; }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        long[] ms = new long[times.size()];
        for (int i = 0; i < ms.length; i++) ms[i] = times.get(i).toEpochMilli();
        out.putLongArray(STATE_TIMES, ms);
        if (pickingDay != null) out.putString(STATE_DAY, pickingDay.toString());
    }

    private void pickDate() {
        if (times.size() >= PatientRequest.MAX_PREFERRED_TIMES) return;
        MaterialDatePicker<Long> d = MaterialDatePicker.Builder.datePicker()
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointForward.now()).build())
                .build();
        listenDate(d);
        d.show(getChildFragmentManager(), "date");
    }

    private void listenDate(MaterialDatePicker<Long> d) {
        d.addOnPositiveButtonClickListener(ms -> pickTime(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()));
    }

    private void pickTime(LocalDate day) {
        if (!isAdded()) return;
        pickingDay = day;
        MaterialTimePicker t = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(requireContext()) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(10)
                .build();
        listenTime(t);
        t.show(getChildFragmentManager(), "time");
    }

    private void listenTime(MaterialTimePicker t) {
        LocalDate day = pickingDay;
        t.addOnPositiveButtonClickListener(v -> {
            Instant at = day.atTime(t.getHour(), t.getMinute()).atZone(ZoneId.systemDefault()).toInstant();
            if (at.isAfter(Instant.now()) && !times.contains(at) && times.size() < PatientRequest.MAX_PREFERRED_TIMES) {
                times.add(at);
                times.sort(Instant::compareTo);
                renderTimes();
            }
        });
    }

    private void renderTimes() {
        if (binding == null) return;
        binding.requestTimes.removeAllViews();
        for (Instant at : times) {
            Chip c = new Chip(requireContext());
            c.setText(Format.dateTime(at));
            c.setCloseIconVisible(true);
            c.setOnCloseIconClickListener(v -> {
                times.remove(at);
                renderTimes();
            });
            binding.requestTimes.addView(c);
        }
        binding.requestAddTime.setEnabled(times.size() < PatientRequest.MAX_PREFERRED_TIMES);
    }

    private void send() {
        if (sending || binding == null) return;
        CharSequence text = binding.requestReason.getText();
        String reason = text == null ? "" : text.toString().trim();
        if (reason.isEmpty()) {
            binding.requestReasonLayout.setError(getString(R.string.request_reason_needed));
            return;
        }
        binding.requestReasonLayout.setError(null);
        sending = true;
        binding.requestSend.setEnabled(false);
        Context app = requireContext().getApplicationContext();
        List<Instant> chosen = new ArrayList<>(times);
        CareLoopApp.io(() -> {
            Requests.create(app, type, reason, chosen);
            CareLoopApp.main(() -> {
                if (binding == null) return;
                Snackbar.make(requireActivity().findViewById(android.R.id.content), R.string.request_saved,
                        Snackbar.LENGTH_LONG).show();
                NavHostFragment.findNavController(this).popBackStack(R.id.careFragment, false);
            });
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
