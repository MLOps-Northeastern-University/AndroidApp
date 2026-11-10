package com.careloop.patient.ui.messages;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.OpenTargets;
import com.careloop.patient.R;
import com.careloop.patient.data.LocalStore;
import com.careloop.patient.databinding.FragmentMessagesBinding;
import com.careloop.patient.databinding.ItemMessageBinding;
import com.careloop.patient.sync.SyncEngine;
import com.careloop.patient.sync.WorkScheduler;
import com.careloop.patient.ui.Format;

import java.util.List;

/**
 * Messages from endpoint 8: reviews, nudges, request and appointment updates, check-in requests. While the screen
 * is open it asks for new messages every few seconds (only messages, not a full sync), since the Backend sends no
 * push and a message from the care portal would otherwise wait for the next sync.
 */
public class MessagesFragment extends Fragment {
    private FragmentMessagesBinding binding;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    private boolean refreshing;
    private final Runnable refresh = this::refresh;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentMessagesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding.messagesRefresh.setOnRefreshListener(() -> {
            WorkScheduler.syncNow(requireContext(), WorkScheduler.REASON_MANUAL, false, false);
            binding.messagesRefresh.setRefreshing(false);
        });
        CareLoopApp.CHANGED.observe(getViewLifecycleOwner(), t -> load());
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
        ticker.postDelayed(refresh, Config.MESSAGES_REFRESH_MS);
    }

    @Override
    public void onPause() {
        super.onPause();
        ticker.removeCallbacks(refresh);
    }

    /** One messages-only fetch, then the next one; a fetch still running is not doubled. */
    private void refresh() {
        if (!isResumed() || refreshing) return;
        refreshing = true;
        Context app = requireContext().getApplicationContext();
        CareLoopApp.net(() -> {
            int outcome = SyncEngine.refreshMessages(app);
            CareLoopApp.main(() -> {
                refreshing = false;
                if (outcome == SyncEngine.ENDED || outcome == SyncEngine.SIGNED_OUT) {
                    CareLoopApp.notifyEnded(app);
                    return;
                }
                if (outcome == SyncEngine.NEW && isResumed()) load();
                if (isResumed()) ticker.postDelayed(refresh, Config.MESSAGES_REFRESH_MS);
            });
        });
    }

    private void load() {
        Context app = requireContext().getApplicationContext();
        CareLoopApp.db(() -> {
            LocalStore store = LocalStore.get(app);
            List<LocalStore.MessageEntry> list = store.messages();
            boolean hadUnread = store.unreadCount() > 0;
            CareLoopApp.main(() -> render(list));
            // Opening the list marks everything as read; the dots show what was new this time.
            if (hadUnread) {
                store.markAllRead();
                CareLoopApp.UNREAD.postValue(0);
            }
        });
    }

    private void render(List<LocalStore.MessageEntry> list) {
        if (binding == null) return;
        binding.messagesList.removeAllViews();
        if (list.isEmpty()) {
            TextView t = new TextView(requireContext());
            t.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
            t.setText(R.string.messages_none);
            t.setPadding(0, 24, 0, 0);
            binding.messagesList.addView(t);
            return;
        }
        for (LocalStore.MessageEntry e : list) {
            ItemMessageBinding b = ItemMessageBinding.inflate(getLayoutInflater(), binding.messagesList, true);
            bind(this, b, e);
        }
    }

    /** Also used by the Today card. */
    public static void bind(Fragment f, ItemMessageBinding b, LocalStore.MessageEntry e) {
        b.msgTitle.setText(e.message.title);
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
        binding = null;
    }
}
