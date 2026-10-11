package com.careloop.patient.ui.care;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.careloop.patient.databinding.ItemDoseRowBinding;
import com.careloop.patient.databinding.ItemSlotHeaderBinding;

/** Today's doses: a header per slot followed by one checkbox row per medicine. */
public class DoseRowAdapter extends ListAdapter<DoseRowAdapter.Row, RecyclerView.ViewHolder> {

    public interface Listener {
        void onToggle(String slot, int medIndex, String medName, boolean taken);
        void onMarkAll(String slot);
    }

    public static final int TYPE_HEADER = 0;
    public static final int TYPE_DOSE = 1;

    public static final class Row {
        public final int type;
        public final String slot;
        public final int medIndex;
        public final String medName;
        public final String text;
        public final boolean taken;     // dose: taken; header: whole slot taken
        public final String timeText;

        private Row(int type, String slot, int medIndex, String medName, String text, boolean taken, String timeText) {
            this.type = type;
            this.slot = slot;
            this.medIndex = medIndex;
            this.medName = medName;
            this.text = text;
            this.taken = taken;
            this.timeText = timeText;
        }

        public static Row header(String slot, String text, boolean allTaken) {
            return new Row(TYPE_HEADER, slot, -1, null, text, allTaken, "");
        }

        public static Row dose(String slot, int medIndex, String medName, String text, boolean taken, String timeText) {
            return new Row(TYPE_DOSE, slot, medIndex, medName, text, taken, timeText);
        }

        String key() { return type + "|" + slot + "|" + medIndex; }

        boolean sameContent(Row o) {
            return text.equals(o.text) && taken == o.taken && timeText.equals(o.timeText);
        }
    }

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) { return a.key().equals(b.key()); }
        @Override public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) { return a.sameContent(b); }
    };

    private final Listener listener;

    public DoseRowAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    @Override
    public int getItemViewType(int position) { return getItem(position).type; }

    static final class HeaderHolder extends RecyclerView.ViewHolder {
        final ItemSlotHeaderBinding b;
        HeaderHolder(ItemSlotHeaderBinding b) { super(b.getRoot()); this.b = b; }
    }

    static final class DoseHolder extends RecyclerView.ViewHolder {
        final ItemDoseRowBinding b;
        DoseHolder(ItemDoseRowBinding b) { super(b.getRoot()); this.b = b; }
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) return new HeaderHolder(ItemSlotHeaderBinding.inflate(inf, parent, false));
        return new DoseHolder(ItemDoseRowBinding.inflate(inf, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row r = getItem(position);
        if (holder instanceof HeaderHolder) {
            ItemSlotHeaderBinding b = ((HeaderHolder) holder).b;
            b.slotName.setText(r.text);
            b.slotAll.setVisibility(r.taken ? View.GONE : View.VISIBLE);
            b.slotAll.setOnClickListener(v -> listener.onMarkAll(r.slot));
        } else {
            ItemDoseRowBinding b = ((DoseHolder) holder).b;
            b.doseCheck.setOnCheckedChangeListener(null);
            b.doseCheck.setText(r.text);
            b.doseCheck.setChecked(r.taken);
            b.doseCheck.setOnCheckedChangeListener((btn, checked) -> listener.onToggle(r.slot, r.medIndex, r.medName, checked));
            b.doseTime.setText(r.timeText);
            b.doseTime.setVisibility(r.timeText.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }
}
