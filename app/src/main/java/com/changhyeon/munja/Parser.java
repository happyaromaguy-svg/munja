package com.changhyeon.munja;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 말로 한 문장을 받는 사람 / 보낼 시간 / 배달 시간 / 내용으로 나누는 곳 (안드로이드 기능 안 씀) */
public class Parser {

    public static class Result {
        public String name = "";      // 연락처에서 찾을 이름
        public String phone = "";     // 말한 전화번호
        public Long sendAt = null;    // 보낼 시간 (null = 지금)
        public Long deliveryAt = null; // 문자 안에 들어갈 배달 시간
        public String dayWord = "";   // 시간 없이 '내일'만 말한 경우
        public String content = "";   // 말한 내용
        public String kind = "custom"; // coming / done / absent / custom
    }

    static class TimeHit {
        int start, end;
        long millis;
    }

    private static final String KNUM = "열한|열두|다섯|여섯|일곱|여덟|아홉|열|한|두|세|네";
    static final Pattern PHONE = Pattern.compile("(01[016789])[\\s.\\-]*(\\d{3,4})[\\s.\\-]*(\\d{4})(\\s*(?:번|번호)?\\s*(?:으로|로|한테|에게|께)?)");
    static final Pattern RECIP = Pattern.compile("([가-힣A-Za-z0-9]{1,10}?)\\s*(고객님|사장님|선생님|님|씨)?\\s*(한테|에게|께)(?![가-힣])");
    static final Pattern CMD = Pattern.compile("(라고|고)\\s*(?:문자|메시지|메세지|연락)?\\s*(?:좀\\s*)?(?:보내|전해|남겨|해\\s*줘|넣어)");
    static final Pattern CMD2 = Pattern.compile("(?:문자|메시지|메세지)?\\s*(?:좀\\s*)?(?:보내\\s*줘|보내|예약)");
    static final Pattern CLOCK = Pattern.compile(
            "(?:(오늘|내일|낼|모레)\\s*)?(?:(오전|오후|아침|낮|저녁|밤|새벽)\\s*)?(\\d{1,2}|" + KNUM + ")\\s*시(?:\\s*(반|(\\d{1,2})\\s*분))?");
    static final Pattern COLON = Pattern.compile(
            "(?:(오늘|내일|낼|모레)\\s*)?(?:(오전|오후|아침|낮|저녁|밤|새벽)\\s*)?(\\d{1,2}):(\\d{2})");
    static final Pattern REL = Pattern.compile(
            "(\\d{1,3}|" + KNUM + "|삼십|이십|십)\\s*(시간|분)\\s*(?:(\\d{1,2})\\s*분\\s*)?(?:뒤|후|있다가|이따가?)");
    static final Pattern DAYONLY = Pattern.compile("(오늘|내일|낼|모레)");

    public static Result parse(String raw, long now) {
        Result r = new Result();
        String text = raw == null ? "" : raw.trim();

        // 1) 받는 사람
        int recipStart = -1, recipEnd = -1;
        Matcher pm = PHONE.matcher(text);
        if (pm.find()) {
            r.phone = pm.group(1) + "-" + pm.group(2) + "-" + pm.group(3);
            recipStart = pm.start();
            recipEnd = pm.end();
        } else {
            Matcher rm = RECIP.matcher(text);
            if (rm.find()) {
                r.name = rm.group(1);
                recipStart = rm.start();
                recipEnd = rm.end();
            }
        }

        // 2) 내용 범위: 받는 사람 뒤 ~ '라고 보내' 앞
        int ce = -1;
        Matcher cm = CMD.matcher(text);
        while (cm.find()) ce = cm.start();
        if (ce < 0) {
            Matcher cm2 = CMD2.matcher(text);
            while (cm2.find()) ce = cm2.start();
        }
        if (ce < 0) ce = text.length();
        int cs = 0;
        if (recipEnd >= 0 && recipEnd <= ce) cs = recipEnd;
        // 받는 사람이 내용 뒤에 나오는 경우 ("배달 간다고 김철수한테 보내줘")
        int contentEnd = ce;
        if (recipStart >= 0 && recipStart >= cs && recipStart < ce) contentEnd = recipStart;

        // 3) 시간 찾기: 내용 안 = 배달 시간, 내용 밖 = 보낼 시간
        List<TimeHit> hits = findTimes(text, now);
        for (TimeHit h : hits) {
            boolean inside = h.start >= cs && h.end <= contentEnd;
            if (inside) {
                if (r.deliveryAt == null) r.deliveryAt = h.millis;
            } else {
                if (r.sendAt == null) r.sendAt = h.millis;
            }
        }
        if (text.contains("지금") && r.sendAt != null && !inContent(text, "지금", cs, contentEnd)) r.sendAt = null;

        String content = (cs < contentEnd) ? text.substring(cs, contentEnd) : "";
        content = content.replaceAll("^[\\s,]+|[\\s,.]+$", "");
        content = content.replaceAll("^(?:에|으로|로)\\s+", "");
        r.content = content;

        if (r.deliveryAt == null) {
            Matcher dm = DAYONLY.matcher(content);
            if (dm.find()) r.dayWord = dm.group(1).equals("낼") ? "내일" : dm.group(1);
        }
        r.kind = kindOf(content);
        return r;
    }

    private static boolean inContent(String text, String word, int cs, int ce) {
        int i = text.indexOf(word);
        return i >= cs && i < ce;
    }

    static String kindOf(String c) {
        if (c.matches(".*(부재|안 ?계|안계|없으셔|없어서|안 ?받).*")) return "absent";
        if (c.matches(".*(완료|했|드렸|놓고 ?왔|두고 ?왔|놔 ?뒀|놔 ?두었|갖다 ?놨|도착했).*")) return "done";
        if (c.matches(".*(갈게|간다|가요|갑니다|갈 ?거|방문|도착|출발|예정|들를|배달).*")) return "coming";
        return "custom";
    }

    static int knum(String s) {
        switch (s) {
            case "한": return 1; case "두": return 2; case "세": return 3; case "네": return 4;
            case "다섯": return 5; case "여섯": return 6; case "일곱": return 7; case "여덟": return 8;
            case "아홉": return 9; case "열": return 10; case "열한": return 11; case "열두": return 12;
            case "십": return 10; case "이십": return 20; case "삼십": return 30;
            default:
                try { return Integer.parseInt(s); } catch (Exception e) { return -1; }
        }
    }

    static int dayOffset(String d) {
        if (d == null) return -1;
        switch (d) {
            case "오늘": return 0;
            case "내일": case "낼": return 1;
            case "모레": return 2;
            default: return -1;
        }
    }

    static long resolve(long now, String day, String ampm, int h, int min) {
        if (h < 0 || h > 24 || min < 0 || min > 59) return -1;
        if (ampm != null) {
            switch (ampm) {
                case "오후": case "저녁": case "밤":
                    if (h < 12) h += 12; break;
                case "낮":
                    if (h <= 6) h += 12; break;
                case "오전": case "아침": case "새벽":
                    if (h == 12) h = 0; break;
            }
        } else if (h >= 1 && h <= 7) {
            h += 12; // 배달 시간대: '3시'는 오후 3시로 봄
        }
        if (h == 24) h = 0;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        int off = dayOffset(day);
        if (off > 0) c.add(Calendar.DAY_OF_MONTH, off);
        c.set(Calendar.HOUR_OF_DAY, h);
        c.set(Calendar.MINUTE, min);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (off < 0 && c.getTimeInMillis() < now) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    static List<TimeHit> findTimes(String text, long now) {
        List<TimeHit> out = new ArrayList<>();
        Matcher m = CLOCK.matcher(text);
        while (m.find()) {
            int h = knum(m.group(3));
            int min = 0;
            if ("반".equals(m.group(4))) min = 30;
            else if (m.group(5) != null) min = Integer.parseInt(m.group(5));
            long t = resolve(now, m.group(1), m.group(2), h, min);
            if (t > 0) add(out, m.start(), m.end(), t);
        }
        m = COLON.matcher(text);
        while (m.find()) {
            long t = resolve(now, m.group(1), m.group(2), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
            if (t > 0) add(out, m.start(), m.end(), t);
        }
        m = REL.matcher(text);
        while (m.find()) {
            int n = knum(m.group(1));
            if (n < 0) continue;
            long ms = "시간".equals(m.group(2)) ? n * 3600_000L : n * 60_000L;
            if (m.group(3) != null) ms += Integer.parseInt(m.group(3)) * 60_000L;
            add(out, m.start(), m.end(), now + ms);
        }
        out.sort((a, b) -> Integer.compare(a.start, b.start));
        return out;
    }

    private static void add(List<TimeHit> out, int s, int e, long t) {
        for (TimeHit h : out) if (s < h.end && e > h.start) return; // 겹치면 무시
        TimeHit h = new TimeHit();
        h.start = s; h.end = e; h.millis = t;
        out.add(h);
    }

    /** "오늘 오후 3시", "내일 오전 9시 30분", "12월 26일 오후 2시" */
    public static String describe(long t, long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        Calendar n = Calendar.getInstance();
        n.setTimeInMillis(now);
        int diff = dayDiff(n, c);
        String day;
        if (diff == 0) day = "오늘";
        else if (diff == 1) day = "내일";
        else if (diff == 2) day = "모레";
        else day = (c.get(Calendar.MONTH) + 1) + "월 " + c.get(Calendar.DAY_OF_MONTH) + "일";
        int h = c.get(Calendar.HOUR_OF_DAY);
        int mi = c.get(Calendar.MINUTE);
        String ap = h < 12 ? "오전" : "오후";
        int h12 = h % 12 == 0 ? 12 : h % 12;
        return day + " " + ap + " " + h12 + "시" + (mi > 0 ? " " + mi + "분" : "");
    }

    static int dayDiff(Calendar a, Calendar b) {
        Calendar x = (Calendar) a.clone();
        Calendar y = (Calendar) b.clone();
        for (Calendar k : new Calendar[]{x, y}) {
            k.set(Calendar.HOUR_OF_DAY, 12); k.set(Calendar.MINUTE, 0);
            k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        }
        return (int) Math.round((y.getTimeInMillis() - x.getTimeInMillis()) / 86400000.0);
    }

    /** 문구 틀에 이름·상호·시간 채우기 */
    public static String fill(String tpl, String shop, String name, String when) {
        String cust = (name == null || name.isEmpty()) ? "고객님" : name + " 고객님";
        return tpl.replace("{상호}", shop == null ? "" : shop)
                .replace("{고객}", cust)
                .replace("{시간}", when);
    }
}
