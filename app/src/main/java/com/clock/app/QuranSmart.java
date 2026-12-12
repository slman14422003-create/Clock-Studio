package com.clock.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TimeZone;

/**
 * On-device verse suggestions (no account, no key, no server).
 *
 * 1. Topics: every topic has a hand-picked list of verses, so the verse that comes up is really about the topic and
 *    works with no internet at all.
 * 2. Free text: the sentence the person types is understood through a dictionary of everyday and dialect words
 *    (also stems of the topic words) and mapped to the closest topics. If nothing matches, the text of every verse and
 *    its explanation (Tafseer al-Muyassar, downloaded once when a connection exists) is searched as a fallback.
 * 3. Occasions: Friday (verses about sending prayers on the Prophet), Ramadan, the last ten nights, the first days of
 *    Dhul Hijjah, Arafah and the two Eids get their own verses, and "choose for me" follows the time of day.
 * Recently suggested verses are not repeated.
 */
final class QuranSmart {
    private QuranSmart() {
    }

    private static final Random RNG = new Random();

    // ------------------------------------------------------------------ results

    static final class Res {
        final int ayah;
        /** Index in TOPICS, -1 for a free-text answer, -3 for "choose for me". */
        final int topic;
        final String label;

        Res(int ayah, int topic, String label) {
            this.ayah = ayah;
            this.topic = topic;
            this.label = label;
        }
    }

    interface Cb {
        /** The suggestion, or null when nothing fitted. Delivered on the main thread. */
        void done(Res r);
    }

    // ------------------------------------------------------------------ topics

    static final class Topic {
        final String ar, en, icon;
        final boolean gentle;
        final String[] keys;
        final int[] refs;

        Topic(String icon, String ar, String en, boolean gentle, String keys, String refs) {
            this.icon = icon;
            this.ar = ar;
            this.en = en;
            this.gentle = gentle;
            String[] k = keys.split("\\s+");
            for (int i = 0; i < k.length; i++) k[i] = QuranData.norm(k[i].replace('_', ' '));
            this.keys = k;
            this.refs = parseRefs(refs);
        }

        String label() {
            return Lang.isAr() ? ar : en;
        }
    }

    /** "2:153 94:5" -> {2153, 94005}. */
    static int[] parseRefs(String s) {
        String[] p = s.trim().split("\\s+");
        int[] out = new int[p.length];
        int n = 0;
        for (String x : p) {
            int c = x.indexOf(':');
            if (c <= 0) continue;
            try {
                out[n++] = Integer.parseInt(x.substring(0, c)) * 1000 + Integer.parseInt(x.substring(c + 1));
            } catch (NumberFormatException ignored) {
            }
        }
        return Arrays.copyOf(out, n);
    }

    static final Topic[] TOPICS = {
            new Topic("\u26F0\uFE0F", "الصبر والثبات", "Patience & steadfastness", true,
                    "صبر اصبر صابر صابرين تصبر ثبت تثبيت يثبت بلاء ابتلاء نبلو مصيبه اصابتهم احتمل",
                    "2:153 2:155 2:156 2:45 39:10 3:200 3:146 8:46 16:127 11:115 40:55 20:130 52:48 103:3 42:43"),
            new Topic("\uD83D\uDD4A\uFE0F", "الطمأنينة وزوال القلق", "Peace & relief from worry", true,
                    "تطمئن اطمئنان سكينه امن لا_تخف لا_تحزن خوف حزن يحزنون هم_يحزنون ضيق ينشرح صدر",
                    "13:28 94:5 94:6 94:1 10:62 41:30 93:3 93:5 20:46 3:139 48:4 57:23 9:51 64:11"),
            new Topic("\uD83C\uDF3E", "الرزق والفرج", "Provision & relief", true,
                    "رزق يرزق رازق فرج مخرج يسر ييسر تيسير فضل بركه يغنيهم كفايه سعه",
                    "65:3 11:6 51:22 51:58 34:39 29:60 71:10 71:11 71:12 42:19 67:21 94:5 94:6"),
            new Topic("\uD83E\uDD0D", "التوكل على الله", "Trusting Allah", true,
                    "توكل يتوكل توكلت حسبي حسبنا كفي وكيل فوض اعتصم",
                    "65:3 9:129 25:58 39:36 11:123 64:13 33:3 3:173 14:12"),
            new Topic("\uD83C\uDF27\uFE0F", "التوبة والمغفرة", "Repentance & forgiveness", true,
                    "توبه تاب توبوا استغفر استغفار مغفره يغفر غفور ذنوب ذنب رجع عفو تواب",
                    "39:53 4:110 11:90 15:49 7:23 2:222 66:8 42:25 20:82 5:39"),
            new Topic("\uD83C\uDF38", "الشكر والنعم", "Gratitude & blessings", true,
                    "شكر اشكر شاكر شكور نعمه نعم حمد الحمد فضل",
                    "14:7 2:152 16:18 93:11 55:13 2:172 39:66"),
            new Topic("\uD83E\uDD32", "الدعاء والاستجابة", "Supplication", true,
                    "دعاء ادع ادعوني دعوه يجيب استجاب مجيب قريب سال ربنا",
                    "2:186 40:60 27:62 7:55 2:201 3:8 20:25 20:26 21:83 25:74 14:40 14:41 18:10 28:24 17:80 23:118"),
            new Topic("\uD83D\uDC9A", "رحمة الله وسعتها", "Allah's mercy", true,
                    "رحمه رحمتي رحيم رحمن رووف لطيف ودود حليم",
                    "12:87 15:56 21:107 33:43 57:9 9:128 19:96 1:3 39:53"),
            new Topic("\uD83D\uDD4C", "التقوى والإخلاص", "Piety & sincerity", true,
                    "تقوي اتقوا يتق متقين خشيه يخشي اخلاص مخلصين مراقبه",
                    "3:102 8:29 65:4 98:5 39:11 39:2 6:162 33:70 16:128"),
            new Topic("\uD83C\uDF05", "الأمل وحسن الظن بالله", "Hope & good expectations", true,
                    "امل رجاء يرجو لا_تقنطوا بشري بشر يبشر خير حسن_الظن خيرا",
                    "39:53 12:87 15:56 94:5 94:6 93:5 3:139 2:216 9:51 21:88 18:30"),
            new Topic("\uD83D\uDCD6", "العلم والتفكر", "Knowledge & reflection", false,
                    "علم يعلم العلماء تفكر يتفكرون عقل يعقلون تدبر يتدبرون اياتنا عبره اولي_الالباب",
                    "20:114 39:9 96:1 96:3 96:4 96:5 3:190 47:24 29:43 38:29 35:28 2:269 16:78 2:32"),
            new Topic("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", "بر الوالدين والأسرة", "Parents & family", true,
                    "والدين والدين والده ابويه احسانا اهل زوج ازواج ازواجكم اولاد ذريه ذرياتنا مودة",
                    "30:21 17:24 25:74 14:41 19:14 20:132 3:38"),
            new Topic("\u2696\uFE0F", "الأخلاق والعدل والإحسان", "Character, justice & kindness", true,
                    "عدل اعدلوا قسط احسان محسنين صدق صادقين امانه كظم الغيظ عفو صفح حسنه",
                    "16:90 3:134 41:34 7:199 17:53 25:63 31:18 33:70 49:10 4:86 28:77"),
            new Topic("\uD83C\uDF0C", "الآخرة والاستعداد لها", "The Hereafter", false,
                    "اخره جنه جنات حساب القيامه بعث لقاء_ربهم يوم_الدين ميزان",
                    "3:185 99:7 99:8 18:46 29:64 87:17 3:133 2:281 31:8 18:107 18:110 40:39"),
            new Topic("\uD83D\uDCAA", "القوة والعزيمة والنصر", "Strength & determination", true,
                    "قوه قووا عزم جاهد جهاد نصر ينصركم غلبه ثبات لا_تهنوا",
                    "3:139 47:7 8:46 3:160 29:69 94:7 94:8 53:39 18:30 30:47 40:51"),
            new Topic("\uD83E\uDE7A", "الشفاء والعافية", "Healing & wellbeing", true,
                    "شفاء يشفي شفا مرض عافيه ضر كشف يكشف الضر",
                    "26:80 17:82 10:57 21:83 6:17 10:107"),
            new Topic("\uD83D\uDD6F\uFE0F", "العزاء والموت", "Comfort & loss", true,
                    "موت وفاه راجعون فراق فقد فناء كل_نفس_ذائقه",
                    "2:156 2:157 3:185 55:26 55:27 21:35 89:27 89:28 89:29 89:30 29:57 3:169"),
            new Topic("\uD83E\uDDED", "الهداية والثبات على الطريق", "Guidance & staying on the path", true,
                    "هدايه هدي اهدنا صراط مستقيم استقامه ضلال هدى",
                    "1:6 1:7 3:8 41:30 29:69 6:153 47:17 20:82 64:11 18:13 2:2"),
            new Topic("\uD83C\uDF24\uFE0F", "كظم الغيظ والعفو", "Anger & forgiving others", true,
                    "غضب غيظ كظم عفو صفح اصفح تسامح انتقام",
                    "3:134 7:199 42:43 15:85 41:34 42:40 64:14"),
            new Topic("\uD83D\uDCFF", "الصلاة والذكر", "Prayer & remembrance", true,
                    "صلاه اقم الصلاه ذكر اذكروا تسبيح سبح قيام قانتين",
                    "2:45 2:238 20:14 33:41 33:42 13:28 2:152 11:114 29:45 7:205 62:10"),
            new Topic("\uD83C\uDFAF", "التيسير والتوفيق", "Ease & success", true,
                    "يسر تيسير توفيق نجاح فتح فتحا مقاليد",
                    "20:25 20:26 20:27 20:28 94:5 94:6 65:4 28:24 18:10 87:8 92:7 17:80"),
    };

    // ------------------------------------------------------------------ everyday / dialect words -> topics

    private static final Map<String, int[]> WORDS = new HashMap<>();

    static {
        String[][] m = {
                {"0", "صبر تعب تعبان تعبت بلاء ابتلاء مصيبه مصايب وجع اوجاع ظلم ظلموني مشاكل مشكله ضغوط ضغط ضاغط صعب صعوبه مرهق ارهاق ملل زهقان زهقت طفح"},
                {"1", "خايف خوف خوفي قلق قلقان قلقه توتر متوتر ضيق ضايق ضايقني حزين زعلان حزن وحده وحيد اكتئاب كئيب هم هموم همي خنقه مخنوق تضايق مضايق ارق اوهام وسواس رهبه فزع بكي ابكي"},
                {"2", "رزق فقر ديون دين ديني شغل وظيفه عمل مال فلوس بطاله عاطل ضائقه محتاج مديون قرض ازمه فاتوره ايجار راتب"},
                {"3", "توكل مستقبل نتيجه نتايج سفر مجهول غدا بكره مصير"},
                {"4", "ذنب ذنوب غلط معصيه اخطات اخطاء ندم ندمان تبت توبه استغفر عاصي مذنب كبيره"},
                {"5", "شكر نعمه نعم حمد حمدلله سعيد فرحان فرح ممتن امتنان الحمدلله"},
                {"6", "دعاء ادعو دعا ادعي استجابه استجاب مجيب"},
                {"7", "رحمه رحيم مسامحه سماح غفران"},
                {"8", "تقوي اخلاص خشوع ايمان التزام"},
                {"9", "امل تفاؤل تفاءل بشري يأس ياس محبط احباط قنوط"},
                {"10", "علم تعلم دراسه ادرس مذاكره تفكر تدبر تعليم معرفه"},
                {"11", "اهل والدين ماما بابا ام امي اب ابي زوجه زوجي زوجتي ولد اولاد ابني بنتي اسره بيت عائله ذريه ابناء تربيه"},
                {"12", "عدل اخلاق صدق امانه كذب نميمه غيبه حسد حقد كره"},
                {"13", "اخره جنه نار حساب قيامه فردوس"},
                {"14", "قوه عزيمه همه نصر تحدي تحفيز دافع كسل كسلان خمول اجتهاد نشاط اصرار ارادة"},
                {"15", "مريض مرض شفاء عافيه صحه صحتي سرطان عمليه مستشفي علاج الم"},
                {"16", "ميت موت وفاه فقد فراق توفي توفي رحل مات عزاء فقدت"},
                {"17", "هدايه ضايع تايه ضياع حيره حيران ضلال طريق صراط استقامه"},
                {"18", "غضب غضبان عصبي عصبيه عصبيت انتقام ثار قهر اسامح سامح عفو صفح"},
                {"19", "صلاه اصلي صلاتي ذكر اذكار تسبيح قيام تهجد فجر"},
                {"20", "امتحان امتحانات اختبار مقابله قرار استخاره توفيق تيسير نجاح تخرج رسوب مشروع"}
        };
        Map<String, Set<Integer>> tmp = new HashMap<>();
        for (String[] row : m) {
            int idx = Integer.parseInt(row[0]);
            for (String w : row[1].split("\\s+")) {
                String k = QuranData.norm(w);
                Set<Integer> s = tmp.get(k);
                if (s == null) {
                    s = new HashSet<>();
                    tmp.put(k, s);
                }
                s.add(idx);
            }
        }
        for (Map.Entry<String, Set<Integer>> e : tmp.entrySet()) {
            int[] a = new int[e.getValue().size()];
            int i = 0;
            for (int x : e.getValue()) a[i++] = x;
            WORDS.put(e.getKey(), a);
        }
    }

    // ------------------------------------------------------------------ occasions

    static final class Occ {
        final String ar, en, noteAr, noteEn;
        final int[] refs;

        Occ(String ar, String en, String noteAr, String noteEn, String refs) {
            this.ar = ar;
            this.en = en;
            this.noteAr = noteAr;
            this.noteEn = noteEn;
            this.refs = parseRefs(refs);
        }

        String title() {
            return Lang.isAr() ? ar : en;
        }

        String note() {
            return Lang.isAr() ? noteAr : noteEn;
        }
    }

    // 33:56 is the verse about sending prayers on the Prophet; it comes up on every other Friday.
    private static final Occ FRIDAY = new Occ("آية الجمعة", "Friday's verse",
            "يوم الجمعة \u2014 أكثر من الصلاة على النبي \uFDFA", "Friday \u2014 send many prayers upon the Prophet \uFDFA",
            "33:56 62:9 33:56 33:43 33:56 62:10 33:56 18:46");
    private static final Occ RAMADAN = new Occ("آية رمضان", "Ramadan verse",
            "شهر رمضان المبارك", "The blessed month of Ramadan", "2:183 2:186 39:53 3:133 97:1 44:3");
    private static final Occ QADR = new Occ("آية العشر الأواخر", "Last ten nights",
            "العشر الأواخر \u2014 تحرَّ ليلة القدر", "The last ten nights \u2014 look for Laylat al-Qadr", "97:1 97:2 97:3 97:4 97:5 44:3 2:186");
    private static final Occ HIJJA = new Occ("آية عشر ذي الحجة", "First days of Dhul Hijjah",
            "العشر الأوائل من ذي الحجة \u2014 أكثر من الذكر", "The first ten days of Dhul Hijjah \u2014 increase in remembrance",
            "89:1 89:2 22:32 22:37");
    private static final Occ ARAFAH = new Occ("آية يوم عرفة", "Day of Arafah",
            "يوم عرفة \u2014 أكثر من الدعاء", "The day of Arafah \u2014 make plenty of du\u02BFa\u02BE", "2:199 39:53");
    private static final Occ EID_FITR = new Occ("آية العيد", "Eid verse",
            "عيدكم مبارك", "Eid Mubarak", "10:58 87:14 87:15");
    private static final Occ EID_ADHA = new Occ("آية العيد", "Eid verse",
            "عيدكم مبارك", "Eid Mubarak", "108:1 108:2 22:37 87:14");

    private static final int[] MORNING = parseRefs("30:17 30:18 7:205 93:1 93:2 6:96 94:5 11:114");
    private static final int[] NOON = parseRefs("2:238 62:10 2:45 20:14 33:41");
    private static final int[] EVENING = parseRefs("30:17 30:18 33:42 2:152 13:28 7:205");
    private static final int[] NIGHT = parseRefs("2:255 2:285 25:47 78:10 78:11 93:2");
    private static final int[] LATE = parseRefs("73:6 51:17 51:18 25:64 39:9 76:26 17:79");

    /** Today's number in the device's own time zone (a UTC day would roll over at 3 a.m. in much of the Arab world). */
    static long today() {
        long now = System.currentTimeMillis();
        return (now + TimeZone.getDefault().getOffset(now)) / 86400000L;
    }

    private static boolean friday() {
        return Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY;
    }

    /** {month (0 = Muharram), day} of the Hijri date, or null when it cannot be worked out. */
    private static int[] hijri() {
        try {
            android.icu.util.IslamicCalendar ic = new android.icu.util.IslamicCalendar();
            ic.setCalculationType(android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA);
            return new int[]{ic.get(android.icu.util.Calendar.MONTH), ic.get(android.icu.util.Calendar.DAY_OF_MONTH)};
        } catch (Throwable t) {
            return null;
        }
    }

    /** The special day today is, or null for an ordinary day. */
    static Occ occasion() {
        int[] h = hijri();
        if (h != null) {
            if (h[0] == 9 && h[1] == 1) return EID_FITR;
            if (h[0] == 11 && h[1] == 10) return EID_ADHA;
            if (h[0] == 11 && h[1] == 9) return ARAFAH;
            if (h[0] == 8 && h[1] >= 21) return QADR;
        }
        if (friday()) return FRIDAY;
        if (h != null) {
            if (h[0] == 8) return RAMADAN;
            if (h[0] == 11 && h[1] <= 8) return HIJJA;
        }
        return null;
    }

    /** Verse of the day for a special day: stable for the whole day, or -1 for an ordinary day. */
    static int occasionVerse(QuranData d) {
        try {
            Occ o = occasion();
            if (o == null || o.refs.length == 0) return -1;
            int idx = resolve(d, o.refs[(int) Math.floorMod(today(), (long) o.refs.length)]);
            return idx;
        } catch (Throwable t) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ public

    /** Picks a verse for a topic (topic >= 0) or for a sentence typed by the person (topic < 0). Result arrives on the main thread. */
    static void pick(Context c, final QuranData d, final int topic, final String free, final Cb cb) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            Res res = null;
            try {
                if (topic >= 0 && topic < TOPICS.length) {
                    int a = choose(app, d, TOPICS[topic].refs, d.dailyVerse(), true);
                    if (a >= 0) res = new Res(a, topic, TOPICS[topic].label());
                } else {
                    res = fromText(app, d, free);
                }
            } catch (Throwable ignored) {
            }
            final Res out = res;
            MAIN.post(() -> cb.done(out));
        }, "quran-smart").start();
    }

    /** "Choose for me": the verse of the special day if there is one, otherwise a verse that suits the time of day. */
    static Res smart(Context c, QuranData d) {
        final Context app = c.getApplicationContext();
        try {
            Occ o = occasion();
            int[] refs;
            String label;
            if (o != null) {
                refs = o.refs;
                label = o.title();
            } else {
                int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                if (h < 4) {
                    refs = LATE;
                    label = Lang.isAr() ? "آية آخر الليل" : "A late-night verse";
                } else if (h < 11) {
                    refs = MORNING;
                    label = Lang.isAr() ? "آية الصباح" : "A morning verse";
                } else if (h < 16) {
                    refs = NOON;
                    label = Lang.isAr() ? "آية الظهيرة" : "An afternoon verse";
                } else if (h < 20) {
                    refs = EVENING;
                    label = Lang.isAr() ? "آية المساء" : "An evening verse";
                } else {
                    refs = NIGHT;
                    label = Lang.isAr() ? "آية الليل" : "A night verse";
                }
            }
            int a = choose(app, d, refs, d.dailyVerse(), true);
            return a < 0 ? null : new Res(a, -3, label);
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------ choosing

    private static int resolve(QuranData d, int ref) {
        int s = ref / 1000, a = ref % 1000;
        if (s < 1 || s > QuranData.SURAHS || a < 1) return -1;
        QuranData.Surah sr = d.surahs[s];
        if (sr == null || a > sr.ayahs) return -1;
        int idx = sr.first + a - 1;
        return idx >= 0 && idx < QuranData.AYAHS ? idx : -1;
    }

    private static int choose(Context app, QuranData d, int[] refs, int exclude, boolean useRecent) {
        Set<Integer> recent = useRecent ? recent(app) : new HashSet<Integer>();
        List<Integer> fresh = new ArrayList<>();
        List<Integer> any = new ArrayList<>();
        for (int r : refs) {
            int idx = resolve(d, r);
            if (idx < 0 || idx == exclude || any.contains(idx)) continue;
            any.add(idx);
            if (!recent.contains(idx)) fresh.add(idx);
        }
        List<Integer> pool = fresh.isEmpty() ? any : fresh;
        if (pool.isEmpty()) return -1;
        int pick = pool.get(RNG.nextInt(pool.size()));
        if (useRecent) remember(app, pick);
        return pick;
    }

    // ------------------------------------------------------------------ free text

    private static final String[] DEF = {"وال", "فال", "بال", "كال", "لل", "ال"};

    private static String stripDef(String w) {
        for (String p : DEF) {
            if (w.startsWith(p) && w.length() - p.length() >= 3) return w.substring(p.length());
        }
        return w;
    }

    /** The word as typed, without the article, and without a one-letter prefix (and, wa, bi, li). */
    private static Set<String> forms(String w) {
        Set<String> s = new LinkedHashSet<>();
        s.add(w);
        String d = stripDef(w);
        s.add(d);
        for (String x : new String[]{w, d}) {
            if (x.length() >= 4 && "وفبلك".indexOf(x.charAt(0)) >= 0) s.add(x.substring(1));
        }
        return s;
    }

    private static Res fromText(Context app, QuranData d, String free) {
        String text = free == null ? "" : free.trim();
        if (text.isEmpty()) return null;
        int[] votes = new int[TOPICS.length];
        List<String> toks = new ArrayList<>();
        for (String raw : QuranData.norm(text).split("[^\\p{L}]+")) {
            if (raw.length() < 2) continue;
            toks.add(raw);
            int[] tv = new int[TOPICS.length];
            for (String f : forms(raw)) {
                int[] t = WORDS.get(f);
                if (t != null) for (int x : t) tv[x] = Math.max(tv[x], 3);
                for (int i = 0; i < TOPICS.length; i++) {
                    if (tv[i] >= 3) continue;
                    for (String k : TOPICS[i].keys) {
                        if (k.length() >= 3 && k.indexOf(' ') < 0 && (f.equals(k) || f.startsWith(k))) {
                            tv[i] = Math.max(tv[i], 2);
                            break;
                        }
                    }
                }
            }
            for (int i = 0; i < votes.length; i++) votes[i] += tv[i];
        }
        int best = 0;
        for (int v : votes) best = Math.max(best, v);
        int cur = d.dailyVerse();
        if (best >= 2) {
            List<Integer> top = new ArrayList<>();
            for (int i = 0; i < votes.length; i++) if (votes[i] == best) top.add(i);
            List<Integer> refs = new ArrayList<>();
            StringBuilder label = new StringBuilder();
            for (int k = 0; k < top.size() && k < 2; k++) {
                Topic t = TOPICS[top.get(k)];
                for (int r : t.refs) refs.add(r);
                if (k > 0) label.append(" \u00B7 ");
                label.append(t.label());
            }
            int[] arr = new int[refs.size()];
            for (int i = 0; i < arr.length; i++) arr[i] = refs.get(i);
            int a = choose(app, d, arr, cur, true);
            if (a >= 0) return new Res(a, top.get(0), label.toString());
        }
        // Nothing in the dictionary: look for the typed words in the verses and their explanation.
        int a = scoreText(app, d, toks, cur);
        if (a >= 0) return new Res(a, -1, text);
        int[] calm = TOPICS[1].refs;
        a = choose(app, d, calm, cur, true);
        return a < 0 ? null : new Res(a, 1, Lang.isAr() ? "آية تطمئن القلب" : "A verse for your heart");
    }

    // ------------------------------------------------------------------ text search fallback

    /** Words that make a verse a poor answer to a comforting request. */
    private static final String[] HARSH = {"عذاب", "جحيم", "سعير", "اليم", "لعنه", "هلاك", "اهلكنا", "كفروا", "خسر", "شديد العقاب", "النار", "جهنم", "غضب"};
    private static final String[] HARSH_N = new String[HARSH.length];

    static {
        for (int i = 0; i < HARSH.length; i++) HARSH_N[i] = QuranData.norm(HARSH[i]);
    }

    private static final String FILE = "muyassar_full.json";
    private static final String URL_ALL = "https://api.alquran.cloud/v1/quran/ar.muyassar";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile String[][] words;
    private static volatile long failAt;

    private static int scoreText(Context app, QuranData d, List<String> toks, int exclude) {
        List<String> ks = new ArrayList<>();
        for (String t : toks) {
            String st = stripDef(t);
            if (st.length() >= 3 && !ks.contains(st)) ks.add(st);
        }
        if (ks.isEmpty()) return -1;
        String[][] tafsir = loadWords(app);
        String[] harsh = new String[HARSH_N.length];
        for (int i = 0; i < harsh.length; i++) harsh[i] = HARSH_N[i].indexOf(' ') > 0 ? HARSH_N[i] : stripDef(HARSH_N[i]);
        List<int[]> top = new ArrayList<>();
        for (int i = 0; i < QuranData.AYAHS; i++) {
            int len = d.text[i].length();
            if (len > 230 || i == exclude) continue;
            String[] own = tokens(d.text[i]);
            String[] exp = tafsir == null ? new String[0] : tafsir[i];
            String ownJoined = " " + String.join(" ", own) + " ";
            String expJoined = " " + String.join(" ", exp) + " ";
            int s = 0;
            for (String k : ks) {
                if (has(own, k)) s += 4;
                if (exp.length > 0 && has(exp, k)) s += 2;
            }
            if (s == 0) continue;
            int bad = 0;
            for (String h : harsh) {
                if (ownJoined.contains(h) || expJoined.contains(h)) bad++;
            }
            s -= Math.min(bad, 3) * 4;
            if (len > 150) s -= 1;
            if (s >= 4) top.add(new int[]{s, i});
        }
        if (top.isEmpty()) return -1;
        java.util.Collections.sort(top, (a, b) -> b[0] - a[0]);
        Set<Integer> recent = recent(app);
        List<Integer> pool = new ArrayList<>();
        int best = top.get(0)[0];
        for (int[] t : top) {
            if (pool.size() >= 14) break;
            if (t[0] < Math.max(4, best - 6)) break;
            if (!recent.contains(t[1])) pool.add(t[1]);
        }
        if (pool.isEmpty()) pool.add(top.get(0)[1]);
        int pick = pool.get(RNG.nextInt(pool.size()));
        remember(app, pick);
        return pick;
    }

    private static boolean has(String[] stems, String k) {
        for (String t : stems) {
            if (t.equals(k) || t.startsWith(k) || (k.length() >= 4 && t.contains(k))) return true;
        }
        return false;
    }

    /** Normalised word stems of a text. */
    private static String[] tokens(String text) {
        String[] raw = QuranData.norm(text).split("[^\\p{L}]+");
        List<String> out = new ArrayList<>(raw.length);
        for (String r : raw) {
            if (r.length() < 2) continue;
            out.add(stripDef(r));
        }
        return out.toArray(new String[0]);
    }

    // ------------------------------------------------------------------ history

    private static Set<Integer> recent(Context c) {
        Set<Integer> s = new HashSet<>();
        try {
            String raw = Store.raw(c, "quran_suggest_recent");
            if (raw != null && !raw.isEmpty()) for (String p : raw.split(",")) s.add(Integer.parseInt(p));
        } catch (Exception ignored) {
        }
        return s;
    }

    private static void remember(Context c, int ayah) {
        List<String> l = new ArrayList<>();
        String raw = Store.raw(c, "quran_suggest_recent");
        if (raw != null && !raw.isEmpty()) l.addAll(Arrays.asList(raw.split(",")));
        l.add(String.valueOf(ayah));
        while (l.size() > 40) l.remove(0);
        Store.putRaw(c, "quran_suggest_recent", String.join(",", l));
    }

    // ------------------------------------------------------------------ explanation words

    /** The words of every verse's explanation, or null when it was not downloaded yet and there is no connection. */
    private static String[][] loadWords(Context app) {
        String[][] w = words;
        if (w != null) return w;
        synchronized (QuranSmart.class) {
            if (words != null) return words;
            File f = new File(app.getFilesDir(), FILE);
            try {
                if (!f.exists() || f.length() < 200000) {
                    // Do not hang on every request when the device is offline.
                    if (System.currentTimeMillis() - failAt < 10 * 60 * 1000L) return null;
                    download(f);
                }
                words = parse(f);
            } catch (Throwable e) {
                failAt = System.currentTimeMillis();
                f.delete();
                words = null;
            }
            return words;
        }
    }

    private static void download(File out) throws Exception {
        HttpURLConnection con = null;
        File tmp = new File(out.getParentFile(), out.getName() + ".tmp");
        try {
            con = (HttpURLConnection) new URL(URL_ALL).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(45000);
            con.setRequestProperty("User-Agent", "ClockStudio");
            if (con.getResponseCode() != 200) throw new Exception("http " + con.getResponseCode());
            try (InputStream in = con.getInputStream(); FileOutputStream fo = new FileOutputStream(tmp)) {
                byte[] buf = new byte[1 << 15];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            }
            if (tmp.length() < 200000) throw new Exception("short");
            if (out.exists()) out.delete();
            if (!tmp.renameTo(out)) throw new Exception("rename");
        } finally {
            if (con != null) con.disconnect();
            if (tmp.exists()) tmp.delete();
        }
    }

    private static String[][] parse(File f) throws Exception {
        StringBuilder sb = new StringBuilder((int) f.length());
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 1 << 16)) {
            char[] buf = new char[1 << 14];
            int r;
            while ((r = br.read(buf)) > 0) sb.append(buf, 0, r);
        }
        JSONArray surahs = new JSONObject(sb.toString()).getJSONObject("data").getJSONArray("surahs");
        String[][] out = new String[QuranData.AYAHS][];
        int g = 0;
        for (int s = 0; s < surahs.length(); s++) {
            JSONArray ay = surahs.getJSONObject(s).getJSONArray("ayahs");
            for (int a = 0; a < ay.length(); a++) {
                if (g >= QuranData.AYAHS) throw new Exception("too many");
                out[g++] = tokens(ay.getJSONObject(a).optString("text", ""));
            }
        }
        if (g != QuranData.AYAHS) throw new Exception("count " + g);
        return out;
    }
}
