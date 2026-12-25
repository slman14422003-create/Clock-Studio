package com.clock.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

public class AzkarActivity extends BaseActivity {
    private static final String ADHKAR = "https://cdn.jsdelivr.net/gh/rn0x/Adhkar-json@main/adhkar.json";
    private static final String HADITH = "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions/";
    private final String[] tabs = {"أذكار الصباح", "أذكار المساء", "أدعية", "الجمعة", "البخاري", "مسلم", "الأربعون النووية", "الإمام علي", "أبو بكر الصديق", "عمر بن الخطاب", "عثمان بن عفان", "الحسن بن علي", "الحسين بن علي", "جعفر الصادق"};
    private final ArrayList<String> all = new ArrayList<>(), shown = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private EditText search;
    private int tab, request;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(LinearLayout.LAYOUT_DIRECTION_RTL);
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < tabs.length; i++) {
            final int n = i;
            boolean isDua = i == 2 || i == 3;
            if (isDua != getIntent().getBooleanExtra("duas", false)) continue;
            row.addView(Ui.chipView(this, tabs[i], v -> open(n)));
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.addView(row);
        root.addView(hs);
        search = new EditText(this);
        search.setHint("بحث (أو اكتب اسم شخصية واضغط زر البحث)");
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, a, e) -> {
            String q = v.getText().toString().trim();
            if (!q.isEmpty() && shown.isEmpty() && !getIntent().getBooleanExtra("duas", false)) {
                search.setText("");
                person(q);
            }
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) { filter(); }
            public void afterTextChanged(Editable e) {}
        });
        root.addView(search);
        Button more = new Button(this);
        more.setText("تحميل المزيد من الأحاديث");
        more.setOnClickListener(v -> { if (tab == 4 || tab == 5) open(tab); });
        root.addView(more);
        ListView list = new ListView(this);
        adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, shown) {
            public android.view.View getView(int p, android.view.View c, android.view.ViewGroup g) {
                TextView t = (TextView) super.getView(p, c, g);
                t.setTextColor(Ui.color(AzkarActivity.this, R.color.text_primary));
                t.setTextSize(18);
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("", shown.get(i)));
            Toast.makeText(this, "تم النسخ", Toast.LENGTH_SHORT).show();
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        boolean duas = getIntent().getBooleanExtra("duas", false);
        more.setVisibility(duas ? android.view.View.GONE : android.view.View.VISIBLE);
        open(duas ? 2 : 0);
    }

    private static String bare(String s) {
        return s.replaceAll("[\\u064B-\\u065F\\u0670]", "").replaceAll("[أإآ]", "ا");
    }

    private void filter() {
        String q = bare(search.getText().toString().trim());
        shown.clear();
        for (String s : all) if (bare(s).contains(q)) shown.add(s);
        adapter.notifyDataSetChanged();
    }

    private void open(int n) {
        tab = n;
        if (n == 3) {
            ++request;
            show(Arrays.asList("أكثروا من الصلاة على النبي: اللهم صل على محمد وعلى آل محمد", "ربنا آتنا في الدنيا حسنة وفي الآخرة حسنة وقنا عذاب النار", "قراءة سورة الكهف", "تحرَّ ساعة الإجابة وادعُ فيها، وخاصة آخر ساعة بعد العصر"));
        } else if (n < 3) {
            load(ADHKAR, body -> {
                List<String> out = new ArrayList<>();
                JSONArray a = new JSONArray(body);
                for (int i = 0; i < a.length(); i++) {
                    String cat = a.getJSONObject(i).getString("category");
                    boolean ok = n == 0 ? cat.contains("الصباح") : n == 1 ? cat.contains("المساء") : !cat.contains("الصباح") && !cat.contains("المساء");
                    if (!ok) continue;
                    JSONArray items = a.getJSONObject(i).getJSONArray("array");
                    for (int k = 0; k < items.length(); k++) {
                        JSONObject o = items.getJSONObject(k);
                        out.add((n == 2 ? "【" + cat + "】\n" : "") + o.getString("text") + "\n× " + o.optInt("count", 1));
                    }
                }
                return out;
            });
        } else if (n < 7) {
            Random r = new Random();
            String url = n == 4 ? "ara-bukhari/sections/" + (1 + r.nextInt(97)) : n == 5 ? "ara-muslim/sections/" + (1 + r.nextInt(56)) : "ara-nawawi";
            load(HADITH + url + ".json", body -> {
                List<String> out = new ArrayList<>();
                JSONArray a = new JSONObject(body).getJSONArray("hadiths");
                for (int i = 0; i < a.length(); i++) {
                    String t = a.getJSONObject(i).optString("text");
                    if (!t.isEmpty()) out.add(t);
                }
                return out;
            });
        } else person(n == 7 ? "علي بن أبي طالب" : tabs[n]);
    }

    private void person(String name) {
        List<String> out = new ArrayList<>();
        String q = ".org/w/api.php?action=query&format=json&redirects=1&prop=extracts&explaintext=1&titles=" + Uri.encode(name);
        load("https://ar.wikiquote" + q, body -> {
            lines(body, "【قول منسوب】 ", out);
            try {
                lines(fetch("https://ar.wikipedia" + q), "【سيرة وأحداث】 ", out);
            } catch (IOException ignored) {
            }
            return out;
        });
    }

    private static void lines(String body, String tag, List<String> out) throws JSONException {
        JSONObject pages = new JSONObject(body).getJSONObject("query").getJSONObject("pages");
        String text = pages.getJSONObject(pages.keys().next()).optString("extract");
        for (String l : text.split("\n"))
            if (l.trim().length() > 25 && !l.startsWith("=")) out.add(tag + l.trim());
    }

    interface Parser { List<String> parse(String body) throws Exception; }

    private void load(String url, Parser parser) {
        final int id = ++request;
        show(Collections.singletonList("جارٍ التحميل..."));
        new Thread(() -> {
            List<String> result;
            try {
                result = parser.parse(fetch(url));
                if (result.isEmpty()) result = Collections.singletonList("لا توجد نتائج");
            } catch (Exception e) {
                result = Collections.singletonList("تعذر التحميل، تحقق من الإنترنت");
            }
            final List<String> r = result;
            runOnUiThread(() -> { if (id == request) show(r); });
        }).start();
    }

    private String fetch(String url) throws IOException {
        File cache = new File(getCacheDir(), "azkar_" + url.hashCode());
        if (!cache.exists()) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("User-Agent", "ClockStudio/1.0");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            try (FileOutputStream f = new FileOutputStream(cache)) {
                f.write(out.toByteArray());
            }
        }
        try (Scanner s = new Scanner(cache, "UTF-8")) {
            return s.useDelimiter("\\A").next();
        }
    }

    private void show(List<String> items) {
        all.clear();
        all.addAll(items);
        filter();
    }
}
