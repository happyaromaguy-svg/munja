package com.changhyeon.munja;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 리스트·문자·카톡 글을 읽어 주문을 찾는 곳 (안드로이드 기능 안 씀) */
public class OrderText {

    // ---------------- 주문 / 거부 판별 ----------------

    static final Pattern ITEM = Pattern.compile(
            "(생수|주문|배달|물(?:\\s|이|좀|도|을|를|은|\\d|$)|\\d+\\s*(?:통|병|박스|팩|묶음))");
    static final Pattern REQUEST = Pattern.compile(
            "(주세요|줘요|주실|주시|부탁|보내|갖다|가져|필요|할게|하께|할께|되나요|될까요|가능|있나요|있어요\\?|떨어|주문|완료|도착)");
    static final Pattern NOT_ORDER = Pattern.compile("(거부|광고|인증번호|택배|결제|카드|대출|\\[Web발신\\])");
    static final Pattern OPT_OUT = Pattern.compile("(수신\\s*거부|^\\s*거부|문자\\s*그만|보내지\\s*마|연락\\s*하지\\s*마)");

    public static boolean isOrder(String t) {
        if (t == null) return false;
        String s = t.trim();
        if (s.isEmpty() || s.length() > 200) return false;
        if (NOT_ORDER.matcher(s).find()) return false;
        return ITEM.matcher(s).find() && REQUEST.matcher(s).find();
    }

    public static boolean isOptOut(String t) {
        return t != null && t.trim().length() <= 30 && OPT_OUT.matcher(t.trim()).find();
    }

    // ---------------- 날짜 ----------------

    static final Pattern D_FULL = Pattern.compile("(20\\d{2})\\s*[-./년]\\s*(\\d{1,2})\\s*[-./월]\\s*(\\d{1,2})\\s*일?");
    static final Pattern D_SHORT = Pattern.compile("(?<!\\d)(\\d{1,2})\\s*[/.월]\\s*(\\d{1,2})\\s*일?(?!\\d)");
    static final Pattern PHONE = Pattern.compile("(01[016789])[\\s.\\-]*(\\d{3,4})[\\s.\\-]*(\\d{4})");

    static long date(int y, int m, int d) {
        if (m < 1 || m > 12 || d < 1 || d > 31) return -1;
        Calendar c = Calendar.getInstance();
        c.set(y, m - 1, d, 0, 0, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** 연도 없는 날짜: 올해로 보되 미래면 작년 */
    static long dateNoYear(int m, int d, long now) {
        Calendar n = Calendar.getInstance();
        n.setTimeInMillis(now);
        long t = date(n.get(Calendar.YEAR), m, d);
        if (t > now + Cycle.DAY) t = date(n.get(Calendar.YEAR) - 1, m, d);
        return t;
    }

    // ---------------- 리스트 붙여넣기 ----------------

    public static class Row {
        public String name = "";
        public String phone = "";
        public String memo = "";
        public List<Long> dates = new ArrayList<>();
    }

    /** 한 줄에 한 고객: 이름 · 번호 · 주문일(여러 개 가능) · 메모 — 순서·구분자 상관없음 */
    public static List<Row> parseList(String text, long now) {
        List<Row> out = new ArrayList<>();
        if (text == null) return out;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            Matcher pm = PHONE.matcher(line);
            if (!pm.find()) continue; // 번호 없는 줄(제목 줄 등)은 건너뜀
            Row r = new Row();
            r.phone = pm.group(1) + "-" + pm.group(2) + "-" + pm.group(3);
            String rest = line.substring(0, pm.start()) + " " + line.substring(pm.end());

            StringBuffer sb = new StringBuffer();
            Matcher fm = D_FULL.matcher(rest);
            while (fm.find()) {
                long t = date(Integer.parseInt(fm.group(1)), Integer.parseInt(fm.group(2)), Integer.parseInt(fm.group(3)));
                if (t > 0) r.dates.add(t);
                fm.appendReplacement(sb, " ");
            }
            fm.appendTail(sb);
            rest = sb.toString();
            sb = new StringBuffer();
            Matcher sm = D_SHORT.matcher(rest);
            while (sm.find()) {
                long t = dateNoYear(Integer.parseInt(sm.group(1)), Integer.parseInt(sm.group(2)), now);
                if (t > 0) r.dates.add(t);
                sm.appendReplacement(sb, " ");
            }
            sm.appendTail(sb);
            rest = sb.toString();

            String[] parts = rest.split("[,\\t|;]+|\\s{2,}");
            List<String> words = new ArrayList<>();
            for (String p : parts) {
                String w = p.trim();
                if (!w.isEmpty() && !w.matches("[\\-./:]+")) words.add(w);
            }
            if (!words.isEmpty()) {
                // 첫 덩어리의 첫 단어 = 이름, 나머지 = 메모
                String first = words.get(0);
                String[] sp = first.split("\\s+", 2);
                r.name = sp[0];
                StringBuilder memo = new StringBuilder();
                if (sp.length > 1) memo.append(sp[1]);
                for (int i = 1; i < words.size(); i++) {
                    if (memo.length() > 0) memo.append(" / ");
                    memo.append(words.get(i));
                }
                r.memo = memo.toString().replaceAll("^(메모|비고)\\s*[:：]?\\s*", "");
            }
            out.add(r);
        }
        return out;
    }

    // ---------------- 카톡 대화 내보내기 파일 ----------------

    public static class KakaoMsg {
        public String who;
        public long day;
        public String text;
    }

    public static class KakaoChat {
        public String title = "";        // 대화 상대 (1:1 대화방 이름)
        public List<KakaoMsg> msgs = new ArrayList<>();
    }

    static final Pattern K_TITLE = Pattern.compile("^(.+?)\\s*님과 카카오톡 대화");
    // 안드로이드: 2025년 12월 5일 오후 3:20, 홍길동 : 물 2통이요
    static final Pattern K_AND = Pattern.compile("^(\\d{4})년 (\\d{1,2})월 (\\d{1,2})일 (?:오전|오후) \\d{1,2}:\\d{2}, (.+?) : (.*)$");
    // 아이폰: 2025. 12. 5. 오후 3:20, 홍길동 : 물 2통이요
    static final Pattern K_IOS = Pattern.compile("^(\\d{4})\\. (\\d{1,2})\\. (\\d{1,2})\\. (?:오전|오후) \\d{1,2}:\\d{2}, (.+?) : (.*)$");
    // PC: --------------- 2025년 12월 5일 금요일 ---------------  /  [홍길동] [오후 3:20] 물 2통이요
    static final Pattern K_PCDAY = Pattern.compile("^-+\\s*(\\d{4})년 (\\d{1,2})월 (\\d{1,2})일.*-+$");
    static final Pattern K_PCMSG = Pattern.compile("^\\[(.+?)\\] \\[(?:오전|오후) \\d{1,2}:\\d{2}\\] (.*)$");

    public static KakaoChat parseKakao(String text) {
        KakaoChat chat = new KakaoChat();
        if (text == null) return chat;
        long pcDay = -1;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.replace("\uFEFF", "").trim();
            if (line.isEmpty()) continue;
            Matcher m;
            if (chat.title.isEmpty() && (m = K_TITLE.matcher(line)).find()) {
                chat.title = m.group(1).trim();
                continue;
            }
            if ((m = K_AND.matcher(line)).find() || (m = K_IOS.matcher(line)).find()) {
                long d = date(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
                add(chat, m.group(4), d, m.group(5));
                continue;
            }
            if ((m = K_PCDAY.matcher(line)).find()) {
                pcDay = date(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
                continue;
            }
            if (pcDay > 0 && (m = K_PCMSG.matcher(line)).find()) {
                add(chat, m.group(1), pcDay, m.group(2));
            }
        }
        return chat;
    }

    private static void add(KakaoChat chat, String who, long day, String text) {
        if (day <= 0) return;
        KakaoMsg k = new KakaoMsg();
        k.who = who.trim();
        k.day = day;
        k.text = text.trim();
        chat.msgs.add(k);
    }

    /** 대화에서 주문이 있었던 날짜들 (같은 날 한 번) */
    public static List<Long> orderDays(KakaoChat chat) {
        List<Long> days = new ArrayList<>();
        for (KakaoMsg k : chat.msgs) {
            if (isOrder(k.text) && !days.contains(k.day)) days.add(k.day);
        }
        return days;
    }
}
