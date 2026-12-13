package com.adhan.azkar;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

public final class Prefs {
    public static final String[] NAMES = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getSharedPreferences("adhan", Context.MODE_PRIVATE);
    }

    public double lat() { return Double.parseDouble(sp.getString("lat", "30.0444")); }
    public double lng() { return Double.parseDouble(sp.getString("lng", "31.2357")); }
    public String city() { return sp.getString("city", "القاهرة"); }
    public boolean locationChosen() { return sp.getBoolean("locSet", false); }

    public void setLocation(String city, double lat, double lng) {
        sp.edit().putString("city", city).putString("lat", String.valueOf(lat))
                .putString("lng", String.valueOf(lng)).putBoolean("locSet", true).apply();
    }

    public String method() { return sp.getString("method", "egypt"); }
    public void setMethod(String m) { sp.edit().putString("method", m).apply(); }

    public boolean hanafi() { return sp.getBoolean("hanafi", false); }
    public void setHanafi(boolean b) { sp.edit().putBoolean("hanafi", b).apply(); }

    /** Adhan enabled for prayer index (sunrise = reminder, off by default). */
    public boolean enabled(int i) { return sp.getBoolean("en" + i, i != 1); }
    public void setEnabled(int i, boolean b) { sp.edit().putBoolean("en" + i, b).apply(); }

    public int offset(int i) { return sp.getInt("off" + i, 0); }
    public void setOffset(int i, int m) { sp.edit().putInt("off" + i, m).apply(); }

    public int[] offsets() {
        int[] o = new int[6];
        for (int i = 0; i < 6; i++) o[i] = offset(i);
        return o;
    }

    public String soundUri() { return sp.getString("soundUri", null); }
    public String soundName() { return sp.getString("soundName", null); }
    public void setSound(String uri, String name) {
        sp.edit().putString("soundUri", uri).putString("soundName", name).apply();
    }

    public long[] timesFor(int y, int m1, int d) {
        return PrayerCalc.compute(y, m1, d, lat(), lng(), method(), hanafi(), offsets());
    }

    public long[] timesFor(Calendar c) {
        return timesFor(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }
}
