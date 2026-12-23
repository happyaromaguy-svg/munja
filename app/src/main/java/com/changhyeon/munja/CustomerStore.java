package com.changhyeon.munja;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** 고객·주문 기록 저장 + 매일 재주문 안내 확인 */
public class CustomerStore {

    public static final String DEF_REORDER =
            "(광고) 안녕하세요 {고객}, {상호}입니다.\n"
            + "지난 주문({지난주문}) 이후 물이 다 떨어져 가실 것 같아 미리 연락드립니다.\n"
            + "물 필요하시면 언제든 바로 연락 주세요.\n"
            + "이런 안내를 원치 않으시면 '거부'라고 답장 주세요.";

    public static class Customer {
        public int id;
        public String name = "";
        public String phone = "";
        public String memo = "";
        public String kakaoName = "";  // 카톡 이름이 다를 때
        public List<Long> orders = new ArrayList<>();
        public int cycle = 0;          // 0 = 자동 계산
        public boolean auto = true;    // 재주문 안내 자동 보내기
        public boolean optOut = false; // 수신 거부
        public long remindedFor = 0;   // 안내 보낸 주문 주기(마지막 주문일)
        public long remindedAt = 0;

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("name", name); o.put("phone", phone); o.put("memo", memo);
            o.put("kakao", kakaoName);
            JSONArray a = new JSONArray();
            for (Long t : orders) a.put(t.longValue());
            o.put("orders", a);
            o.put("cycle", cycle); o.put("auto", auto); o.put("optOut", optOut);
            o.put("remindedFor", remindedFor); o.put("remindedAt", remindedAt);
            return o;
        }

        static Customer from(JSONObject o) {
            Customer c = new Customer();
            c.id = o.optInt("id"); c.name = o.optString("name"); c.phone = o.optString("phone");
            c.memo = o.optString("memo");
            c.kakaoName = o.optString("kakao", "");
            JSONArray a = o.optJSONArray("orders");
            if (a != null) for (int i = 0; i < a.length(); i++) c.orders.add(a.optLong(i));
            c.cycle = o.optInt("cycle", 0); c.auto = o.optBoolean("auto", true);
            c.optOut = o.optBoolean("optOut", false);
            c.remindedFor = o.optLong("remindedFor", 0); c.remindedAt = o.optLong("remindedAt", 0);
            return c;
        }

        public String label() {
            return name.isEmpty() ? phone : name;
        }
    }

    // ---------------- 설정 ----------------

    public static SharedPreferences settings(Context c) {
        return c.getSharedPreferences("munja_settings", Context.MODE_PRIVATE);
    }

    public static int defCycle(Context c) { return settings(c).getInt("def_cycle", 20); }
    public static int leadDays(Context c) { return settings(c).getInt("lead_days", 2); }
    public static int sendHour(Context c) { return settings(c).getInt("send_hour", 10); }
    public static boolean autoOn(Context c) { return settings(c).getBoolean("auto_on", true); }

    // ---------------- 저장 ----------------

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("munja_customers", Context.MODE_PRIVATE);
    }

    public static synchronized List<Customer> all(Context c) {
        List<Customer> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Customer.from(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    public static synchronized void saveAll(Context c, List<Customer> list) {
        try {
            JSONArray a = new JSONArray();
            for (Customer cu : list) a.put(cu.toJson());
            prefs(c).edit().putString("list", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static synchronized void save(Context c, Customer cu) {
        List<Customer> list = all(c);
        boolean found = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == cu.id) { list.set(i, cu); found = true; }
        }
        if (!found) {
            int id = prefs(c).getInt("nextId", 1);
            prefs(c).edit().putInt("nextId", id + 1).apply();
            cu.id = id;
            list.add(cu);
        }
        saveAll(c, list);
    }

    public static synchronized void delete(Context c, int id) {
        List<Customer> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id == id) list.remove(i);
        saveAll(c, list);
    }

    public static String digits(String p) {
        return p == null ? "" : p.replaceAll("\\D", "");
    }

    public static Customer byPhone(Context c, String phone) {
        String d = digits(phone);
        if (d.length() < 9) return null;
        for (Customer cu : all(c)) if (digits(cu.phone).equals(d)) return cu;
        return null;
    }

    /** 문장 안에 들어 있는 고객 이름 찾기 (긴 이름 먼저) */
    public static Customer nameIn(Context c, String text) {
        Customer best = null;
        for (Customer cu : all(c)) {
            if (cu.name.length() >= 2 && text.contains(cu.name)
                    && (best == null || cu.name.length() > best.name.length())) best = cu;
        }
        return best;
    }

    /** 주문 기록 (같은 날은 한 번만) */
    public static boolean addOrder(Context c, Customer cu, long when) {
        long d = Cycle.dayStart(when);
        for (Long o : cu.orders) if (Cycle.dayStart(o) == d) return false;
        cu.orders.add(d);
        save(c, cu);
        return true;
    }

    // ---------------- 계산 ----------------

    public static Long expected(Context c, Customer cu) {
        return Cycle.expected(cu.orders, cu.cycle, defCycle(c));
    }

    public static Long remindDay(Context c, Customer cu) {
        return Cycle.remindDay(cu.orders, cu.cycle, defCycle(c), leadDays(c));
    }

    public static boolean due(Context c, Customer cu, long now) {
        if (!cu.auto || cu.optOut) return false;
        if (digits(cu.phone).length() < 9) return false;
        return Cycle.due(cu.orders, cu.cycle, defCycle(c), leadDays(c), cu.remindedFor, now);
    }

    public static String reorderText(Context c, Customer cu) {
        SharedPreferences s = settings(c);
        Long last = Cycle.lastOrder(cu.orders);
        Long exp = expected(c, cu);
        String tpl = s.getString("tpl_reorder", DEF_REORDER);
        String t = Parser.fill(tpl, s.getString("shop", MainActivity.DEF_SHOP), cu.name, "");
        return t.replace("{지난주문}", last == null ? "" : Cycle.md(last))
                .replace("{예상일}", exp == null ? "" : Cycle.md(exp));
    }

    /** 안내 문자 보내기 예약 (delayMs 뒤) */
    public static void sendReminder(Context c, Customer cu, long delayMs) {
        String text = reorderText(c, cu);
        JobStore.Job j = JobStore.add(c, cu.name, cu.phone, text, System.currentTimeMillis() + delayMs);
        JobStore.schedule(c, j);
        Long last = Cycle.lastOrder(cu.orders);
        cu.remindedFor = last == null ? 0 : last;
        cu.remindedAt = System.currentTimeMillis();
        save(c, cu);
    }

    /** 오늘 보낼 사람 목록 */
    public static List<Customer> dueList(Context c, long now) {
        List<Customer> out = new ArrayList<>();
        for (Customer cu : all(c)) if (due(c, cu, now)) out.add(cu);
        return out;
    }

    /** 매일 정해진 시각에 실행: 대상에게 20초 간격으로 보내기 (하루 최대 40명) */
    public static int runDaily(Context c) {
        // 먼저 새 문자를 훑어서 그사이 주문한 손님·거부한 손님을 반영
        try { OrderSync.scanNew(c); } catch (Exception ignored) { }
        if (!autoOn(c)) return 0;
        List<Customer> list = dueList(c, System.currentTimeMillis());
        int n = 0;
        for (Customer cu : list) {
            if (n >= 40) break;
            sendReminder(c, cu, 3000L + n * 20000L);
            n++;
        }
        if (n > 0) {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < Math.min(n, 5); i++) {
                if (i > 0) names.append(", ");
                names.append(list.get(i).label());
            }
            if (n > 5) names.append(" 외 ").append(n - 5).append("명");
            JobStore.notify(c, "재주문 안내 " + n + "명에게 보내요", names.toString());
        }
        return n;
    }

    // ---------------- 매일 알람 ----------------

    static PendingIntent dailyIntent(Context c) {
        Intent i = new Intent(c, ReminderReceiver.class);
        return PendingIntent.getBroadcast(c, 999999, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static void scheduleDaily(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = dailyIntent(c);
        am.cancel(pi);
        if (!autoOn(c)) return;
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, sendHour(c));
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 5000) t.add(Calendar.DAY_OF_MONTH, 1);
        long at = t.getTimeInMillis();
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    // ---------------- 백업 ----------------

    public static String exportJson(Context c) {
        try {
            JSONObject o = new JSONObject();
            JSONArray a = new JSONArray();
            for (Customer cu : all(c)) a.put(cu.toJson());
            o.put("munja_customers", a);
            return o.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** 백업 글을 붙여 넣으면 고객을 더함 (같은 번호는 주문 기록만 합침) */
    public static int importJson(Context c, String json) throws Exception {
        JSONArray a = new JSONObject(json.trim()).getJSONArray("munja_customers");
        int added = 0;
        for (int i = 0; i < a.length(); i++) {
            Customer in = Customer.from(a.getJSONObject(i));
            Customer ex = byPhone(c, in.phone);
            if (ex == null) {
                in.id = 0;
                save(c, in);
                added++;
            } else {
                for (Long o : in.orders) addOrder(c, ex, o);
            }
        }
        return added;
    }
}
