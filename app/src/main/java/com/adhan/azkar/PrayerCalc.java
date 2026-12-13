package com.adhan.azkar;

import java.util.Calendar;
import java.util.TimeZone;

/** Astronomical prayer-time calculation (PrayTimes algorithm). Returns epoch millis. */
public final class PrayerCalc {

    public static final String[] METHOD_IDS = {"egypt", "makkah", "mwl", "karachi", "isna", "dubai", "kuwait", "qatar"};
    public static final String[] METHOD_NAMES = {
            "الهيئة المصرية العامة للمساحة",
            "أم القرى - مكة المكرمة",
            "رابطة العالم الإسلامي",
            "جامعة العلوم الإسلامية - كراتشي",
            "أمريكا الشمالية (ISNA)",
            "دبي",
            "الكويت",
            "قطر"
    };
    private static final double[] FAJR = {19.5, 18.5, 18, 18, 15, 18.2, 18, 18};
    /** 0 means Isha = Maghrib + 90 minutes. */
    private static final double[] ISHA = {17.5, 0, 17, 18, 15, 18.2, 17.5, 0};

    public static int methodIndex(String id) {
        for (int i = 0; i < METHOD_IDS.length; i++) if (METHOD_IDS[i].equals(id)) return i;
        return 0;
    }

    private double jd, lat;

    private static double rad(double d) { return d * Math.PI / 180; }
    private static double deg(double r) { return r * 180 / Math.PI; }
    private static double sin(double d) { return Math.sin(rad(d)); }
    private static double cos(double d) { return Math.cos(rad(d)); }
    private static double tan(double d) { return Math.tan(rad(d)); }
    private static double asin(double x) { return deg(Math.asin(x)); }
    private static double acos(double x) { return deg(Math.acos(x)); }
    private static double atan2(double y, double x) { return deg(Math.atan2(y, x)); }
    private static double acot(double x) { return deg(Math.atan(1 / x)); }
    private static double fix(double a, double b) { a = a - b * Math.floor(a / b); return a < 0 ? a + b : a; }

    private static double julian(int y, int m, int d) {
        if (m <= 2) { y -= 1; m += 12; }
        double A = Math.floor(y / 100.0);
        double B = 2 - A + Math.floor(A / 4);
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + B - 1524.5;
    }

    /** @return {declination, equation of time} */
    private static double[] sunPos(double jd) {
        double D = jd - 2451545.0;
        double g = fix(357.529 + 0.98560028 * D, 360);
        double q = fix(280.459 + 0.98564736 * D, 360);
        double L = fix(q + 1.915 * sin(g) + 0.020 * sin(2 * g), 360);
        double e = 23.439 - 0.00000036 * D;
        double ra = atan2(cos(e) * sin(L), cos(L)) / 15;
        double eqt = q / 15 - fix(ra, 24);
        double decl = asin(sin(e) * sin(L));
        return new double[]{decl, eqt};
    }

    private double midDay(double t) {
        return fix(12 - sunPos(jd + t)[1], 24);
    }

    private double angleTime(double angle, double t, boolean ccw) {
        double decl = sunPos(jd + t)[0];
        double noon = midDay(t);
        double x = (-sin(angle) - sin(decl) * sin(lat)) / (cos(decl) * cos(lat));
        x = Math.max(-1, Math.min(1, x));
        double T = acos(x) / 15;
        return noon + (ccw ? -T : T);
    }

    private double asrTime(double factor, double t) {
        double decl = sunPos(jd + t)[0];
        double angle = -acot(factor + tan(Math.abs(lat - decl)));
        return angleTime(angle, t, false);
    }

    /**
     * @param month 1-12
     * @param offsets minutes added to each of the 6 times (may be null)
     * @return epoch ms for {fajr, sunrise, dhuhr, asr, maghrib, isha}
     */
    public static long[] compute(int year, int month, int day, double lat, double lng,
                                 String methodId, boolean hanafi, int[] offsets) {
        int mi = methodIndex(methodId);
        PrayerCalc c = new PrayerCalc();
        c.lat = lat;
        c.jd = julian(year, month, day) - lng / (15 * 24.0);
        double[] h = {5, 6, 12, 13, 18, 18};
        for (int it = 0; it < 2; it++) {
            double[] p = new double[6];
            for (int i = 0; i < 6; i++) p[i] = h[i] / 24;
            double fajr = c.angleTime(FAJR[mi], p[0], true);
            double rise = c.angleTime(0.833, p[1], true);
            double dhuhr = c.midDay(p[2]);
            double asr = c.asrTime(hanafi ? 2 : 1, p[3]);
            double maghrib = c.angleTime(0.833, p[4], false);
            double isha = ISHA[mi] > 0 ? c.angleTime(ISHA[mi], p[5], false) : maghrib + 1.5;
            h = new double[]{fajr, rise, dhuhr, asr, maghrib, isha};
        }
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(year, month - 1, day, 0, 0, 0);
        long base = u.getTimeInMillis();
        long[] out = new long[6];
        for (int i = 0; i < 6; i++) {
            double utcHours = h[i] - lng / 15.0;
            long ms = base + Math.round(utcHours * 3600000.0);
            ms = Math.round(ms / 60000.0) * 60000L;
            if (offsets != null && i < offsets.length) ms += offsets[i] * 60000L;
            out[i] = ms;
        }
        return out;
    }

    /** Qibla bearing in degrees from true north. */
    public static double qibla(double lat, double lng) {
        double kLat = 21.4225, kLng = 39.8262;
        double y = Math.sin(rad(kLng - lng));
        double x = Math.cos(rad(lat)) * Math.tan(rad(kLat)) - Math.sin(rad(lat)) * Math.cos(rad(kLng - lng));
        return fix(deg(Math.atan2(y, x)), 360);
    }
}
