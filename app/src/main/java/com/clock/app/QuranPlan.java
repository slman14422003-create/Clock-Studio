package com.clock.app;

import android.content.Context;

/** Khatma planner: spreads the 604 pages over the chosen number of days and tells what today's portion is. */
final class QuranPlan {
    private QuranPlan() {
    }

    static final int[] CHOICES = {7, 10, 15, 30, 60, 90};
    private static final String KEY = "quran_plan";

    private static long[] raw(Context c) {
        try {
            String s = Store.raw(c, KEY);
            if (s == null || s.isEmpty()) return null;
            String[] p = s.split(":");
            return new long[]{Long.parseLong(p[0]), Long.parseLong(p[1])};
        } catch (Exception e) {
            return null;
        }
    }

    static boolean active(Context c) {
        return raw(c) != null;
    }

    static void start(Context c, int days) {
        Store.putRaw(c, KEY, QuranSmart.today() + ":" + Math.max(1, days));
    }

    static void stop(Context c) {
        Store.putRaw(c, KEY, "");
    }

    static int days(Context c) {
        long[] r = raw(c);
        return r == null ? 0 : (int) r[1];
    }

    /** Day of the plan today, 1-based; larger than days() when the plan is overdue. */
    static int dayNo(Context c) {
        long[] r = raw(c);
        return r == null ? 0 : (int) Math.max(1, QuranSmart.today() - r[0] + 1);
    }

    static int perDay(Context c) {
        int d = days(c);
        return d <= 0 ? 0 : (QuranData.PAGES + d - 1) / d;
    }

    /** First and last page of today's portion (the last portion when the plan is overdue). */
    static int[] today(Context c) {
        int d = days(c);
        if (d <= 0) return new int[]{1, 1};
        int n = Math.min(d, dayNo(c));
        int pd = perDay(c);
        int from = Math.min(QuranData.PAGES, (n - 1) * pd + 1);
        int to = n >= d ? QuranData.PAGES : Math.min(QuranData.PAGES, n * pd);
        return new int[]{from, to};
    }

    /** 0..100: how much of today's portion has been read, judged by the page the reader reached. */
    static int todayPercent(Context c) {
        int[] r = today(c);
        int p = QuranData.lastPage(c);
        if (p > r[1]) return 100;
        if (p < r[0]) return 0;
        return Math.max(0, Math.min(100, (p - r[0] + 1) * 100 / (r[1] - r[0] + 1)));
    }

    /** Pages ahead (positive) or behind (negative) of the plan, by the end of today's portion. */
    static int pagesBehind(Context c) {
        int[] r = today(c);
        int p = QuranData.lastPage(c);
        return Math.max(0, r[0] - 1 - Math.max(0, p));
    }
}
