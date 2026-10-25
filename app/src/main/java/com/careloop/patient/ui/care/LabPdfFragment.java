package com.careloop.patient.ui.care;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.careloop.patient.CareLoopApp;
import com.careloop.patient.Config;
import com.careloop.patient.R;
import com.careloop.patient.databinding.FragmentLabPdfBinding;
import com.careloop.patient.net.ApiException;
import com.careloop.patient.net.ApiProvider;
import com.careloop.patient.net.PatientAuth;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Endpoint 12. The PDF is saved to the app's private cache, drawn in the app, and deleted when the screen
 * closes. CareLoopApp also clears the folder at start, in case the app was killed while it was open.
 */
public class LabPdfFragment extends Fragment {
    private static final String ARG_ID = "lab_id";
    private static final String ARG_NAME = "lab_name";
    private static final int MAX_PAGES = 20;

    public static Bundle args(String labId, String name) {
        Bundle b = new Bundle();
        b.putString(ARG_ID, labId);
        b.putString(ARG_NAME, name);
        return b;
    }

    /** Where lab files live while a report is open. */
    public static File dir(Context ctx) { return new File(ctx.getCacheDir(), "labs"); }

    public static void deleteAll(Context ctx) {
        File[] files = dir(ctx).listFiles();
        if (files != null) for (File f : files) if (!f.delete()) Log.w(Config.TAG, "lab file not deleted");
    }

    private FragmentLabPdfBinding binding;
    private File file;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentLabPdfBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String id = getArguments() == null ? null : getArguments().getString(ARG_ID);
        if (id == null) return;
        Context app = requireContext().getApplicationContext();
        File d = dir(app);
        if (!d.exists() && !d.mkdirs()) Log.w(Config.TAG, "lab folder not created");
        file = new File(d, "lab_" + Math.abs(id.hashCode()) + ".pdf");
        int width = getResources().getDisplayMetrics().widthPixels;
        File target = file;
        CareLoopApp.net(() -> {
            List<Bitmap> pages = new ArrayList<>();
            try {
                String token = PatientAuth.token(app);
                if (token == null) throw new ApiException(401, null, "no token", -1);
                ApiProvider.get(app).downloadLabFile(token, id, target);
                try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
                     PdfRenderer r = new PdfRenderer(fd)) {
                    for (int i = 0; i < Math.min(r.getPageCount(), MAX_PAGES); i++) {
                        try (PdfRenderer.Page p = r.openPage(i)) {
                            int w = width;
                            int h = (int) ((float) w * p.getHeight() / p.getWidth());
                            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                            bm.eraseColor(Color.WHITE);
                            p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                            pages.add(bm);
                        }
                    }
                }
            } catch (ApiException | IOException | SecurityException e) {
                Log.w(Config.TAG, "lab file failed: " + e.getClass().getSimpleName());
                pages.clear();
            } finally {
                if (!target.delete() && target.exists()) Log.w(Config.TAG, "lab file not deleted");
            }
            CareLoopApp.main(() -> show(pages));
        });
    }

    private void show(List<Bitmap> pages) {
        if (binding == null) return;
        if (pages.isEmpty()) {
            binding.pdfStatus.setText(R.string.lab_pdf_failed);
            return;
        }
        binding.pdfStatus.setVisibility(View.GONE);
        for (int i = 0; i < pages.size(); i++) {
            ImageView iv = new ImageView(requireContext());
            iv.setAdjustViewBounds(true);
            iv.setImageBitmap(pages.get(i));
            iv.setContentDescription(getString(R.string.lab_pdf_page, i + 1, pages.size()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 16;
            binding.pdfPages.addView(iv, lp);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (file != null && file.exists() && !file.delete()) Log.w(Config.TAG, "lab file not deleted");
        binding = null;
    }
}
