package com.clock.app;

import android.content.*;
import android.content.ClipboardManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.OnBackPressedCallback;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

public class AzkarActivity extends BaseActivity {
    private static final String HISN = "https://www.hisnmuslim.com/api/ar/husn_ar.json";
    private static final String HADITH = "https://cdn.jsdelivr.net/gh/fawazahmed0/hadith-api@1/editions/";

    private static class Item {
        final String text, url;
        Item(String text, String url) { this.text = text; this.url = url; }
    }

    interface Job { List<Item> run() throws Exception; }

    private final ArrayList<Item> all = new ArrayList<>(), shown = new ArrayList<>();
    private ArrayAdapter<Item> adapter;
    private EditText search;
    private boolean duas, chapters, inside;
    private int request;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        duas = getIntent().getBooleanExtra("duas", false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Header hd = new Header(this, getString(duas ? R.string.quran_duas : R.string.quran_adhkar));
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> back()), 0,
                new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        root.addView(hd);

        search = new EditText(this);
        search.setHint("ابحث: السفر، النوم، المطر...");
        search.setSingleLine(true);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setTextColor(Ui.color(this, R.color.text_primary));
        search.setHintTextColor(Ui.color(this, R.color.text_secondary));
        search.setBackground(Glass.card(this, 18));
        search.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) { filter(); }
            public void afterTextChanged(Editable e) {}
        });
        search.setOnEditorActionListener((v, a, e) -> {
            gather();
            return true;
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.setMargins(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 8));
        root.addView(search, sl);

        {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
            row.addView(Ui.chipView(this, getString(R.string.dhikr_chip_lib), v -> openLibrary()));
            row.addView(Ui.chipView(this, getString(R.string.dhikr_chip_hisn), v -> openChapters()));
        if (!duas) {
            row.addView(Ui.chipView(this, "البخاري", v -> hadith("ara-bukhari/sections/" + (1 + new Random().nextInt(97)))));
            row.addView(Ui.chipView(this, "مسلم", v -> hadith("ara-muslim/sections/" + (1 + new Random().nextInt(56)))));
            row.addView(Ui.chipView(this, "النووية", v -> hadith("ara-nawawi")));
            row.addView(Ui.chipView(this, "الأقوال والسير", v -> choosePerson()));
        }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(row);
            root.addView(hs);
        }

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(Ui.dp(this, 8));
        list.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        list.setClipToPadding(false);
        adapter = new ArrayAdapter<Item>(this, 0, shown) {
            public View getView(int p, View c, ViewGroup g) {
                TextView t = c != null ? (TextView) c : new TextView(AzkarActivity.this);
                t.setText(shown.get(p).text);
                t.setTextSize(shown.get(p).url == null ? 19 : 16);
                t.setTypeface(Ui.medium());
                t.setLineSpacing(0, 1.3f);
                t.setTextColor(Ui.color(AzkarActivity.this, R.color.text_primary));
                t.setBackground(Glass.card(AzkarActivity.this, 18));
                int d = Ui.dp(AzkarActivity.this, 16);
                t.setPadding(d, d, d, d);
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            Item it = shown.get(i);
            if (it.url != null) {
                setInside(true);
                search.setText("");
                load(() -> chapter(it));
            } else {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("", it.text));
                Ui.toast(this, getString(R.string.dhikr_copied));
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        backCb = new OnBackPressedCallback(inside) {
            @Override
            public void handleOnBackPressed() {
                back();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCb);
        DhikrSync.maybe(getApplicationContext());
        openLibrary();
    }

    /** The built-in library (plus what the sync downloaded and the user's own lines): works offline and opens instantly. */
    private void openLibrary() {
        setInside(false);
        chapters = false;
        request++;
        search.setText("");
        List<Item> out = new ArrayList<>();
        int kinds = duas ? WCfg.K_DUA : WCfg.K_DHIKR | WCfg.K_QUOTE;
        for (DhikrLib.Item it : DhikrLib.pool(this, kinds | WCfg.K_MINE, "")) {
            String t = it.display();
            String src = it.sourceLine();
            out.add(new Item(src.isEmpty() ? t : t + "\n\n" + src, null));
        }
        show(out);
    }

    private OnBackPressedCallback backCb;

    private void setInside(boolean v) {
        inside = v;
        if (backCb != null) backCb.setEnabled(v);
    }

    private void back() {
        if (inside) openChapters();
        else finish();
    }

    private void openChapters() {
        setInside(false);
        chapters = true;
        search.setText("");
        load(() -> {
            JSONObject o = json(HISN);
            JSONArray a = o.getJSONArray(o.keys().next());
            List<Item> out = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject c = a.getJSONObject(i);
                String title = c.getString("TITLE");
                if (title.contains("دعاء") == duas)
                    out.add(new Item(title, c.getString("TEXT").replace("http://", "https://")));
            }
            return out;
        });
    }

    private List<Item> chapter(Item it) throws Exception {
        JSONObject o = json(it.url);
        JSONArray a = o.getJSONArray(o.keys().next());
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject z = a.getJSONObject(i);
            out.add(new Item(it.text + "\n\n" + z.getString("ARABIC_TEXT") + "\n\nالتكرار: " + z.optInt("REPEAT", 1), null));
        }
        return out;
    }

    private void gather() {
        if (!chapters || inside || search.length() == 0) return;
        final List<Item> found = new ArrayList<>(shown.subList(0, Math.min(15, shown.size())));
        if (found.isEmpty() || found.get(0).url == null) return;
        setInside(true);
        search.setText("");
        load(() -> {
            List<Item> out = new ArrayList<>();
            for (Item it : found) out.addAll(chapter(it));
            return out;
        });
    }

    private void hadith(String path) {
        setInside(false);
        chapters = false;
        search.setText("");
        load(() -> {
            JSONArray a = json(HADITH + path + ".json").getJSONArray("hadiths");
            List<Item> out = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                String t = a.getJSONObject(i).optString("text");
                if (!t.isEmpty()) out.add(new Item(t, null));
            }
            return out;
        });
    }

    private static final String[] PEOPLE = {"أبو بكر الصديق", "عمر بن الخطاب", "عثمان بن عفان", "علي بن أبي طالب",
            "فاطمة الزهراء", "عائشة بنت أبي بكر", "الحسن بن علي", "الحسين بن علي", "علي زين العابدين", "محمد الباقر",
            "جعفر الصادق", "موسى الكاظم", "علي الرضا", "محمد الجواد", "علي الهادي", "الحسن العسكري", "محمد المهدي",
            "أبو حنيفة النعمان", "مالك بن أنس", "الشافعي", "أحمد بن حنبل"};

    private void choosePerson() {
        final String[] names = new String[PEOPLE.length + 1];
        names[0] = "الكل";
        System.arraycopy(PEOPLE, 0, names, 1, PEOPLE.length);
        new Dlg(this).setItems(names, (d, w) -> {
            setInside(false);
            chapters = false;
            search.setText("");
            load(() -> {
                List<Item> out = new ArrayList<>();
                if (w == 0) {
                    for (String n : PEOPLE) {
                        try {
                            lines(json("https://ar.wikiquote" + query(n)), n + ":\n", out);
                        } catch (Exception ignored) {
                        }
                    }
                } else {
                    for (String site : new String[]{"wikiquote", "wikipedia"}) {
                        try {
                            lines(json("https://ar." + site + query(names[w])), names[w] + (site.equals("wikiquote") ? " (قول منسوب):\n" : " (سيرة):\n"), out);
                        } catch (Exception ignored) {
                        }
                    }
                }
                return out;
            });
        }).show();
    }

    private static String query(String name) {
        return ".org/w/api.php?action=query&format=json&redirects=1&prop=extracts&explaintext=1&titles=" + Uri.encode(name);
    }

    private static void lines(JSONObject o, String tag, List<Item> out) throws JSONException {
        JSONObject pages = o.getJSONObject("query").getJSONObject("pages");
        for (String l : pages.getJSONObject(pages.keys().next()).optString("extract").split("\n"))
            if (l.trim().length() > 25 && !l.startsWith("=")) out.add(new Item(tag + l.trim(), null));
    }

    private static String bare(String s) {
        return s.replaceAll("[\\u064B-\\u065F\\u0670]", "").replaceAll("[أإآ]", "ا");
    }

    private void filter() {
        String q = bare(search.getText().toString().trim());
        shown.clear();
        for (Item it : all) if (bare(it.text).contains(q)) shown.add(it);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void load(Job job) {
        final int id = ++request;
        show(Collections.singletonList(new Item("جارٍ التحميل...", null)));
        new Thread(() -> {
            List<Item> result;
            try {
                result = job.run();
                if (result.isEmpty()) result = Collections.singletonList(new Item("لا توجد نتائج", null));
            } catch (Exception e) {
                result = Collections.singletonList(new Item("تعذر التحميل، تحقق من الإنترنت", null));
            }
            final List<Item> r = result;
            runOnUiThread(() -> { if (id == request) show(r); });
        }).start();
    }

    private JSONObject json(String url) throws Exception {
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
            String body = out.toString("UTF-8").replace("\uFEFF", "");
            new JSONObject(body);
            try (OutputStream f = new FileOutputStream(cache)) {
                f.write(body.getBytes("UTF-8"));
            }
        }
        try (Scanner s = new Scanner(cache, "UTF-8")) {
            return new JSONObject(s.useDelimiter("\\A").next());
        }
    }

    private void show(List<Item> items) {
        all.clear();
        all.addAll(items);
        filter();
    }
}
