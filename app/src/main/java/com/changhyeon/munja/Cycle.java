package com.changhyeon.munja;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/** 주문 주기 계산 (안드로이드 기능 안 씀) */
public class Cycle {

    public static final long DAY = 86400000L;

    /** 그날 0시 */
    public static long dayStart(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static long addDays(long day, int n) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(day);
        c.add(Calendar.DAY_OF_MONTH, n);
        return dayStart(c.getTimeInMillis());
    }

    public static int daysBetween(long a, long b) {
        return (int) Math.round((dayStart(b) - dayStart(a)) / (double) DAY);
    }

    public static List<Long> sorted(List<Long> orders) {
        List<Long> s = new ArrayList<>();
        for (Long o : orders) {
            long d = dayStart(o);
            if (!s.contains(d)) s.add(d);
        }
        Collections.sort(s);
        return s;
    }

    /**
     * 주기(일): 직접 정한 값 > 최근 주문 간격 평균(최대 5개) > 기본값.
     * 너무 짧거나 긴 간격은 걸러 냄.
     */
    public static int cycleDays(List<Long> orders, int manual, int defaultDays) {
        if (manual > 0) return manual;
        List<Long> s = sorted(orders);
        if (s.size() < 2) return defaultDays;
        List<Integer> gaps = new ArrayList<>();
        for (int i = s.size() - 1; i > 0 && gaps.size() < 5; i--) {
            int g = daysBetween(s.get(i - 1), s.get(i));
            if (g >= 3 && g <= 120) gaps.add(g);
        }
        if (gaps.isEmpty()) return defaultDays;
        int sum = 0;
        for (int g : gaps) sum += g;
        return Math.max(3, Math.round(sum / (float) gaps.size()));
    }

    public static Long lastOrder(List<Long> orders) {
        List<Long> s = sorted(orders);
        return s.isEmpty() ? null : s.get(s.size() - 1);
    }

    /** 다음 주문 예상일 */
    public static Long expected(List<Long> orders, int manual, int defaultDays) {
        Long last = lastOrder(orders);
        if (last == null) return null;
        return addDays(last, cycleDays(orders, manual, defaultDays));
    }

    /** 안내 문자 보낼 날 = 예상일 - 며칠 전 (마지막 주문 다음 날보다 빠르지 않게) */
    public static Long remindDay(List<Long> orders, int manual, int defaultDays, int leadDays) {
        Long exp = expected(orders, manual, defaultDays);
        if (exp == null) return null;
        long r = addDays(exp, -leadDays);
        long min = addDays(lastOrder(orders), 1);
        return Math.max(r, min);
    }

    /**
     * 오늘 보낼 대상인지.
     * remindedFor: 이미 안내를 보낸 '마지막 주문일' (같으면 이번 주기엔 이미 보냄)
     */
    public static boolean due(List<Long> orders, int manual, int defaultDays, int leadDays,
                              long remindedFor, long now) {
        Long last = lastOrder(orders);
        if (last == null) return false;
        if (remindedFor == last) return false;
        if (daysBetween(last, now) > 180) return false; // 거래 6개월 지나면 자동 안내 안 함
        Long rd = remindDay(orders, manual, defaultDays, leadDays);
        return rd != null && dayStart(now) >= rd;
    }

    /** "12/05" */
    public static String md(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return (c.get(Calendar.MONTH) + 1) + "/" + String.format("%02d", c.get(Calendar.DAY_OF_MONTH));
    }
}
