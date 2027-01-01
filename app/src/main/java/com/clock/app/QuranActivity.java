package com.clock.app;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Quran index: continue reading, surahs, juz and bookmarks. The text is downloaded once and then works offline. */
public class QuranActivity extends BaseActivity {
    private static final int T_CONTINUE = 0, T_DOWNLOAD = 1, T_SURAH = 2, T_JUZ = 3, T_MARK = 4, T_EMPTY = 5, T_FOOT = 6, T_PAD = 7, T_HERO = 8, T_SECT = 9, T_AYAH = 10, T_PLAN = 11, T_GRID = 12;

    private static final class Row {
        final int type;
        Object data;
        boolean first, last;

        Row(int type) {
            this.type = type;
        }
    }

    private QuranData d;
    private Header hd;
    private RecyclerView rv;
    private Adapter ad;
    private LinearLayout tools;
    private LinearLayout seg;
    private int tab;
    private String query = "";
    private boolean downloading, failed, loaded;
    private final List<Row> rows = new ArrayList<>();
    private Typeface face = Typeface.SERIF;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        try {
            face = Typeface.createFromAsset(getAssets(), "fonts/quran.ttf");
        } catch (Throwable e) {
            face = Typeface.SERIF;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        hd = new Header(this, getString(R.string.quran));
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> finish()), 0,
                new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        ((LinearLayout.LayoutParams) hd.getChildAt(0).getLayoutParams()).setMarginEnd(Ui.dp(this, 10));
        hd.addButton(R.drawable.ic_sound, R.string.quran_audio, false, v -> startActivity(new Intent(this, QuranAudioActivity.class)));
        hd.setSubtitle(getString(R.string.quran_sub));
        root.addView(hd);

        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setVisibility(View.GONE);
        tools.addView(searchBox(), margins(16, 2, 16, 8));
        seg = Ui.segmented(this, new CharSequence[]{getString(R.string.quran_surahs), getString(R.string.quran_juz),
                getString(R.string.quran_marks)}, 0, i -> {
            tab = i;
            rebuild();
            rv.scrollToPosition(0);
        });
        tools.addView(seg, margins(16, 0, 16, 8));
        root.addView(tools, new LinearLayout.LayoutParams(-1, -2));

        rv = new RecyclerView(this);
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setItemAnimator(null);
        rv.setClipToPadding(false);
        rv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        rv.setPadding(0, 0, 0, Ui.dp(this, 24));
        ad = new Adapter();
        rv.setAdapter(ad);
        hd.bindScroll(rv);
        root.addView(rv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        if (QuranData.ready(this)) {
            QuranData.load(this, data -> {
                if (isFinishing() || isDestroyed()) return;
                d = data;
                loaded = true;
                rebuild();
            });
        } else {
            loaded = true;
            rebuild();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (loaded) getWindow().getDecorView().postDelayed(() -> {
            if (!isFinishing() && !isDestroyed()) rebuild();
        }, 540);
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int bt) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, l), Ui.dp(this, t), Ui.dp(this, r), Ui.dp(this, bt));
        return lp;
    }

    private View searchBox() {
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(Glass.card(this, 12));
        box.setPaddingRelative(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_search);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.text_hint)));
        box.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        EditText et = new EditText(this);
        et.setBackground(null);
        et.setHint(R.string.quran_search_hint);
        et.setHintTextColor(Ui.color(this, R.color.text_hint));
        et.setTextColor(Ui.color(this, R.color.text_primary));
        et.setTextSize(16);
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        et.setPaddingRelative(Ui.dp(this, 10), 0, 0, 0);
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                query = e.toString();
                if (tab != 0) {
                    tab = 0;
                    Ui.setSegment(seg, 0);
                }
                rebuild();
            }
        });
        box.addView(et, new LinearLayout.LayoutParams(0, Ui.dp(this, 42), 1f));
        return box;
    }

    // ------------------------------------------------------------------ rows

    private void rebuild() {
        rows.clear();
        if (d == null) {
            tools.setVisibility(View.GONE);
            if (!QuranData.ready(this)) rows.add(new Row(T_DOWNLOAD));
        } else {
            tools.setVisibility(View.VISIBLE);
            if (tab == 0) {
                boolean searching = !query.trim().isEmpty();
                if (!searching) {
                    if (QuranData.lastPage(this) > 0) rows.add(new Row(T_CONTINUE));
                    rows.add(new Row(T_HERO));
                    rows.add(new Row(T_GRID));
                    rows.add(new Row(T_PLAN));
                }
                List<QuranData.Surah> l = d.search(query);
                if (searching && !l.isEmpty()) {
                    Row h = new Row(T_SECT);
                    h.data = getString(R.string.quran_sect_surahs);
                    rows.add(h);
                }
                for (int i = 0; i < l.size(); i++) {
                    Row r = new Row(T_SURAH);
                    r.data = l.get(i);
                    r.first = i == 0;
                    r.last = i == l.size() - 1;
                    rows.add(r);
                }
                List<Integer> hits = searching ? d.searchAyahs(query, 80) : new ArrayList<Integer>();
                if (!hits.isEmpty()) {
                    Row h = new Row(T_SECT);
                    h.data = getString(R.string.quran_sect_ayahs);
                    rows.add(h);
                }
                for (int i = 0; i < hits.size(); i++) {
                    Row r = new Row(T_AYAH);
                    r.data = hits.get(i);
                    r.first = i == 0;
                    r.last = i == hits.size() - 1;
                    rows.add(r);
                }
                if (l.isEmpty() && hits.isEmpty()) {
                    Row r = new Row(T_EMPTY);
                    r.data = getString(R.string.quran_no_results);
                    rows.add(r);
                }
            } else if (tab == 1) {
                for (int j = 1; j <= 30; j++) {
                    Row r = new Row(T_JUZ);
                    r.data = j;
                    r.first = j == 1;
                    r.last = j == 30;
                    rows.add(r);
                }
            } else {
                List<Integer> m = QuranData.marks(this);
                for (int i = 0; i < m.size(); i++) {
                    Row r = new Row(T_MARK);
                    r.data = m.get(i);
                    r.first = i == 0;
                    r.last = i == m.size() - 1;
                    rows.add(r);
                }
                if (m.isEmpty()) {
                    Row r = new Row(T_EMPTY);
                    r.data = getString(R.string.quran_no_marks);
                    rows.add(r);
                }
            }
            Row f = new Row(T_FOOT);
            rows.add(f);
        }
        ad.notifyDataSetChanged();
    }

    private void open(int page, int ayah) {
        Intent i = new Intent(this, QuranReaderActivity.class).putExtra(QuranReaderActivity.EXTRA_PAGE, page);
        if (ayah >= 0) i.putExtra(QuranReaderActivity.EXTRA_AYAH, ayah).putExtra(QuranReaderActivity.EXTRA_HIGHLIGHT, true);
        startActivity(i);
    }

    private void startDownload() {
        if (downloading) return;
        downloading = true;
        failed = false;
        ad.notifyItemChanged(0);
        QuranData.download(this, ok -> {
            downloading = false;
            if (isFinishing() || isDestroyed()) return;
            if (ok) {
                d = QuranData.peek(this);
                failed = d == null;
                rebuild();
            } else {
                failed = true;
                ad.notifyItemChanged(0);
            }
        });
    }

    // ------------------------------------------------------------------ adapter

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemCount() {
            return rows.size();
        }

        @Override
        public int getItemViewType(int p) {
            return rows.get(p).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View v;
            switch (type) {
                case T_CONTINUE:
                    v = continueCard();
                    break;
                case T_HERO:
                    v = heroCard();
                    break;
                case T_PLAN:
                    v = planCard();
                    break;
                case T_GRID:
                    v = gridCard();
                    break;
                case T_SECT:
                    v = Ui.sectionTitle(QuranActivity.this, "");
                    break;
                case T_AYAH:
                    v = ayahRow();
                    break;
                case T_DOWNLOAD:
                    v = downloadCard();
                    break;
                case T_EMPTY:
                    v = Ui.footnote(QuranActivity.this, "");
                    ((TextView) v).setGravity(Gravity.CENTER);
                    ((TextView) v).setPadding(Ui.dp(QuranActivity.this, 32), Ui.dp(QuranActivity.this, 40), Ui.dp(QuranActivity.this, 32), 0);
                    break;
                case T_FOOT:
                    v = Ui.footnote(QuranActivity.this, getString(R.string.quran_source));
                    ((TextView) v).setPadding(Ui.dp(QuranActivity.this, 32), Ui.dp(QuranActivity.this, 16), Ui.dp(QuranActivity.this, 32), 0);
                    break;
                default:
                    v = listRow();
                    break;
            }
            if (v.getLayoutParams() == null) v.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new RecyclerView.ViewHolder(v) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int p) {
            Row r = rows.get(p);
            View v = h.itemView;
            switch (r.type) {
                case T_CONTINUE:
                    bindContinue(v);
                    break;
                case T_HERO:
                    bindHero(v);
                    break;
                case T_PLAN:
                    bindPlan(v);
                    break;
                case T_SECT:
                    ((TextView) v).setText((String) r.data);
                    break;
                case T_AYAH:
                    bindAyah(v, r);
                    break;
                case T_DOWNLOAD:
                    bindDownload(v);
                    break;
                case T_EMPTY:
                    ((TextView) v).setText((String) r.data);
                    break;
                case T_FOOT:
                    break;
                case T_SURAH: {
                    QuranData.Surah s = (QuranData.Surah) r.data;
                    String sub = getString(s.meccan ? R.string.quran_meccan : R.string.quran_medinan) + " \u00B7 "
                            + getString(R.string.quran_ayahs, QuranData.num(s.ayahs));
                    bindRow(v, r, QuranData.num(s.n), d.surahTitle(s.n), sub, QuranData.num(s.page), () -> open(s.page, -1));
                    break;
                }
                case T_JUZ: {
                    int j = (Integer) r.data;
                    int first = d.juzFirst[j];
                    String sub = getString(R.string.quran_starts_at, d.surahShort(d.surahOf[first]) + " " + QuranData.num(d.num[first]));
                    bindRow(v, r, QuranData.num(j), getString(R.string.quran_juz_n, QuranData.num(j)), sub,
                            QuranData.num(d.juzPage[j]), () -> open(d.juzPage[j], -1));
                    break;
                }
                case T_MARK: {
                    int a = (Integer) r.data;
                    String title = d.surahTitle(d.surahOf[a]) + " \u00B7 " + QuranData.num(d.num[a]);
                    String t = d.text[a];
                    String sub = t.length() > 46 ? t.substring(0, 46) + "\u2026" : t;
                    bindRow(v, r, "\u2605", title, sub, QuranData.num(d.page[a]), () -> open(d.page[a], a));
                    v.setOnLongClickListener(x -> {
                        QuranData.toggleMark(QuranActivity.this, a);
                        Ui.toast(QuranActivity.this, getString(R.string.quran_unbookmarked));
                        rebuild();
                        return true;
                    });
                    break;
                }
                default:
                    break;
            }
        }
    }

    // ------------------------------------------------------------------ views

    private View listRow() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        row.setMinimumHeight(Ui.dp(this, 60));

        TextView badge = new TextView(this);
        badge.setGravity(Gravity.CENTER);
        badge.setTextSize(14);
        badge.setTypeface(Ui.medium());
        badge.setTextColor(Ui.color(this, R.color.accent_text));
        badge.setBackground(Ui.rect(Ui.color(this, R.color.accent_soft), Ui.dpf(this, 11)));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38));
        bl.setMarginEnd(Ui.dp(this, 14));
        row.addView(badge, bl);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView a = Ui.text(this, "", 18, R.color.text_primary);
        a.setTypeface(Ui.medium());
        a.setSingleLine(true);
        TextView b = Ui.text(this, "", 13, R.color.text_secondary);
        b.setSingleLine(true);
        mid.addView(a);
        mid.addView(b);
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView pg = Ui.text(this, "", 14, R.color.text_secondary);
        pg.setMinWidth(Ui.dp(this, 30));
        pg.setGravity(Gravity.CENTER);
        row.addView(pg, new LinearLayout.LayoutParams(-2, -2));

        wrap.addView(row, new LinearLayout.LayoutParams(-1, -2));
        View hair = Ui.hairline(this, 66);
        wrap.addView(hair);
        wrap.setTag(new TextView[]{badge, a, b, pg});
        return wrap;
    }

    private void bindRow(View v, Row r, String badge, String title, String sub, String page, Runnable click) {
        LinearLayout wrap = (LinearLayout) v;
        TextView[] t = (TextView[]) wrap.getTag();
        t[0].setText(badge);
        t[1].setText(title);
        t[2].setText(sub);
        t[3].setText(page);
        LinearLayout row = (LinearLayout) wrap.getChildAt(0);
        row.setBackground(null);
        wrap.setBackground(Ui.groupShape(this, r.first, r.last, R.color.surface));
        ViewGroup.MarginLayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        wrap.setLayoutParams(lp);
        wrap.getChildAt(1).setVisibility(r.last ? View.INVISIBLE : View.VISIBLE);
        wrap.setOnLongClickListener(null);
        wrap.setOnClickListener(x -> click.run());
        Ui.ripple(this, wrap);
    }

    private View heroCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 16));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1AA37A, 0xFF0B3D4A});
        g.setCornerRadius(Ui.dpf(this, 24));
        c.setBackground(g);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView cap = new TextView(this);
        cap.setTextSize(13);
        cap.setTypeface(Ui.medium());
        cap.setTextColor(0xB3FFFFFF);
        cap.setText(R.string.quran_daily);
        top.addView(cap, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_quran);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(0x80FFFFFF));
        top.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        c.addView(top);
        TextView verse = new TextView(this);
        verse.setTypeface(face);
        verse.setTextSize(24);
        verse.setLineSpacing(0f, 1.3f);
        verse.setTextColor(Color.WHITE);
        verse.setGravity(Gravity.CENTER);
        verse.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        verse.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 10));
        c.addView(verse, new LinearLayout.LayoutParams(-1, -2));
        TextView ref = new TextView(this);
        ref.setTextSize(13);
        ref.setTextColor(0xCCFFFFFF);
        ref.setGravity(Gravity.CENTER);
        ref.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        c.addView(ref, new LinearLayout.LayoutParams(-1, -2));
        TextView note = new TextView(this);
        note.setTextSize(13);
        note.setTypeface(Ui.medium());
        note.setTextColor(0xFFF2D58B);
        note.setGravity(Gravity.CENTER);
        note.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        note.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 2));
        note.setVisibility(View.GONE);
        Ui.press(this, note);
        c.addView(note, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, Ui.dp(this, 14), 0, 0);
        TextView read = heroAction(R.string.quran_read, R.drawable.ic_quran);
        TextView tafsir = heroAction(R.string.quran_tafsir, R.drawable.ic_info);
        TextView share = heroAction(R.string.quran_share, R.drawable.ic_share);
        TextView suggest = heroAction(R.string.quran_suggest, R.drawable.ic_brain);
        for (TextView x : new TextView[]{read, tafsir, share, suggest}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
            lp.setMarginStart(Ui.dp(this, 3));
            lp.setMarginEnd(Ui.dp(this, 3));
            actions.addView(x, lp);
        }
        c.addView(actions, new LinearLayout.LayoutParams(-1, -2));
        c.setTag(new TextView[]{verse, ref, read, tafsir, share, suggest, cap, note});
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 16), Ui.dp(this, 12));
        c.setLayoutParams(lp);
        return c;
    }

    private TextView heroAction(int label, int icon) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12);
        t.setTypeface(Ui.medium());
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        t.setMaxLines(2);
        android.graphics.drawable.Drawable ic = getDrawable(icon).mutate();
        ic.setTint(Color.WHITE);
        ic.setBounds(0, 0, Ui.dp(this, 22), Ui.dp(this, 22));
        t.setCompoundDrawables(null, ic, null, null);
        t.setCompoundDrawablePadding(Ui.dp(this, 4));
        t.setPadding(Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 8));
        t.setBackground(Ui.rect(0x2BFFFFFF, Ui.dpf(this, 18)));
        Ui.press(this, t);
        return t;
    }

    private View gridCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Glass.card(this, 18));
        c.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        View[] cells = {
                gridCell(R.drawable.ic_prayer, R.color.indigo, t2("الأذكار", "Adhkar"), v -> startActivity(new Intent(this, AzkarActivity.class))),
                gridCell(R.drawable.ic_dua, R.color.violet, t2("الأدعية", "Duas"), v -> startActivity(new Intent(this, AzkarActivity.class).putExtra("duas", true))),
                gridCell(R.drawable.ic_rosary, R.color.ok, getString(R.string.tasbih), v -> startActivity(new Intent(this, TasbihActivity.class))),
                gridCell(R.drawable.ic_kaaba, R.color.warn, getString(R.string.qibla), v -> startActivity(new Intent(this, QiblaActivity.class))),
                gridCell(R.drawable.ic_mosque, R.color.accent, getString(R.string.prayer_times), v -> startActivity(new Intent(this, PrayerActivity.class))),
                gridCell(R.drawable.ic_sound, R.color.info, t2("التلاوة", "Recitation"), v -> startActivity(new Intent(this, QuranAudioActivity.class))),
                gridCell(R.drawable.ic_bell, R.color.bad, t2("التذكيرات", "Reminders"), v -> startActivity(new Intent(this, RemindersActivity.class))),
                gridCell(R.drawable.ic_share, R.color.bad, t2("شارك صفحة", "Share page"), v -> PageShare.show(this, d.pageFirst[Math.max(1, QuranData.lastPage(this))]))
        };
        LinearLayout row = null;
        for (int i = 0; i < cells.length; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                c.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            row.addView(cells[i], new LinearLayout.LayoutParams(0, -2, 1f));
        }
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 12));
        c.setLayoutParams(lp);
        return c;
    }

    private View gridCell(int icon, int color, String label, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        b.addView(Ui.tile(this, icon, color), new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        TextView t = Ui.text(this, label, 12, R.color.text_primary);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        b.addView(t);
        Ui.press(this, b);
        b.setOnClickListener(click);
        return b;
    }

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    private void bindHero(View v) {
        TextView[] t = (TextView[]) v.getTag();
        final int a = d.dailyVerse();
        final String vt = d.text[a];
        t[0].setTextSize(vt.length() <= 70 ? 26 : vt.length() <= 120 ? 23 : vt.length() <= 190 ? 20 : 18);
        t[0].setText("\uFD3F" + vt + "\uFD3E");
        t[1].setText(d.surahTitle(d.surahOf[a]) + " \u00B7 " + QuranData.num(d.num[a]));
        t[2].setOnClickListener(x -> open(d.page[a], a));
        t[3].setOnClickListener(x -> openTafsir(a));
        t[4].setOnClickListener(x -> ShareCard.show(this, d.surahShort(d.surahOf[a]), QuranData.num(d.num[a]), d.text[a],
                "\uFD3F" + d.text[a] + "\uFD3E [" + d.surahShort(d.surahOf[a]) + ": " + QuranData.num(d.num[a]) + "]"));
        t[5].setOnClickListener(x -> suggestSheet(v));
        // Caption and note: why this verse is shown today, and one tap for another one.
        String[] pick = d.dailyIsPicked() ? d.dailyNote() : null;
        QuranSmart.Occ occ = QuranSmart.occasion();
        if (pick != null) {
            final int topic = parseTopic(pick[0]);
            final String label = pick[1];
            t[6].setText(R.string.quran_daily);
            t[7].setText("\u2728 " + (Lang.isAr() ? "اخترناها لك: " : "Picked for you: ") + label + "  \u00B7  "
                    + (Lang.isAr() ? "اضغط لآية أخرى" : "tap for another"));
            t[7].setVisibility(View.VISIBLE);
            t[7].setOnClickListener(x -> {
                if (topic == -3) runSmart(v);
                else runSuggest(v, topic, topic >= 0 ? null : label);
            });
        } else if (occ != null) {
            t[6].setText(occ.title());
            t[7].setText("\u2728 " + occ.note());
            t[7].setVisibility(View.VISIBLE);
            t[7].setOnClickListener(x -> runSmart(v));
        } else {
            t[6].setText(R.string.quran_daily);
            t[7].setVisibility(View.GONE);
            t[7].setOnClickListener(null);
        }
    }

    private static int parseTopic(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return -1;
        }
    }

    private TextView sheetButton(CharSequence label, boolean primary, View.OnClickListener click) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(15);
        b.setTypeface(Ui.medium());
        b.setGravity(Gravity.CENTER);
        b.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        b.setMaxLines(2);
        b.setTextColor(Ui.color(this, primary ? R.color.on_accent : R.color.text_primary));
        b.setBackground(Ui.rect(Ui.color(this, primary ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(this, 16)));
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        Ui.press(this, b);
        b.setOnClickListener(click);
        return b;
    }

    /** "Suggest a verse": one sheet with a smart pick for now, every topic as a button and a box to write how you feel. */
    private void suggestSheet(final View hero) {
        if (d == null) return;
        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 10));
        sv.addView(col, new android.view.ViewGroup.LayoutParams(-1, -2));

        TextView title = Ui.text(this, getString(R.string.quran_suggest_title), 20, R.color.text_primary);
        title.setTypeface(Ui.medium());
        title.setGravity(Gravity.CENTER);
        col.addView(title, new LinearLayout.LayoutParams(-1, -2));

        QuranSmart.Occ occ = QuranSmart.occasion();
        String smartLabel = "\u2728 " + (occ != null ? occ.title() : Lang.isAr() ? "اختر لي ما يناسب وقتي" : "Choose one for this time of day");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 50));
        sp.topMargin = Ui.dp(this, 14);
        col.addView(sheetButton(smartLabel, true, x -> {
            dlg[0].dismiss();
            runSmart(hero);
        }), sp);

        final int n = QuranSmart.TOPICS.length;
        for (int i = 0; i < n; i += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < 2; k++) {
                final int idx = i + k;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f);
                lp.setMarginEnd(k == 0 ? Ui.dp(this, 8) : 0);
                if (idx < n) {
                    QuranSmart.Topic tp = QuranSmart.TOPICS[idx];
                    row.addView(sheetButton(tp.icon + " " + tp.label(), false, x -> {
                        dlg[0].dismiss();
                        runSuggest(hero, idx, null);
                    }), lp);
                } else {
                    row.addView(new View(this), lp);
                }
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            rl.topMargin = Ui.dp(this, 8);
            col.addView(row, rl);
        }

        TextView or = Ui.text(this, getString(R.string.quran_suggest_write), 14, R.color.text_secondary);
        or.setTypeface(Ui.medium());
        or.setPadding(Ui.dp(this, 4), Ui.dp(this, 18), 0, Ui.dp(this, 4));
        col.addView(or, new LinearLayout.LayoutParams(-1, -2));
        final EditText in = new EditText(this);
        in.setHint(R.string.quran_suggest_hint);
        in.setTextColor(Ui.color(this, R.color.text_primary));
        in.setHintTextColor(Ui.color(this, R.color.text_secondary));
        in.setMaxLines(3);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setBackground(Ui.rect(Ui.color(this, R.color.neutral_soft), Ui.dpf(this, 14)));
        in.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        col.addView(in, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 48));
        gp.topMargin = Ui.dp(this, 10);
        col.addView(sheetButton(getString(R.string.quran_suggest), false, x -> {
            String free = in.getText().toString();
            if (free.trim().isEmpty()) return;
            dlg[0].dismiss();
            runSuggest(hero, -1, free);
        }), gp);
        dlg[0] = new Dlg(this).setView(sv).create();
        dlg[0].show();
    }

    private void applySuggestion(final View hero, QuranSmart.Res r) {
        d.setDailyVerse(this, r.ayah, r.topic, r.label);
        bindHero(hero);
        TextView[] t = (TextView[]) hero.getTag();
        t[0].setAlpha(0f);
        t[0].animate().alpha(1f).setDuration(Anim.D_MED).start();
        Ui.toast(this, getString(R.string.quran_suggest_topic, r.label));
    }

    private void runSmart(final View hero) {
        if (d == null) return;
        QuranSmart.Res r = QuranSmart.smart(this, d);
        if (r == null) {
            Ui.toast(this, getString(R.string.quran_suggest_none));
            return;
        }
        applySuggestion(hero, r);
    }

    private void runSuggest(final View hero, int topic, String free) {
        if (d == null || (topic < 0 && (free == null || free.trim().isEmpty()))) return;
        Ui.toast(this, getString(R.string.quran_suggest_busy));
        QuranSmart.pick(this, d, topic, free, r -> {
            if (isFinishing() || isDestroyed()) return;
            if (r == null) {
                Ui.toast(this, getString(R.string.quran_suggest_none));
                return;
            }
            applySuggestion(hero, r);
        });
    }

    // ------------------------------------------------------------------ khatma plan

    private View planCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Glass.card(this, 18));
        c.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        TextView title = Ui.text(this, "", 17, R.color.text_primary);
        title.setTypeface(Ui.medium());
        TextView sub = Ui.text(this, "", 14, R.color.text_secondary);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, 12), 0, 0);
        TextView main = sheetButton("", true, null);
        TextView other = sheetButton("", false, null);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1.5f);
        a.setMarginEnd(Ui.dp(this, 8));
        row.addView(main, a);
        row.addView(other, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
        c.addView(title);
        c.addView(sub);
        c.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 6)));
        c.addView(row);
        c.setTag(new View[]{title, sub, bar, main, other});
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 12));
        c.setLayoutParams(lp);
        return c;
    }

    private void bindPlan(View v) {
        View[] t = (View[]) v.getTag();
        TextView title = (TextView) t[0], sub = (TextView) t[1], main = (TextView) t[3], other = (TextView) t[4];
        android.widget.ProgressBar bar = (android.widget.ProgressBar) t[2];
        boolean ar = Lang.isAr();
        if (!QuranPlan.active(this)) {
            title.setText(ar ? "ابدأ ختمة" : "Start a khatma");
            sub.setText(ar ? "اختر المدة ونوزّع لك ورداً يومياً من المصحف" : "Pick a duration and get a daily portion of the Mushaf");
            bar.setVisibility(View.GONE);
            main.setText(ar ? "ابدأ الآن" : "Start");
            main.setOnClickListener(x -> choosePlan());
            other.setVisibility(View.GONE);
            return;
        }
        int days = QuranPlan.days(this), day = QuranPlan.dayNo(this);
        int[] r = QuranPlan.today(this);
        int pct = QuranPlan.todayPercent(this);
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(pct);
        other.setVisibility(View.VISIBLE);
        other.setText(ar ? "تغيير" : "Change");
        other.setOnClickListener(x -> new GlassList(this).setItems(new CharSequence[]{
                ar ? "تغيير المدة" : "Change duration", ar ? "إيقاف الختمة" : "Stop the plan"}, (dlg, w) -> {
            if (w == 0) choosePlan();
            else {
                QuranPlan.stop(this);
                rebuild();
            }
        }).show());
        if (day > days) {
            title.setText(ar ? "ختمتي \u00B7 انتهت المدة" : "My khatma \u00B7 time is up");
            sub.setText(ar ? "تابع من آخر موضع وصلت إليه" : "Continue from where you stopped");
        } else {
            title.setText((ar ? "ختمتي \u00B7 اليوم " : "My khatma \u00B7 day ") + QuranData.num(day) + (ar ? " من " : " of ") + QuranData.num(days));
            sub.setText((ar ? "ورد اليوم: صفحة " : "Today: page ") + QuranData.num(r[0]) + (ar ? " إلى " : " to ") + QuranData.num(r[1])
                    + (pct >= 100 ? (ar ? "  \u2713 أتممته" : "  \u2713 done") : ""));
        }
        main.setText(pct >= 100 ? (ar ? "تابع القراءة" : "Keep reading") : (ar ? "اقرأ ورد اليوم" : "Read today's portion"));
        final int p = QuranData.lastPage(this);
        final int target = p >= r[0] && p <= r[1] ? p : r[0];
        main.setOnClickListener(x -> open(pct >= 100 ? Math.max(1, p) : target, -1));
    }

    private void choosePlan() {
        final boolean ar = Lang.isAr();
        CharSequence[] items = new CharSequence[QuranPlan.CHOICES.length];
        for (int i = 0; i < items.length; i++) {
            int dd = QuranPlan.CHOICES[i];
            int per = (QuranData.PAGES + dd - 1) / dd;
            items[i] = QuranData.num(dd) + (ar ? " يوماً \u00B7 " : " days \u00B7 ") + QuranData.num(per) + (ar ? " صفحة يومياً" : " pages a day");
        }
        new GlassList(this).setTitle(ar ? "مدة الختمة" : "Khatma duration").setItems(items, (dlg, w) -> {
            QuranPlan.start(this, QuranPlan.CHOICES[w]);
            rebuild();
        }).show();
    }

    private void openTafsir(int ayah) {
        startActivity(new Intent(this, QuranTafsirActivity.class).putExtra(QuranTafsirActivity.EXTRA_AYAH, ayah));
    }

    private View ayahRow() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView ref = Ui.text(this, "", 13, R.color.accent_text);
        ref.setTypeface(Ui.medium());
        ref.setSingleLine(true);
        TextView txt = new TextView(this);
        txt.setTypeface(face);
        txt.setTextSize(19);
        txt.setLineSpacing(0f, 1.35f);
        txt.setMaxLines(2);
        txt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.setTextColor(Ui.color(this, R.color.text_primary));
        txt.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        txt.setPadding(0, Ui.dp(this, 4), 0, 0);
        mid.addView(ref);
        mid.addView(txt);
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView tf = Ui.text(this, getString(R.string.quran_tafsir), 14, R.color.accent_text);
        tf.setTypeface(Ui.medium());
        tf.setGravity(Gravity.CENTER);
        tf.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        tf.setSingleLine(true);
        tf.setBackground(Ui.rect(Ui.color(this, R.color.accent_soft), Ui.dpf(this, 100)));
        tf.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        Ui.press(this, tf);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(Ui.dp(this, 10));
        row.addView(tf, tl);
        wrap.addView(row, new LinearLayout.LayoutParams(-1, -2));
        wrap.addView(Ui.hairline(this, 16));
        wrap.setTag(new TextView[]{ref, txt, tf});
        return wrap;
    }

    private void bindAyah(View v, Row r) {
        final int a = (Integer) r.data;
        LinearLayout wrap = (LinearLayout) v;
        TextView[] t = (TextView[]) wrap.getTag();
        t[0].setText(d.surahTitle(d.surahOf[a]) + " \u00B7 " + QuranData.num(d.num[a]) + " \u00B7 "
                + getString(R.string.quran_page, QuranData.num(d.page[a])));
        t[1].setText(d.text[a]);
        t[2].setOnClickListener(x -> openTafsir(a));
        wrap.setBackground(Ui.groupShape(this, r.first, r.last, R.color.surface));
        ViewGroup.MarginLayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        wrap.setLayoutParams(lp);
        wrap.getChildAt(1).setVisibility(r.last ? View.INVISIBLE : View.VISIBLE);
        wrap.setOnClickListener(x -> open(d.page[a], a));
        wrap.setOnLongClickListener(x -> {
            openTafsir(a);
            return true;
        });
        Ui.ripple(this, wrap);
    }

    private View continueCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF12906B, 0xFF0B3D4A});
        g.setCornerRadius(Ui.dpf(this, 18));
        c.setBackground(g);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView cap = new TextView(this);
        cap.setTextSize(13);
        cap.setTextColor(0xB3FFFFFF);
        cap.setText(R.string.quran_continue);
        TextView name = new TextView(this);
        name.setTextSize(24);
        name.setTypeface(Ui.medium());
        name.setTextColor(Color.WHITE);
        name.setPadding(0, Ui.dp(this, 4), 0, 0);
        TextView pg = new TextView(this);
        pg.setTextSize(14);
        pg.setTextColor(0xCCFFFFFF);
        col.addView(cap);
        col.addView(name);
        col.addView(pg);
        c.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_quran);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(0x66FFFFFF));
        c.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
        c.setTag(new TextView[]{name, pg});
        Ui.press(this, c);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), Ui.dp(this, 2), Ui.dp(this, 16), Ui.dp(this, 14));
        c.setLayoutParams(lp);
        return c;
    }

    private void bindContinue(View v) {
        TextView[] t = (TextView[]) v.getTag();
        int p = QuranData.lastPage(this);
        t[0].setText(QuranData.lastLabel(this));
        t[1].setText(getString(R.string.quran_page, QuranData.num(p)));
        v.setOnClickListener(x -> open(p, -1));
    }

    private View downloadCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setBackground(Glass.card(this, 18));
        c.setPadding(Ui.dp(this, 22), Ui.dp(this, 28), Ui.dp(this, 22), Ui.dp(this, 24));
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_quran);
        ic.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        c.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56)));
        TextView t = Ui.text(this, getString(R.string.quran_download_title), 22, R.color.text_primary);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(this, 12), 0, 0);
        c.addView(t);
        TextView s = Ui.text(this, getString(R.string.quran_download_sub), 15, R.color.text_secondary);
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 18));
        c.addView(s);
        TextView btn = new TextView(this);
        btn.setGravity(Gravity.CENTER);
        btn.setTextSize(16);
        btn.setTypeface(Ui.medium());
        btn.setTextColor(Color.WHITE);
        btn.setBackgroundResource(R.drawable.btn_primary);
        Ui.press(this, btn);
        c.addView(btn, new LinearLayout.LayoutParams(-1, Ui.dp(this, 50)));
        TextView err = Ui.text(this, getString(R.string.quran_download_fail), 13, R.color.bad);
        err.setGravity(Gravity.CENTER);
        err.setPadding(0, Ui.dp(this, 10), 0, 0);
        c.addView(err);
        c.setTag(new TextView[]{btn, err});
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        c.setLayoutParams(lp);
        return c;
    }

    private void bindDownload(View v) {
        TextView[] t = (TextView[]) v.getTag();
        t[0].setText(downloading ? R.string.quran_downloading : failed ? R.string.quran_retry : R.string.quran_download_btn);
        t[0].setAlpha(downloading ? 0.55f : 1f);
        t[0].setOnClickListener(x -> startDownload());
        t[1].setVisibility(failed && !downloading ? View.VISIBLE : View.GONE);
    }
}
