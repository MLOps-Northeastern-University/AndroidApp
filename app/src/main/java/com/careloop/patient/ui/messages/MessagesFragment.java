package com.careloop.patient.ui.messages;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.OpenTargets;
import com.careloop.patient.R;
import com.careloop.patient.core.api.Message;
import com.careloop.patient.core.plan.CarePlan;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentMessagesBinding;
import com.careloop.patient.databinding.ItemChatBubbleBinding;
import com.careloop.patient.databinding.ItemChatUpdateBinding;
import com.careloop.patient.databinding.ItemMessageBinding;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.ui.Format;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * The conversation with the care team, newest at the bottom: their notes and the patient's replies as bubbles,
 * updates (appointments, labs, answered requests, a check-in asked for) as cards with their button, and a text box.
 * While the screen is open it sends what the patient wrote and asks for new messages every few seconds, since the
 * Backend sends no push. A message waits in the outbox when offline and goes with the next sync.
 */
public class MessagesFragment extends Fragment {
    /** Two bubbles from the same side this close together read as one turn: one name, tighter spacing. */
    private static final Duration SAME_TURN = Duration.ofMinutes(5);

    private FragmentMessagesBinding binding;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private boolean refreshing;
    private final Runnable refresh = this::refresh;
    private int shownCount = -1;   // messages on screen, to scroll down when one is added

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentMessagesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.messagesRefresh.setOnRefreshListener(() -> {
            refresh();
            binding.messagesRefresh.setRefreshing(false);
        });
        binding.messagesInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String t = s.toString().trim();
                binding.messagesSend.setEnabled(!t.isEmpty() && t.length() <= Message.MAX_BODY);
                // The count only near the limit: a short note should not feel like a form.
                binding.messagesInputLayout.setCounterEnabled(s.length() > Message.MAX_BODY - 100);
            }
        });
        binding.messagesSend.setOnClickListener(v -> send());
        binding.messagesGetHelp.setOnClickListener(v -> {
            if (getChildFragmentManager().findFragmentByTag(GetHelpSheet.TAG) == null) {
                new GetHelpSheet().show(getChildFragmentManager(), GetHelpSheet.TAG);
            }
        });
        binding.messagesNote.setOnClickListener(v -> binding.messagesGetHelp.performClick());
        // The keyboard covers the newest messages: keep them in view as it opens.
        binding.messagesScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b < ob) scrollDown(false);
        });
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> load());
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
        refresh();
    }

    @Override
    public void onPause() {
        super.onPause();
        ticker.removeCallbacks(refresh);
    }

    private void send() {
        if (binding == null || binding.messagesInput.getText() == null) return;
        String text = binding.messagesInput.getText().toString().trim();
        if (text.isEmpty() || text.length() > Message.MAX_BODY) return;
        binding.messagesInput.setText(null);
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            try {
                LocalStore.get(app).writeMessage(text);
            } catch (JSONException e) {
                return;
            }
            CareLoopApp.main(() -> {
                load();
                refresh();   // send it now, not at the next tick
            });
        });
    }

    /** Sends what is waiting, fetches new messages, then the next tick. A run still going is not doubled. */
    private void refresh() {
        if (!isResumed() || refreshing) return;
        refreshing = true;
        ticker.removeCallbacks(refresh);
        Context app = requireContext().getApplicationContext();
        CareLoopApp.net(() -> {
            int outcome = SyncEngine.sendAndRefreshMessages(app);
            CareLoopApp.main(() -> {
                refreshing = false;
                if (outcome == SyncEngine.ENDED || outcome == SyncEngine.SIGNED_OUT) {
                    CareLoopApp.notifyEnded(app);
                    return;
                }
                if (isResumed()) {
                    load();
                    ticker.postDelayed(refresh, Config.MESSAGES_REFRESH_MS);
                }
            });
        });
    }

    private void load() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            List<LocalStore.MessageEntry> list = store.messages();
            CarePlan plan = store.carePlan();
            boolean hadUnread = store.unreadCount() > 0;
            CareLoopApp.main(() -> render(list, plan));
            if (hadUnread) {   // opening the conversation reads it
                store.markAllRead();
                CareLoopApp.UNREAD.postValue(0);
            }
        });
    }

    private void render(List<LocalStore.MessageEntry> list, @Nullable CarePlan plan) {
        if (binding == null) return;
        String doctor = plan == null ? null : plan.careTeam.doctor;
        binding.messagesSubtitle.setText(doctor == null || doctor.trim().isEmpty()
                ? getString(R.string.messages_subtitle) : getString(R.string.messages_subtitle_doctor, doctor));
        LinearLayout box = binding.messagesList;
        box.removeAllViews();
        if (list.isEmpty()) {
            TextView t = new TextView(requireContext());
            t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            t.setTextColor(MaterialColors.getColor(box, com.google.android.material.R.attr.colorOnSurfaceVariant));
            t.setGravity(Gravity.CENTER);
            t.setText(R.string.messages_none);
            int pad = (int) (24 * getResources().getDisplayMetrics().density);
            t.setPadding(pad, pad, pad, pad);
            box.addView(t);
        }
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = null;
        LocalStore.MessageEntry prev = null;
        for (LocalStore.MessageEntry e : list) {
            LocalDate d = e.message.createdAt == null ? null : e.message.createdAt.atZone(zone).toLocalDate();
            if (d != null && !d.equals(day)) {
                box.addView(dayLabel(d));
                day = d;
                prev = null;
            }
            if (e.message.isChat()) bubble(box, e, sameTurn(prev, e));
            else update(box, e);
            prev = e;
        }
        boolean grew = list.size() > shownCount;
        scrollDown(shownCount < 0 || grew);
        shownCount = list.size();
    }

    private static boolean sameTurn(@Nullable LocalStore.MessageEntry a, LocalStore.MessageEntry b) {
        if (a == null || !a.message.isChat() || a.message.fromPatient() != b.message.fromPatient()) return false;
        if (a.message.createdAt == null || b.message.createdAt == null) return false;
        if (!b.message.fromPatient() && !java.util.Objects.equals(a.message.author(), b.message.author())) return false;
        return Duration.between(a.message.createdAt, b.message.createdAt).compareTo(SAME_TURN) < 0;
    }

    private View dayLabel(LocalDate d) {
        TextView t = new TextView(requireContext());
        LocalDate today = LocalDate.now();
        t.setText(d.equals(today) ? getString(R.string.messages_day_today)
                : d.equals(today.minusDays(1)) ? getString(R.string.messages_day_yesterday) : Format.dayDate(d));
        t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
        t.setTextColor(MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorOnSurfaceVariant));
        float dp = getResources().getDisplayMetrics().density;
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(12 * dp);
        g.setColor(MaterialColors.getColor(binding.getRoot(), com.google.android.material.R.attr.colorSurfaceContainerHigh));
        t.setBackground(g);
        t.setPadding((int) (12 * dp), (int) (4 * dp), (int) (12 * dp), (int) (4 * dp));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = (int) (16 * dp);
        lp.bottomMargin = (int) (4 * dp);
        t.setLayoutParams(lp);
        return t;
    }

    /** A note as a bubble: theirs on the left with who wrote it, the patient's on the right with how it went. */
    private void bubble(LinearLayout box, LocalStore.MessageEntry e, boolean sameTurn) {
        ItemChatBubbleBinding b = ItemChatBubbleBinding.inflate(getLayoutInflater(), box, true);
        Message m = e.message;
        boolean mine = m.fromPatient();
        float dp = getResources().getDisplayMetrics().density;
        b.chatRow.setGravity(mine ? Gravity.END : Gravity.START);
        b.chatRow.setPadding(0, (int) ((sameTurn ? 2 : 8) * dp), 0, 0);
        b.chatText.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.78f));
        b.chatText.setText(m.body);

        View root = binding.getRoot();
        int fill = MaterialColors.getColor(root, mine ? com.google.android.material.R.attr.colorPrimaryContainer
                : com.google.android.material.R.attr.colorSurfaceContainerHigh);
        int ink = MaterialColors.getColor(root, mine ? com.google.android.material.R.attr.colorOnPrimaryContainer
                : com.google.android.material.R.attr.colorOnSurface);
        float big = 20 * dp, tail = sameTurn ? 20 * dp : 6 * dp;
        GradientDrawable g = new GradientDrawable();
        // The corner next to the speaker is sharper on the first bubble of a turn, like a speech bubble.
        g.setCornerRadii(mine ? new float[] {big, big, tail, tail, big, big, big, big}
                : new float[] {tail, tail, big, big, big, big, big, big});
        g.setColor(fill);
        if (e.notSent) g.setStroke((int) (1.5f * dp), MaterialColors.getColor(root, androidx.appcompat.R.attr.colorError));
        b.chatText.setBackground(g);
        b.chatText.setTextColor(ink);
        b.chatText.setLinkTextColor(ink);

        String who = mine ? getString(R.string.messages_you) : m.author() != null ? m.author() : getString(R.string.messages_care_team);
        b.chatName.setText(who);
        b.chatName.setVisibility(mine || sameTurn ? View.GONE : View.VISIBLE);

        String when = m.createdAt == null ? "" : Format.time(m.createdAt.atZone(ZoneId.systemDefault()).toLocalTime());
        String meta = !mine ? when
                : e.notSent ? getString(R.string.messages_not_sent)
                : e.sending ? getString(R.string.messages_sending)
                : getString(R.string.messages_sent, when);
        b.chatMeta.setText(meta);
        b.chatMeta.setTextColor(MaterialColors.getColor(root, e.notSent ? androidx.appcompat.R.attr.colorError
                : com.google.android.material.R.attr.colorOnSurfaceVariant));
        b.getRoot().setContentDescription(getString(R.string.messages_said, who, m.body, meta));
        if (e.notSent) b.getRoot().setOnClickListener(v -> notSent(m));
    }

    /** A message the server refused (rare: too long, or empty): send it again, or take it back. */
    private void notSent(Message m) {
        Context app = requireContext().getApplicationContext();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.messages_not_sent_title)
                .setMessage(m.body)
                .setPositiveButton(R.string.messages_try_again, (d, w) -> CareLoopApp.db(() -> {
                    try {
                        LocalStore.get(app).sendAgain(m.clientId);
                    } catch (JSONException ignored) {
                        return;
                    }
                    CareLoopApp.main(this::refresh);
                }))
                .setNegativeButton(R.string.messages_delete, (d, w) -> CareLoopApp.db(() -> {
                    LocalStore.get(app).deleteUnsent(m.clientId);
                    CareLoopApp.main(this::load);
                }))
                .setNeutralButton(android.R.string.cancel, null)
                .show();
    }

    /** An update as a card, with its button (Check in now, See your labs) when it has one. */
    private void update(LinearLayout box, LocalStore.MessageEntry e) {
        ItemChatUpdateBinding b = ItemChatUpdateBinding.inflate(getLayoutInflater(), box, true);
        Message m = e.message;
        b.updateKind.setText(kind(m.type));
        b.updateTitle.setText(m.title);
        b.updateBody.setText(m.body);
        b.updateBody.setVisibility(m.body.isEmpty() ? View.GONE : View.VISIBLE);
        b.updateWhen.setText(m.createdAt == null ? null : Format.time(m.createdAt.atZone(ZoneId.systemDefault()).toLocalTime()));
        boolean action = m.open != null;
        b.updateOpen.setVisibility(action ? View.VISIBLE : View.GONE);
        if (action) {
            b.updateOpen.setText(Config.OPEN_CHECKIN.equals(m.open) ? R.string.messages_check_in_now : R.string.messages_open);
            b.updateOpen.setOnClickListener(v ->
                    OpenTargets.open(NavHostFragment.findNavController(this), m.open, new Intent()));
        }
    }

    private String kind(String type) {
        if (Message.APPOINTMENT.equals(type)) return getString(R.string.messages_kind_appointment);
        if (Message.LAB_RESULT.equals(type)) return getString(R.string.messages_kind_lab);
        if (Message.REQUEST_UPDATE.equals(type)) return getString(R.string.messages_kind_request);
        if (Message.CHECKIN_REQUEST.equals(type)) return getString(R.string.messages_kind_checkin);
        if (Message.NUDGE.equals(type)) return getString(R.string.messages_kind_nudge);
        return getString(R.string.messages_kind_review);
    }

    private void scrollDown(boolean smooth) {
        if (binding == null) return;
        binding.messagesScroll.post(() -> {
            if (binding == null) return;
            int bottom = binding.messagesList.getHeight();
            if (smooth) binding.messagesScroll.smoothScrollTo(0, bottom);
            else binding.messagesScroll.scrollTo(0, bottom);
        });
    }

    /** One message as a card, for the Today screen. */
    public static void bind(Fragment f, ItemMessageBinding b, LocalStore.MessageEntry e) {
        b.msgTitle.setText(e.message.author() != null
                ? f.getString(R.string.messages_from, e.message.author()) : e.message.title);
        b.msgBody.setText(e.message.body);
        b.msgUnread.setVisibility(e.read ? View.GONE : View.VISIBLE);
        b.msgWhen.setText(e.message.createdAt == null ? null : Format.dateTime(e.message.createdAt));
        boolean action = e.message.open != null;
        b.msgOpen.setVisibility(action ? View.VISIBLE : View.GONE);
        if (action) {
            b.msgOpen.setOnClickListener(v ->
                    OpenTargets.open(NavHostFragment.findNavController(f), e.message.open, new Intent()));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        ticker.removeCallbacks(refresh);
        binding = null;
        shownCount = -1;
    }
}
