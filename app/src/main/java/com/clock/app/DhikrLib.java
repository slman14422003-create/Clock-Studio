package com.clock.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Library of duas, adhkar and sayings used by the dhikr widget and the Azkar screen.
 *
 * Three sources are merged: the built-in list (assets/dhikr/lib.txt: Quran, Sahih al-Bukhari and Muslim, the Sunan, Hisn al-Muslim),
 * the online list that {@link DhikrSync} downloads from hisnmuslim.com and the hadith API, and the lines the user typed himself.
 */
final class DhikrLib {
    private DhikrLib() {
    }

    static final char DUA = 'D', DHIKR = 'A', QUOTE = 'Q', MINE = 'M';
    /** Topic keys, in the order of the string array dhikr_topics (index 0 = everything). */
    static final String[] TOPICS = {"", "morning", "evening", "sleep", "forgive", "protect", "rizq", "relief", "guidance", "knowledge",
            "health", "gratitude", "family", "travel", "friday", "ramadan"};

    static final class Item {
        char kind;
        String tags = "";
        int repeat = 1;
        String source = "";
        String text = "";
        boolean quran;
        boolean online;

        boolean has(String tag) {
            return tags.contains(tag);
        }

        /** Text as shown in the widget: Quranic text gets the ornate brackets. */
        String display() {
            return quran ? "\uFD3F" + text + "\uFD3E" : text;
        }

        /** Source line, with the repeat count when the dhikr is recited more than once. */
        String sourceLine() {
            String s = source == null ? "" : source;
            if (repeat > 1) s = (s.isEmpty() ? "" : s + "  \u00B7  ") + "\u00D7 " + (Lang.isAr() ? QuranData.ar(repeat) : String.valueOf(repeat));
            return s;
        }

        String shareText() {
            String s = display();
            String src = sourceLine();
            if (!src.isEmpty()) s += "\n\u2014 " + src;
            return s;
        }
    }

    private static List<Item> builtIn;
    private static List<Item> online;
    private static long onlineStamp = -1;

    static synchronized List<Item> builtIn(Context c) {
        if (builtIn != null) return builtIn;
        List<Item> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getAssets().open("dhikr/lib.txt"), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] p = line.split("\\|", 5);
                if (p.length < 5) continue;
                Item it = new Item();
                it.kind = p[0].charAt(0);
                it.tags = p[1];
                it.quran = p[1].contains("q");
                try {
                    it.repeat = Math.max(1, Integer.parseInt(p[2].trim()));
                } catch (Exception ignored) {
                }
                it.source = p[3];
                it.text = p[4];
                out.add(it);
            }
        } catch (Exception ignored) {
        }
        builtIn = out;
        return out;
    }

    static File onlineFile(Context c) {
        return new File(c.getFilesDir(), "dhikr_online.json");
    }

    /** Items downloaded by {@link DhikrSync}; empty until the first successful synchronisation. */
    static synchronized List<Item> online(Context c) {
        File f = onlineFile(c);
        long stamp = f.exists() ? f.lastModified() : 0;
        if (online != null && stamp == onlineStamp) return online;
        List<Item> out = new ArrayList<>();
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[(int) f.length()];
                int n = 0;
                while (n < b.length) {
                    int r = in.read(b, n, b.length - n);
                    if (r < 0) break;
                    n += r;
                }
                JSONArray a = new JSONArray(new String(b, 0, n, "UTF-8"));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Item it = new Item();
                    it.kind = o.optString("k", "A").charAt(0);
                    it.tags = o.optString("g", "general");
                    it.repeat = Math.max(1, o.optInt("r", 1));
                    it.source = o.optString("s", "");
                    it.text = o.optString("t", "");
                    it.quran = o.optBoolean("q", false);
                    it.online = true;
                    if (!it.text.isEmpty()) out.add(it);
                }
            } catch (Exception ignored) {
            }
        }
        online = out;
        onlineStamp = stamp;
        return out;
    }

    /** Lines the user wrote himself (one per line), stored under the key dhikr_mine. */
    static List<Item> mine(Context c) {
        List<Item> out = new ArrayList<>();
        String raw = Store.raw(c, "dhikr_mine");
        if (raw == null) return out;
        for (String l : raw.split("\n")) {
            l = l.trim();
            if (l.isEmpty()) continue;
            Item it = new Item();
            it.kind = MINE;
            it.tags = "general";
            it.text = l;
            it.source = c.getString(R.string.dhikr_mine_src);
            out.add(it);
        }
        return out;
    }

    static int bit(char kind) {
        switch (kind) {
            case DUA: return WCfg.K_DUA;
            case DHIKR: return WCfg.K_DHIKR;
            case QUOTE: return WCfg.K_QUOTE;
            default: return WCfg.K_MINE;
        }
    }

    /** Every item of the given kinds (bit mask) and topic ("" = all topics). Built-in items come first, then online ones. */
    static List<Item> pool(Context c, int kinds, String topic) {
        List<Item> out = new ArrayList<>();
        List<List<Item>> src = new ArrayList<>();
        src.add(builtIn(c));
        src.add(online(c));
        src.add(mine(c));
        for (List<Item> l : src) {
            for (Item it : l) {
                if ((kinds & bit(it.kind)) == 0) continue;
                if (!topic.isEmpty() && !it.has(topic)) continue;
                out.add(it);
            }
        }
        return out;
    }

    /** Verses short enough for the verse widget when the Quran text has not been downloaded yet. */
    static List<Item> verses(Context c) {
        List<Item> out = new ArrayList<>();
        for (Item it : builtIn(c)) if (it.quran && it.kind == QUOTE && it.text.length() <= 130 && !it.source.contains("\u2014")) out.add(it);
        return out;
    }

    /** Hour boundaries at which the "smart" mode switches between morning, day, evening and night. */
    private static final int[] BOUNDS = {3, 11, 15, 22};

    static long nextTimeBoundary(long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        for (int h : BOUNDS) {
            if (cal.get(Calendar.HOUR_OF_DAY) < h) {
                cal.set(Calendar.HOUR_OF_DAY, h);
                cal.set(Calendar.MINUTE, 0);
                cal.set(Calendar.SECOND, 0);
                return cal.getTimeInMillis();
            }
        }
        cal.add(Calendar.DAY_OF_YEAR, 1);
        cal.set(Calendar.HOUR_OF_DAY, BOUNDS[0]);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        return cal.getTimeInMillis();
    }

    /** Topic chosen by the smart mode at the given moment: morning adhkar, evening adhkar, sleep, Friday, or none. */
    static String smartTopic(long now) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        int h = cal.get(Calendar.HOUR_OF_DAY);
        if (h >= 3 && h < 11) return "morning";
        if (h >= 15 && h < 22) return "evening";
        if (h >= 22 || h < 3) return "sleep";
        if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) return "friday";
        return "";
    }

    private static long mix(long x) {
        x ^= x >>> 33;
        x *= 0xff51afd7ed558ccdL;
        x ^= x >>> 33;
        x *= 0xc4ceb9fe1a85ec53L;
        x ^= x >>> 33;
        return x;
    }

    private static int gcd(int a, int b) {
        return b == 0 ? a : gcd(b, a % b);
    }

    /** Rough number of text lines and the biggest font size (sp) at which the item fits a box of w x h dp. */
    static int fitSp(String text, float w, float h) {
        if (w <= 0 || h <= 0) return 18;
        for (int sp = 24; sp >= 9; sp--) {
            float perLine = Math.max(1f, w / (sp * 0.50f));
            int lines = (int) Math.ceil(text.length() / (perLine * 0.9f));
            if (lines * sp * 1.55f <= h) return sp;
        }
        return 8;
    }

    /**
     * Item to show now. The order is a full cycle through the pool (no repeats until everything was shown) that is different for
     * every widget, and the position advances with the time (according to the frequency) and with every tap on "next".
     * Items too long for a small widget are skipped.
     *
     * @param boxW widget text area in dp, boxH likewise; 0 when unknown
     */
    static Item pick(Context c, WCfg cfg, int id, int offset, float boxW, float boxH) {
        long now = System.currentTimeMillis();
        int kinds = cfg.dKinds;
        String topic = cfg.dTopic > 0 && cfg.dTopic < TOPICS.length ? TOPICS[cfg.dTopic] : "";
        List<Item> pool = null;
        if (cfg.dTimed && topic.isEmpty() && (kinds & (WCfg.K_DUA | WCfg.K_DHIKR)) != 0) {
            String t = smartTopic(now);
            if (!t.isEmpty()) {
                pool = pool(c, kinds | WCfg.K_DHIKR, t);
                if (pool.isEmpty()) pool = null;
            }
        }
        if (pool == null) pool = pool(c, kinds, topic);
        if (pool.isEmpty()) return null;
        int n = pool.size();
        long seed = mix(id * 7919L + 17);
        int start = (int) Math.floorMod(seed, (long) n);
        int step = 1;
        if (n > 2) {
            step = 1 + (int) Math.floorMod(mix(seed + 1), (long) (n - 1));
            while (gcd(step, n) != 1) step = step % (n - 1) + 1;
        }
        long k = cfg.period(now) + offset;
        Item fallback = null;
        for (int t = 0; t < 24; t++) {
            long pos = Math.floorMod(start + step * (k + t), (long) n);
            Item it = pool.get((int) pos);
            if (fallback == null) fallback = it;
            if (boxW <= 0 || fitSp(it.display(), boxW, boxH) >= 12) return it;
        }
        return fallback;
    }
}
