package com.careloop.patient.core.reading;

/** Unit conversions done on the phone, so the API always receives the contract's units. */
public final class Units {
    private Units() {}

    /** mg/dL per mmol/L for glucose (molar mass 180.16 g/mol). */
    public static final double MG_DL_PER_MMOL_L = 18.016;
    public static final double LB_PER_KG = 2.20462;

    public static long mmolPerLToMgDl(double mmol) { return Math.round(mmol * MG_DL_PER_MMOL_L); }

    public static double lbToKg(double lb) { return lb / LB_PER_KG; }

    public static double kgToLb(double kg) { return kg * LB_PER_KG; }

    public static double round1(double v) { return Math.round(v * 10.0) / 10.0; }
}
