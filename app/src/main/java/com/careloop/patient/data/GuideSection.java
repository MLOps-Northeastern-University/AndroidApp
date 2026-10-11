package com.careloop.patient.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One section of the recovery guide from the care plan. Style is "urgent" or "normal". */
public final class GuideSection {
    public static final String STYLE_URGENT = "urgent";
    public static final String STYLE_NORMAL = "normal";

    public final String title;
    public final String style;
    public final List<String> items;

    public GuideSection(String title, String style, List<String> items) {
        this.title = title;
        this.style = STYLE_URGENT.equals(style) ? STYLE_URGENT : STYLE_NORMAL;
        this.items = Collections.unmodifiableList(items == null ? new ArrayList<String>() : new ArrayList<>(items));
    }

    public boolean isUrgent() { return STYLE_URGENT.equals(style); }
}
