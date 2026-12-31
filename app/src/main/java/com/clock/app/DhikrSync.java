package com.clock.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Random;

/**
 * Downloads more duas, adhkar and hadith from well-known sources and keeps them in files/dhikr_online.json, so the dhikr widget has
 * hundreds of items to choose from even when the phone is offline:
 * <ul>
 * <li>Hisn al-Muslim (hisnmuslim.com), all chapters, classified into duas and adhkar and into topics from the chapter title;</li>
 * <li>the hadith API (Forty Hadith an-Nawawi, Sahih al-Bukhari and Sahih Muslim), only short narrations without the chain.</li>
 * </ul>
 * Everything is best effort: a failure leaves the previous file untouched and the built-in library keeps working.
 */
final class DhikrSync {
    private DhikrSync() {
    }

    private static final String HISN = "https://www.hisnmuslim.com/api/ar/husn_ar.json";
    private static final String HADITH = "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions/";
    private static final long WEEK = 7L * 24 * 3600 * 1000;
    private static volatile boolean running;

    /** Starts a background synchronisation when the cache is missing or older than a week. */
    static void maybe(final Context ctx) {
        final Context c = ctx.getApplicationContext();
        if (running) return;
        long last = 0;
        try {
            last = Long.parseLong(Store.raw(c, "dhikr_sync_ts"));
        } catch (Exception ignored) {
        }
        if (DhikrLib.onlineFile(c).exists() && System.currentTimeMillis() - last < WEEK) return;
        start(c);
    }

    static void start(final Context c) {
        if (running) return;
        running = true;
        Thread t = new Thread(() -> {
            try {
                run(c);
            } catch (Throwable ignored) {
            } finally {
                running = false;
            }
        }, "dhikr-sync");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    static boolean isRunning() {
        return running;
    }

    private static void run(Context c) throws Exception {
        JSONArray out = new JSONArray();
        int hisn = 0;
        try {
            hisn = hisn(out);
        } catch (Exception ignored) {
        }
        try {
            hadith(out);
        } catch (Exception ignored) {
        }
        if (out.length() < 20) return;
        File f = DhikrLib.onlineFile(c);
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(out.toString().getBytes("UTF-8"));
        }
        if (f.exists()) f.delete();
        if (!tmp.renameTo(f)) return;
        Store.putRaw(c, "dhikr_sync_ts", String.valueOf(System.currentTimeMillis()));
        if (hisn > 0) WBase.refreshAll(c);
    }

    // ------------------------------------------------------------------ Hisn al-Muslim

    private static int hisn(JSONArray out) throws Exception {
        JSONObject idx = json(HISN);
        JSONArray chapters = idx.getJSONArray(idx.keys().next());
        int added = 0;
        for (int i = 0; i < chapters.length(); i++) {
            JSONObject ch = chapters.getJSONObject(i);
            String title = clean(ch.optString("TITLE"));
            String url = ch.optString("TEXT").replace("http://", "https://");
            if (title.isEmpty() || url.isEmpty()) continue;
            JSONObject o;
            try {
                o = json(url);
            } catch (Exception e) {
                continue;
            }
            JSONArray a = o.getJSONArray(o.keys().next());
            String tags = tagsOf(title);
            for (int j = 0; j < a.length(); j++) {
                JSONObject z = a.getJSONObject(j);
                String t = clean(z.optString("ARABIC_TEXT"));
                if (t.length() < 8 || t.length() > 520) continue;
                JSONObject it = new JSONObject();
                it.put("k", isDua(t) ? "D" : "A");
                it.put("g", tags);
                it.put("r", Math.max(1, z.optInt("REPEAT", 1)));
                it.put("s", "\u062D\u0635\u0646 \u0627\u0644\u0645\u0633\u0644\u0645 \u2014 " + shorten(title));
                it.put("t", t);
                out.put(it);
                added++;
            }
        }
        return added;
    }

    private static boolean isDua(String t) {
        String b = t.replaceAll("[\\u064B-\\u0652\\u0670\\u0640]", "");
        return b.startsWith("\u0627\u0644\u0644\u0647\u0645") || b.startsWith("\u0631\u0628\u0646\u0627") || b.startsWith("\u0631\u0628 ")
                || b.startsWith("\u064A\u0627 ") || b.startsWith("\u0627\u0644\u0644\u0651\u0647\u0645");
    }

    /** Topic tags guessed from the chapter title (the text is Arabic; keywords are written in escapes to survive any editor encoding). */
    private static String tagsOf(String title) {
        String b = title.replaceAll("[\\u064B-\\u0652\\u0670\\u0640]", "");
        StringBuilder g = new StringBuilder("general");
        add(g, b, "morning,evening", "\u0627\u0644\u0635\u0628\u0627\u062D", "\u0627\u0644\u0645\u0633\u0627\u0621");
        add(g, b, "sleep", "\u0627\u0644\u0646\u0648\u0645", "\u0627\u0644\u0641\u0632\u0639");
        add(g, b, "wake", "\u0627\u0644\u0627\u0633\u062A\u064A\u0642\u0627\u0638");
        add(g, b, "food", "\u0627\u0644\u0637\u0639\u0627\u0645", "\u0627\u0644\u0627\u0643\u0644");
        add(g, b, "travel", "\u0627\u0644\u0633\u0641\u0631", "\u0627\u0644\u0631\u0643\u0648\u0628");
        add(g, b, "mosque", "\u0627\u0644\u0645\u0633\u062C\u062F", "\u0627\u0644\u0627\u0630\u0627\u0646");
        add(g, b, "home", "\u0627\u0644\u0645\u0646\u0632\u0644", "\u0627\u0644\u0628\u064A\u062A");
        add(g, b, "forgive", "\u0627\u0644\u0627\u0633\u062A\u063A\u0641\u0627\u0631", "\u0627\u0644\u062A\u0648\u0628\u0629");
        add(g, b, "relief", "\u0627\u0644\u0647\u0645", "\u0627\u0644\u062D\u0632\u0646", "\u0627\u0644\u0643\u0631\u0628", "\u0627\u0644\u062F\u064A\u0646");
        add(g, b, "rizq", "\u0627\u0644\u0631\u0632\u0642");
        add(g, b, "health", "\u0627\u0644\u0645\u0631\u064A\u0636", "\u0627\u0644\u0648\u062C\u0639", "\u0627\u0644\u0631\u0642\u064A\u0629");
        add(g, b, "guidance", "\u0627\u0644\u0627\u0633\u062A\u062E\u0627\u0631\u0629", "\u0627\u0644\u0647\u062F\u0627\u064A\u0629", "\u0627\u0644\u062A\u062B\u0628\u064A\u062A");
        add(g, b, "protect", "\u0627\u0644\u062E\u0648\u0641", "\u0627\u0644\u0634\u064A\u0637\u0627\u0646", "\u0627\u0644\u062D\u0641\u0638", "\u0627\u0644\u0639\u064A\u0646");
        add(g, b, "gratitude", "\u0627\u0644\u0634\u0643\u0631", "\u0627\u0644\u062D\u0645\u062F");
        add(g, b, "family", "\u0627\u0644\u0632\u0648\u0627\u062C", "\u0627\u0644\u0645\u0648\u0644\u0648\u062F", "\u0627\u0644\u0648\u0627\u0644\u062F");
        add(g, b, "knowledge", "\u0627\u0644\u0639\u0644\u0645");
        add(g, b, "ramadan", "\u0627\u0644\u0635\u064A\u0627\u0645", "\u0627\u0644\u0635\u0627\u0626\u0645", "\u0627\u0641\u0637\u0627\u0631");
        add(g, b, "friday", "\u0627\u0644\u062C\u0645\u0639\u0629");
        return g.toString();
    }

    private static void add(StringBuilder g, String title, String tags, String... words) {
        for (String w : words) {
            if (title.contains(w)) {
                g.append(',').append(tags);
                return;
            }
        }
    }

    private static String shorten(String t) {
        return t.length() <= 40 ? t : t.substring(0, 38) + "\u2026";
    }

    // ------------------------------------------------------------------ hadith

    private static void hadith(JSONArray out) throws Exception {
        Random rnd = new Random();
        collect(out, "ara-nawawi", "\u0627\u0644\u0623\u0631\u0628\u0639\u0648\u0646 \u0627\u0644\u0646\u0648\u0648\u064A\u0629", 330);
        for (int i = 0; i < 3; i++) {
            try {
                collect(out, "ara-bukhari/sections/" + (1 + rnd.nextInt(97)), "\u0635\u062D\u064A\u062D \u0627\u0644\u0628\u062E\u0627\u0631\u064A", 260);
            } catch (Exception ignored) {
            }
            try {
                collect(out, "ara-muslim/sections/" + (1 + rnd.nextInt(56)), "\u0635\u062D\u064A\u062D \u0645\u0633\u0644\u0645", 260);
            } catch (Exception ignored) {
            }
        }
    }

    private static void collect(JSONArray out, String path, String book, int maxLen) throws Exception {
        JSONArray a = json(HADITH + path + ".json").getJSONArray("hadiths");
        int kept = 0;
        for (int i = 0; i < a.length() && kept < 40; i++) {
            JSONObject h = a.getJSONObject(i);
            String t = clean(h.optString("text"));
            if (t.length() < 20 || t.length() > maxLen) continue;
            // narrations that still carry the chain of narrators read badly on a widget
            if (t.contains("\u062D\u062F\u062B\u0646\u0627") || t.contains("\u0623\u062E\u0628\u0631\u0646\u0627") || t.contains("\u062D\u062F\u062B\u0646\u064A")) continue;
            JSONObject it = new JSONObject();
            it.put("k", "Q");
            it.put("g", "general");
            it.put("r", 1);
            it.put("s", book + " \u00B7 " + h.optInt("hadithnumber", 0));
            it.put("t", t);
            out.put(it);
            kept++;
        }
    }

    // ------------------------------------------------------------------ helpers

    private static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("<[^>]*>", " ").replace("\uFEFF", "").replaceAll("\\s+", " ").trim();
    }

    private static JSONObject json(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "ClockStudio/1.0");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } finally {
            c.disconnect();
        }
        return new JSONObject(out.toString("UTF-8").replace("\uFEFF", ""));
    }
}
