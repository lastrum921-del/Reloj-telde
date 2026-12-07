package com.telde.reloj;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;

public class RelojWidget extends AppWidgetProvider {
    static final String ACCION = "com.telde.reloj.ACTUALIZAR";
    static final double LAT = 27.9924, LON = -15.4192; // Telde
    static final int[] OFF = {0, 31, 60, 91, 121, 152, 182, 213, 244, 274, 305, 335};

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        pintar(c);
        programarMedianoche(c);
        final PendingResult pr = goAsync();
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try { descargarTiempo(app); pintar(app); } catch (Exception ignored) { }
            finally { pr.finish(); }
        }).start();
    }

    @Override
    public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (ACCION.equals(i.getAction())) {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            onUpdate(c, m, m.getAppWidgetIds(new ComponentName(c, RelojWidget.class)));
        }
    }

    static void pintar(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, RelojWidget.class));
        if (ids.length == 0) return;
        Calendar cal = Calendar.getInstance();
        int mes = cal.get(Calendar.MONTH), dia = cal.get(Calendar.DAY_OF_MONTH);
        String[] santos = c.getResources().getStringArray(R.array.santos);
        String santo = String.format("%02d/%02d  %s", dia, mes + 1, santos[OFF[mes] + dia - 1]);

        SharedPreferences p = c.getSharedPreferences("tiempo", 0);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.santo, "Telde · " + santo);
        v.setTextViewText(R.id.temp, p.getString("temp", "--°"));
        v.setTextViewText(R.id.maxmin, p.getString("maxmin", ""));
        v.setTextViewText(R.id.desc, p.getString("desc", ""));
        v.setImageViewResource(R.id.icono, p.getInt("icono", R.drawable.wx_sol));
        Intent abrir = new Intent(c, MainActivity.class);
        v.setOnClickPendingIntent(R.id.raiz, PendingIntent.getActivity(c, 0, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, v);
    }

    static void descargarTiempo(Context c) throws Exception {
        URL u = new URL("https://api.open-meteo.com/v1/forecast?latitude=" + LAT + "&longitude=" + LON
                + "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min"
                + "&timezone=auto&forecast_days=1");
        HttpURLConnection h = (HttpURLConnection) u.openConnection();
        h.setConnectTimeout(10000); h.setReadTimeout(10000);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"))) {
            String l; while ((l = r.readLine()) != null) sb.append(l);
        }
        JSONObject j = new JSONObject(sb.toString());
        JSONObject cur = j.getJSONObject("current"), d = j.getJSONObject("daily");
        int code = cur.getInt("weather_code");
        String desc; int icono;
        if (code <= 1) { desc = code == 0 ? "Soleado" : "Mayormente soleado"; icono = R.drawable.wx_sol; }
        else if (code == 2) { desc = "Parcialmente nublado"; icono = R.drawable.wx_nube; }
        else if (code == 3) { desc = "Nublado"; icono = R.drawable.wx_nube; }
        else if (code == 45 || code == 48) { desc = "Niebla"; icono = R.drawable.wx_nube; }
        else if (code >= 95) { desc = "Tormenta"; icono = R.drawable.wx_lluvia; }
        else if (code >= 71 && code <= 77) { desc = "Nieve"; icono = R.drawable.wx_nube; }
        else { desc = code >= 80 ? "Chubascos" : (code <= 57 ? "Llovizna" : "Lluvia"); icono = R.drawable.wx_lluvia; }
        c.getSharedPreferences("tiempo", 0).edit()
                .putString("temp", Math.round(cur.getDouble("temperature_2m")) + "°")
                .putString("maxmin", Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)) + "° / "
                        + Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)) + "°")
                .putString("desc", desc).putInt("icono", icono).apply();
    }

    static void programarMedianoche(Context c) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, 1);
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 30);
        Intent i = new Intent(c, RelojWidget.class).setAction(ACCION);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.setAndAllowWhileIdle(AlarmManager.RTC, cal.getTimeInMillis(), pi);
    }
}
