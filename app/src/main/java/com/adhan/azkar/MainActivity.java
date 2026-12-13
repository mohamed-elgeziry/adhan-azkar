package com.adhan.azkar;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_LOC = 1, REQ_NOTIF = 2, REQ_SOUND = 3;

    private WebView web;
    private Prefs prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LocationManager lm;
    private LocationListener listener;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        AdhanService.channels(this);
        getWindow().setStatusBarColor(Color.parseColor("#0B2B26"));
        getWindow().setNavigationBarColor(Color.parseColor("#0B2B26"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0B2B26"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (u.startsWith("http")) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) { }
                    return true;
                }
                return false;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");

        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
        AlarmScheduler.scheduleNext(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AlarmScheduler.scheduleNext(this);
        if (web != null) web.evaluateJavascript("window.onResumeApp&&onResumeApp()", null);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.goBack?goBack():false", v -> {
            if (!"true".equals(v)) finish();
        });
    }

    private void emit(String ev, String json) {
        runOnUiThread(() -> web.evaluateJavascript(
                "window.onNative&&onNative(" + JSONObject.quote(ev) + "," + json + ")", null));
    }

    private void reschedule() {
        AlarmScheduler.scheduleNext(this);
    }

    // ---------------- location ----------------

    private void startLocate() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            return;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        Location best = null;
        try {
            for (String pr : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pr);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException ignored) { }
        if (best != null && System.currentTimeMillis() - best.getTime() < 30 * 60 * 1000L) {
            gotLocation(best);
            return;
        }
        String provider = null;
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) provider = LocationManager.NETWORK_PROVIDER;
        else if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) provider = LocationManager.GPS_PROVIDER;
        if (provider == null) {
            if (best != null) gotLocation(best);
            else locError("خدمة الموقع مقفولة. شغّل الـ GPS من إعدادات الهاتف أو اختر مدينتك من القائمة.");
            return;
        }
        final Location fallback = best;
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location l) { stopListening(); gotLocation(l); }
            @Override public void onStatusChanged(String p, int s, Bundle e) { }
            @Override public void onProviderEnabled(String p) { }
            @Override public void onProviderDisabled(String p) { }
        };
        try {
            lm.requestLocationUpdates(provider, 0, 0, listener, Looper.getMainLooper());
        } catch (SecurityException e) {
            locError("لم يتم السماح بالوصول للموقع.");
            return;
        }
        handler.postDelayed(() -> {
            if (listener != null) {
                stopListening();
                if (fallback != null) gotLocation(fallback);
                else locError("تعذر تحديد الموقع الآن. اختر مدينتك من القائمة أو حاول مرة أخرى في مكان مفتوح.");
            }
        }, 25000);
    }

    private void stopListening() {
        if (listener != null && lm != null) lm.removeUpdates(listener);
        listener = null;
    }

    private void locError(String msg) {
        emit("locError", JSONObject.quote(msg));
    }

    private void gotLocation(Location l) {
        final double lat = l.getLatitude(), lng = l.getLongitude();
        new Thread(() -> {
            String name = "موقعي الحالي";
            try {
                if (Geocoder.isPresent()) {
                    @SuppressWarnings("deprecation")
                    List<Address> a = new Geocoder(this, new Locale("ar")).getFromLocation(lat, lng, 1);
                    if (a != null && !a.isEmpty()) {
                        Address ad = a.get(0);
                        String n = ad.getLocality() != null ? ad.getLocality()
                                : ad.getSubAdminArea() != null ? ad.getSubAdminArea() : ad.getAdminArea();
                        if (n != null) name = n;
                    }
                }
            } catch (Exception ignored) { }
            prefs.setLocation(name, lat, lng);
            reschedule();
            emit("location", JSONObject.quote(name));
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_LOC) {
            boolean ok = false;
            for (int r : res) if (r == PackageManager.PERMISSION_GRANTED) ok = true;
            if (ok) startLocate();
            else locError("لم يتم السماح بالوصول للموقع. اختر مدينتك من القائمة.");
        }
        if (code == REQ_NOTIF) emit("state", "null");
    }

    // ---------------- sound picker ----------------

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_SOUND || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
        String name = "ملف صوتي";
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) { }
        prefs.setSound(uri.toString(), name);
        emit("state", "null");
    }

    // ---------------- JS bridge ----------------

    private class Bridge {
        @JavascriptInterface
        public String state() {
            try {
                JSONObject o = new JSONObject();
                o.put("city", prefs.city());
                o.put("lat", prefs.lat());
                o.put("lng", prefs.lng());
                o.put("locSet", prefs.locationChosen());
                o.put("method", prefs.method());
                o.put("hanafi", prefs.hanafi());
                JSONArray en = new JSONArray(), off = new JSONArray();
                for (int i = 0; i < 6; i++) { en.put(prefs.enabled(i)); off.put(prefs.offset(i)); }
                o.put("enabled", en);
                o.put("offsets", off);
                o.put("soundName", prefs.soundName() == null ? JSONObject.NULL : prefs.soundName());
                JSONArray ms = new JSONArray();
                for (int i = 0; i < PrayerCalc.METHOD_IDS.length; i++) {
                    ms.put(new JSONObject().put("id", PrayerCalc.METHOD_IDS[i]).put("name", PrayerCalc.METHOD_NAMES[i]));
                }
                o.put("methods", ms);
                o.put("qibla", PrayerCalc.qibla(prefs.lat(), prefs.lng()));
                o.put("exactOk", AlarmScheduler.canExact(MainActivity.this));
                o.put("notifOk", getSystemService(NotificationManager.class).areNotificationsEnabled());
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                o.put("batteryOk", pm.isIgnoringBatteryOptimizations(getPackageName()));
                return o.toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public String times(int y, int m, int d) {
            JSONArray a = new JSONArray();
            for (long t : prefs.timesFor(y, m, d)) a.put(t);
            return a.toString();
        }

        @JavascriptInterface public void setCity(String name, double lat, double lng) { prefs.setLocation(name, lat, lng); reschedule(); }
        @JavascriptInterface public void locate() { runOnUiThread(MainActivity.this::startLocate); }
        @JavascriptInterface public void setMethod(String id) { prefs.setMethod(id); reschedule(); }
        @JavascriptInterface public void setHanafi(boolean b) { prefs.setHanafi(b); reschedule(); }
        @JavascriptInterface public void setEnabled(int i, boolean b) { prefs.setEnabled(i, b); reschedule(); }
        @JavascriptInterface public void setOffset(int i, int m) { prefs.setOffset(i, m); reschedule(); }

        @JavascriptInterface
        public void pickSound() {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                try { startActivityForResult(i, REQ_SOUND); } catch (Exception ignored) { }
            });
        }

        @JavascriptInterface public void resetSound() { prefs.setSound(null, null); }

        @JavascriptInterface
        public void testAdhan() {
            Intent s = new Intent(MainActivity.this, AdhanService.class);
            s.putExtra("prayer", -1);
            s.putExtra("test", true);
            startForegroundService(s);
        }

        @JavascriptInterface
        public void stopAdhan() { stopService(new Intent(MainActivity.this, AdhanService.class)); }

        @JavascriptInterface
        public void vibrate(int ms) {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
        }

        @JavascriptInterface
        public void openExactSettings() {
            if (Build.VERSION.SDK_INT >= 31) {
                open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
            }
        }

        @JavascriptInterface
        public void openBatterySettings() {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
            if (!open(i)) open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }

        @JavascriptInterface
        public void openNotifSettings() {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            open(i);
        }

        private boolean open(Intent i) {
            try { startActivity(i); return true; } catch (Exception e) { return false; }
        }
    }
}
