package com.changhyeon.munja;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** 문자·카톡에서 주문을 찾아 기록하고, 모르는 손님은 '확인할 주문'으로 모아 두는 곳 */
public class OrderSync {

    // ---------------- 확인할 주문 (새 손님 후보) ----------------

    public static class Suggest {
        public int id;
        public String source = "";  // 문자 / 카톡 / 카톡 파일
        public String who = "";     // 이름 (연락처 이름 또는 카톡 이름)
        public String phone = "";
        public List<Long> days = new ArrayList<>();
        public String text = "";

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("source", source); o.put("who", who); o.put("phone", phone);
            JSONArray a = new JSONArray();
            for (Long d : days) a.put(d.longValue());
            o.put("days", a);
            o.put("text", text);
            return o;
        }

        static Suggest from(JSONObject o) {
            Suggest s = new Suggest();
            s.id = o.optInt("id"); s.source = o.optString("source"); s.who = o.optString("who");
            s.phone = o.optString("phone"); s.text = o.optString("text");
            JSONArray a = o.optJSONArray("days");
            if (a != null) for (int i = 0; i < a.length(); i++) s.days.add(a.optLong(i));
            return s;
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("munja_sync", Context.MODE_PRIVATE);
    }

    public static synchronized List<Suggest> suggestions(Context c) {
        List<Suggest> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("suggest", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Suggest.from(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        return out;
    }

    static synchronized void saveSuggestions(Context c, List<Suggest> list) {
        try {
            while (list.size() > 200) list.remove(0);
            JSONArray a = new JSONArray();
            for (Suggest s : list) a.put(s.toJson());
            prefs(c).edit().putString("suggest", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    public static synchronized void removeSuggestion(Context c, int id) {
        List<Suggest> list = suggestions(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id == id) list.remove(i);
        saveSuggestions(c, list);
        // 무시한 번호·이름은 다시 올라오지 않게
    }

    public static synchronized void ignore(Context c, Suggest s) {
        SharedPreferences p = prefs(c);
        String key = !s.phone.isEmpty() ? "p:" + CustomerStore.digits(s.phone) : "k:" + s.who;
        p.edit().putString("ignored", p.getString("ignored", "") + "|" + key + "|").apply();
        removeSuggestion(c, s.id);
    }

    static boolean isIgnored(Context c, String phone, String who) {
        String ig = prefs(c).getString("ignored", "");
        if (phone != null && !phone.isEmpty() && ig.contains("|p:" + CustomerStore.digits(phone) + "|")) return true;
        return who != null && !who.isEmpty() && ig.contains("|k:" + who + "|");
    }

    /** 같은 번호(또는 카톡 이름) 후보가 있으면 날짜만 합침 */
    public static synchronized void addSuggestion(Context c, String source, String who, String phone, long day, String text) {
        if (isIgnored(c, phone, who)) return;
        List<Suggest> list = suggestions(c);
        long d = Cycle.dayStart(day);
        for (Suggest s : list) {
            boolean same = !phone.isEmpty() ? CustomerStore.digits(s.phone).equals(CustomerStore.digits(phone))
                    : (s.phone.isEmpty() && s.who.equals(who));
            if (same) {
                if (!s.days.contains(d)) s.days.add(d);
                s.text = text;
                saveSuggestions(c, list);
                return;
            }
        }
        Suggest s = new Suggest();
        int id = prefs(c).getInt("nextId", 1);
        prefs(c).edit().putInt("nextId", id + 1).apply();
        s.id = id; s.source = source; s.who = who; s.phone = phone; s.text = text;
        s.days.add(d);
        list.add(s);
        saveSuggestions(c, list);
    }

    // ---------------- 고객 찾기 ----------------

    /** 카톡 이름으로 고객 찾기 (카톡 이름 → 이름 순서) */
    public static CustomerStore.Customer byKakaoName(Context c, String who) {
        if (who == null || who.trim().isEmpty()) return null;
        String w = who.trim();
        for (CustomerStore.Customer cu : CustomerStore.all(c)) if (w.equals(cu.kakaoName)) return cu;
        for (CustomerStore.Customer cu : CustomerStore.all(c)) if (w.equals(cu.name)) return cu;
        return null;
    }

    static String contactName(Context c, String phone) {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "";
        try (Cursor cur = c.getContentResolver().query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone)),
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) return cur.getString(0);
        } catch (Exception ignored) { }
        return "";
    }

    // ---------------- 문자 내역 ----------------

    public static boolean canReadSms(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    public static class Result {
        public int ordersAdded, optOuts, newSuggest, scanned;
    }

    /**
     * 문자 내역 훑기. since 이후 문자만 봄.
     * 등록된 손님: 주문 날짜 자동 기록, '거부' 답장이면 수신 거부 처리.
     * 모르는 번호: '확인할 주문'에 모아 둠.
     */
    public static Result scanSms(Context c, long since) {
        Result r = new Result();
        if (!canReadSms(c)) return r;
        int before = suggestions(c).size();
        ContentResolver cr = c.getContentResolver();
        String[] proj = {"address", "body", "date"};
        // 받은 문자
        try (Cursor cur = cr.query(Uri.parse("content://sms/inbox"), proj, "date > ?",
                new String[]{String.valueOf(since)}, "date ASC")) {
            while (cur != null && cur.moveToNext()) {
                r.scanned++;
                String addr = cur.getString(0), body = cur.getString(1);
                long date = cur.getLong(2);
                if (addr == null || body == null) continue;
                if (CustomerStore.digits(addr).length() < 9 || !CustomerStore.digits(addr).startsWith("01")) continue;
                CustomerStore.Customer cu = CustomerStore.byPhone(c, addr);
                if (OrderText.isOptOut(body)) {
                    if (cu != null && !cu.optOut) {
                        cu.optOut = true;
                        CustomerStore.save(c, cu);
                        r.optOuts++;
                        JobStore.notify(c, "수신 거부 처리했어요", cu.label() + " — '" + body.trim() + "' 답장");
                    }
                    continue;
                }
                if (!OrderText.isOrder(body)) continue;
                if (cu != null) {
                    if (CustomerStore.addOrder(c, cu, date)) r.ordersAdded++;
                } else {
                    addSuggestion(c, "문자", contactName(c, addr), fmtPhone(addr), date, body);
                }
            }
        } catch (Exception ignored) { }
        // 보낸 문자: '배달 완료' 류를 보낸 날 = 주문한 날
        try (Cursor cur = cr.query(Uri.parse("content://sms/sent"), proj, "date > ?",
                new String[]{String.valueOf(since)}, "date ASC")) {
            while (cur != null && cur.moveToNext()) {
                r.scanned++;
                String addr = cur.getString(0), body = cur.getString(1);
                long date = cur.getLong(2);
                if (addr == null || body == null) continue;
                if (!(body.contains("배달") || body.contains("생수") || body.contains("물"))) continue;
                if (!(body.contains("완료") || body.contains("도착") || body.contains("두었") || body.contains("놓았"))) continue;
                CustomerStore.Customer cu = CustomerStore.byPhone(c, addr);
                if (cu != null) {
                    if (CustomerStore.addOrder(c, cu, date)) r.ordersAdded++;
                } else if (CustomerStore.digits(addr).startsWith("01")) {
                    addSuggestion(c, "보낸 문자", contactName(c, addr), fmtPhone(addr), date, body);
                }
            }
        } catch (Exception ignored) { }
        r.newSuggest = Math.max(0, suggestions(c).size() - before);
        return r;
    }

    /** 지난번 이후 새 문자만 훑기 (매일·앱 열 때) */
    public static Result scanNew(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        long since = p.getLong("lastScan", 0);
        if (since == 0) return new Result(); // 처음엔 '문자 내역에서 가져오기'로 직접
        Result r = scanSms(c, since);
        p.edit().putLong("lastScan", now).apply();
        return r;
    }

    /** 처음 가져오기: 최근 n개월 */
    public static Result scanMonths(Context c, int months) {
        long now = System.currentTimeMillis();
        Result r = scanSms(c, now - months * 31L * Cycle.DAY);
        prefs(c).edit().putLong("lastScan", now).apply();
        return r;
    }

    static String fmtPhone(String addr) {
        String d = CustomerStore.digits(addr);
        if (d.length() == 11) return d.substring(0, 3) + "-" + d.substring(3, 7) + "-" + d.substring(7);
        if (d.length() == 10) return d.substring(0, 3) + "-" + d.substring(3, 6) + "-" + d.substring(6);
        return addr;
    }

    // ---------------- 카톡 ----------------

    public static boolean kakaoOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName());
    }

    /** 카톡 알림으로 들어온 1:1 메시지 처리 */
    public static void onKakao(Context c, String who, String text, long when) {
        if (who == null || text == null) return;
        if (!OrderText.isOrder(text)) return;
        CustomerStore.Customer cu = byKakaoName(c, who);
        if (cu != null) {
            if (CustomerStore.addOrder(c, cu, when)) {
                JobStore.notify(c, "카톡 주문 기록했어요", cu.label() + " — " + text);
            }
        } else {
            addSuggestion(c, "카톡", who, "", when, text);
            JobStore.notify(c, "카톡 주문인 것 같아요 (확인 필요)", who + " — " + text);
        }
    }

    // ---------------- 파일 읽기 ----------------

    /** 텍스트 파일 읽기: UTF-8이 아니면 한글 윈도우 엑셀 CSV(EUC-KR)로 읽기 */
    public static String readText(Context c, Uri uri) throws Exception {
        byte[] bytes;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new Exception("파일을 열 수 없어요");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 5_000_000) break;
            }
            bytes = bo.toByteArray();
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.forName("EUC-KR"));
        }
    }
}
