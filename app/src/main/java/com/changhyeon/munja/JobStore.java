package com.changhyeon.munja;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.telephony.SmsManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 예약 저장 + 알람 등록 + 문자 보내기 */
public class JobStore {

    public static final String PENDING = "예약됨";
    public static final String SENDING = "보내는 중";
    public static final String SENT = "보냄";
    public static final String FAILED = "실패";
    public static final String CANCELED = "취소됨";

    public static class Job {
        public int id;
        public String name = "";
        public String phone = "";
        public String text = "";
        public long at;
        public String status = PENDING;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("name", name); o.put("phone", phone);
            o.put("text", text); o.put("at", at); o.put("status", status);
            return o;
        }

        static Job from(JSONObject o) {
            Job j = new Job();
            j.id = o.optInt("id"); j.name = o.optString("name"); j.phone = o.optString("phone");
            j.text = o.optString("text"); j.at = o.optLong("at"); j.status = o.optString("status", PENDING);
            return j;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("munja", Context.MODE_PRIVATE);
    }

    public static synchronized List<Job> all(Context c) {
        List<Job> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("jobs", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Job.from(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    static synchronized void saveAll(Context c, List<Job> jobs) {
        try {
            // 오래된 기록은 최근 100개만 남김
            while (jobs.size() > 100) jobs.remove(0);
            JSONArray a = new JSONArray();
            for (Job j : jobs) a.put(j.toJson());
            prefs(c).edit().putString("jobs", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static synchronized Job get(Context c, int id) {
        for (Job j : all(c)) if (j.id == id) return j;
        return null;
    }

    public static synchronized void setStatus(Context c, int id, String status) {
        List<Job> jobs = all(c);
        for (Job j : jobs) if (j.id == id) j.status = status;
        saveAll(c, jobs);
    }

    public static synchronized Job add(Context c, String name, String phone, String text, long at) {
        SharedPreferences p = prefs(c);
        int id = p.getInt("nextId", 1);
        p.edit().putInt("nextId", id + 1).apply();
        Job j = new Job();
        j.id = id; j.name = name; j.phone = phone; j.text = text; j.at = at;
        List<Job> jobs = all(c);
        jobs.add(j);
        saveAll(c, jobs);
        return j;
    }

    // ---------------- 알람 ----------------

    static PendingIntent alarmIntent(Context c, int id) {
        Intent i = new Intent(c, AlarmReceiver.class).putExtra("id", id);
        return PendingIntent.getBroadcast(c, id, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static void schedule(Context c, Job j) {
        if (j.at <= System.currentTimeMillis() + 3000) {
            send(c, j.id);
            return;
        }
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = alarmIntent(c, j.id);
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, j.at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, j.at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, j.at, pi);
        }
    }

    public static void cancel(Context c, int id) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        am.cancel(alarmIntent(c, id));
        setStatus(c, id, CANCELED);
    }

    /** 휴대폰을 껐다 켜면 알람이 사라지므로 다시 등록 */
    public static void rescheduleAll(Context c) {
        long now = System.currentTimeMillis();
        for (Job j : all(c)) {
            if (!PENDING.equals(j.status)) continue;
            if (j.at < now - 6 * 3600_000L) {
                setStatus(c, j.id, FAILED);
                notify(c, "예약 문자를 못 보냈어요", label(j) + " — 휴대폰이 꺼져 있던 동안 시간이 지났어요");
            } else {
                schedule(c, j);
            }
        }
    }

    // ---------------- 문자 보내기 ----------------

    public static void send(Context c, int id) {
        Job j = get(c, id);
        if (j == null || !PENDING.equals(j.status)) return;
        try {
            SmsManager sm = Build.VERSION.SDK_INT >= 31
                    ? c.getSystemService(SmsManager.class)
                    : SmsManager.getDefault();
            ArrayList<String> parts = sm.divideMessage(j.text);
            ArrayList<PendingIntent> sent = new ArrayList<>();
            Intent si = new Intent(c, SentReceiver.class).putExtra("id", id);
            PendingIntent spi = PendingIntent.getBroadcast(c, 100000 + id, si,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            for (int i = 0; i < parts.size(); i++) sent.add(spi);
            setStatus(c, id, SENDING);
            String to = j.phone.replaceAll("[^0-9+]", "");
            if (parts.size() > 1) sm.sendMultipartTextMessage(to, null, parts, sent, null);
            else sm.sendTextMessage(to, null, j.text, spi, null);
        } catch (Exception e) {
            setStatus(c, id, FAILED);
            notify(c, "문자 보내기 실패", label(j) + " — " + e.getMessage());
        }
    }

    public static String label(Job j) {
        return (j.name == null || j.name.isEmpty()) ? j.phone : j.name + " (" + j.phone + ")";
    }

    // ---------------- 알림 ----------------

    public static void notify(Context c, String title, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("munja", "문자 비서", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, "munja")
                .setSmallIcon(android.R.drawable.sym_action_email)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify((int) (System.currentTimeMillis() % 100000), n);
        } catch (SecurityException ignored) { }
    }
}
