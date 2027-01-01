package com.clock.app;

import com.clock.app.glass.GlassSource;
import com.clock.app.glass.GlassView;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;
import android.os.Build;
import android.os.Bundle;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.os.SystemClock;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Mushaf reader: the 604 pages of the Madinah Mushaf run edge to edge as one smooth vertical scroll, each page
 * filling at least a screen, with the text always right-to-left like a printed Quran.
 */
public class QuranReaderActivity extends BaseActivity {
    @Override
    protected boolean glassScreen() {
        return false;
    }

    static final String EXTRA_PAGE = "page", EXTRA_AYAH = "ayah", EXTRA_HIGHLIGHT = "hl", EXTRA_PLAY = "play";
    private static final int MIN_FONT = 18, MAX_FONT = 44;

    private QuranData d;
    private int readBg;
    private GlassSource glassSrc;
    private RecyclerView pager;
    private LinearLayoutManager lm;
    private LinearLayout main;
    private TextView badge;
    private ImageButton selDl;
    private int viewportH;
    private long userScrollAt;
    private TextView title, subtitle, loading;
    private LinearLayout selBar;
    private TextView selText;
    private ImageButton selMark;
    private int selected = -1;
    private androidx.activity.OnBackPressedCallback backCb;
    private int curPos = -1;
    private int startPos = 0;
    private int fontSp = 26;
    private Typeface face = Typeface.SERIF;
    private FrameLayout root;
    private ImageButton playBtn;
    private int playing = -1;
    private final QuranPlayer player = QuranPlayer.get();
    private LinearLayout pill;
    private WaveView wave;
    private ImageButton pillPlay;
    // bottom dock: selection card + player/controls card
    private LinearLayout dock, panel, playerRows;
    private TextView speedChip, syncChip, asValue, asToggle, fontVal;
    private ImageButton autoBtn;
    private android.widget.SeekBar asSeek;
    private boolean panelOpen, autoOn, touching;
    private int asLevel = 3;
    private int syncMode;
    private long touchUpAt, lastFrameAt;
    private float carry;
    private AyahTextView wordView;
    private int wordAyah = -1;
    private int[] wordSt, wordEn;
    private float[] wordCum, wordWeights;
    private static final float[] AS_DP_PER_SEC = {10f, 16f, 24f, 34f, 46f, 62f, 82f, 108f, 140f, 180f};
    private static final float[] AUDIO_SPEEDS = {0.75f, 1f, 1.25f, 1.5f, 2f};
    private final Runnable hideBadge = new Runnable() {
        @Override
        public void run() {
            if (badge != null) badge.animate().alpha(0f).setDuration(Anim.D_MED).start();
        }
    };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (dock == null) return;
            boolean audio = playerRows != null && playerRows.getVisibility() == View.VISIBLE;
            if (audio) {
                int dur = player.duration();
                if (dur > 0) wave.setProgress(player.position() / (float) dur);
            }
            syncWord();
            if (audio || wordView != null) dock.postDelayed(this, 40);
        }
    };

    private final Runnable autoStep = new Runnable() {
        @Override
        public void run() {
            if (!autoOn || pager == null) return;
            long now = SystemClock.uptimeMillis();
            long dt = Math.max(0, Math.min(64, now - lastFrameAt));
            lastFrameAt = now;
            boolean blocked = touching || now - touchUpAt < 900 || player.isPlaying() || selected >= 0
                    || pager.getScrollState() != RecyclerView.SCROLL_STATE_IDLE;
            if (!blocked) {
                carry += AS_DP_PER_SEC[asLevel - 1] * getResources().getDisplayMetrics().density * dt / 1000f;
                int whole = (int) carry;
                if (whole > 0) {
                    carry -= whole;
                    if (pager.canScrollVertically(1)) pager.scrollBy(0, whole);
                    else {
                        setAuto(false);
                        Ui.toast(QuranReaderActivity.this, t2("وصلت إلى نهاية المصحف", "You reached the end of the Mushaf"));
                        return;
                    }
                }
            }
            pager.postOnAnimation(this);
        }
    };

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    private int ri(String key, int def) {
        try {
            String v = Store.raw(this, key);
            return v == null || v.isEmpty() ? def : Integer.parseInt(v);
        } catch (Exception e) {
            return def;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        applyKeepOn();
        try {
            readBg = Math.max(0, Math.min(PageArt.STYLES.length, Integer.parseInt(Store.raw(this, "quran_read_bg"))));
        } catch (Exception ignored) {
        }
        try {
            String f = Store.raw(this, "quran_font");
            if (f != null && !f.isEmpty()) fontSp = Math.max(MIN_FONT, Math.min(MAX_FONT, Integer.parseInt(f)));
        } catch (Exception ignored) {
        }
        asLevel = Math.max(1, Math.min(10, ri("quran_as_level", 3)));
        syncMode = Math.max(0, Math.min(2, ri("quran_sync", 0)));
        try {
            player.setSpeed(Float.parseFloat(Store.raw(this, "quran_audio_speed")));
        } catch (Exception ignored) {
        }
        try {
            face = Typeface.createFromAsset(getAssets(), "fonts/quran.ttf");
        } catch (Throwable e) {
            face = Typeface.SERIF;
        }

        int page = getIntent().getIntExtra(EXTRA_PAGE, 0);
        if (page <= 0) page = QuranData.lastPage(this);
        if (page <= 0) page = 1;
        startPos = Math.max(0, Math.min(QuranData.PAGES - 1, page - 1));
        if (getIntent().getBooleanExtra(EXTRA_HIGHLIGHT, false)) selected = getIntent().getIntExtra(EXTRA_AYAH, -1);

        root = new FrameLayout(this);
        main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        glassSrc = new GlassSource(this);
        glassSrc.setBackgroundColor(Ui.color(this, R.color.bg_group));
        glassSrc.setSampling(Glass.enabled(this));
        glassSrc.addView(main, new FrameLayout.LayoutParams(-1, -1));
        root.addView(glassSrc, new FrameLayout.LayoutParams(-1, -1));

        main.addView(topBar());

        pager = new RecyclerView(this);
        lm = new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false);
        pager.setLayoutManager(lm);
        pager.setItemAnimator(null);
        pager.setItemViewCacheSize(4);
        pager.setVerticalScrollBarEnabled(false);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        pager.addOnLayoutChangeListener((view, left, top, right, bottom, oLeft, oTop, oRight, oBottom) -> {
            int h = bottom - top;
            if (h > 0 && h != viewportH) {
                viewportH = h;
                if (pager.getAdapter() != null) pager.post(this::rebindAll);
            }
        });
        pager.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull android.view.MotionEvent e) {
                int act = e.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_DOWN) touching = true;
                else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                    touching = false;
                    touchUpAt = SystemClock.uptimeMillis();
                }
                return false;
            }
        });
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                int p = centerPos(rv);
                if (p >= 0 && p != curPos) {
                    setCurrent(p);
                    flashBadge();
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) userScrollAt = SystemClock.uptimeMillis();
                if (state == RecyclerView.SCROLL_STATE_IDLE) saveProgress();
            }
        });
        main.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1f));

        loading = Ui.text(this, getString(R.string.quran_loading), 16, R.color.text_secondary);
        loading.setGravity(Gravity.CENTER);
        root.addView(loading, new FrameLayout.LayoutParams(-1, -1));

        buildDock();
        buildBadge();
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            main.setPadding(s.left, s.top, s.right, s.bottom);
            for (int i = 1; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) child.getLayoutParams();
                int[] base = (int[]) child.getTag(R.id.tag_pad_base);
                if (base == null) {
                    base = new int[]{lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin};
                    child.setTag(R.id.tag_pad_base, base);
                }
                lp.setMargins(base[0] + s.left, base[1] + s.top, base[2] + s.right, base[3] + s.bottom);
                child.setLayoutParams(lp);
            }
            return insets;
        });

        backCb = new androidx.activity.OnBackPressedCallback(selected >= 0) {
            @Override
            public void handleOnBackPressed() {
                select(-1);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCb);

        QuranData.load(this, data -> {
            if (isFinishing() || isDestroyed()) return;
            if (data == null) {
                startActivity(new Intent(this, QuranActivity.class));
                finish();
                return;
            }
            d = data;
            loading.setVisibility(View.GONE);
            pager.setAdapter(new PageAdapter());
            lm.scrollToPositionWithOffset(startPos, 0);
            pager.post(() -> {
                setCurrent(startPos);
                if (selected >= 0) {
                    showSelection();
                    scrollAyahIntoViewLater(selected);
                }
                player.listener = audioListener;
                audioListener.onState(player.isPlaying());
                updatePill();
                if (getIntent().getBooleanExtra(EXTRA_PLAY, false)) {
                    int from = getIntent().getIntExtra(EXTRA_AYAH, d.pageFirst[startPos + 1]);
                    player.play(this, d, QuranAudio.current(this), from);
                }
            });
        });
    }

    // ------------------------------------------------------------------ chrome

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        ImageButton back = Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        title = Ui.text(this, "", 18, R.color.text_primary);
        title.setTypeface(Ui.medium());
        title.setSingleLine(true);
        subtitle = Ui.text(this, "", 12, R.color.text_secondary);
        subtitle.setSingleLine(true);
        mid.addView(title);
        mid.addView(subtitle);
        mid.setOnClickListener(v -> askPage());
        Ui.press(this, mid);
        bar.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        autoBtn = Ui.iconButton(this, R.drawable.ic_autoscroll, R.string.quran_more, false, v -> onAutoButton());
        playBtn = Ui.iconButton(this, R.drawable.ic_play_fill, R.string.quran_play, true, v -> togglePlay());
        ImageButton more = Ui.iconButton(this, R.drawable.ic_more, R.string.quran_more, false, v -> showMenu());
        LinearLayout.LayoutParams ab = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        bar.addView(autoBtn, ab);
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        pb.setMarginStart(Ui.dp(this, 8));
        bar.addView(playBtn, pb);
        LinearLayout.LayoutParams mb = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        mb.setMarginStart(Ui.dp(this, 8));
        bar.addView(more, mb);
        return bar;
    }

    // ------------------------------------------------------------------ bottom dock

    private GradientDrawable cardBg() {
        GradientDrawable g = Ui.rect(Ui.alpha(Ui.color(this, R.color.surface_high), 0xF4), Ui.dpf(this, 26));
        g.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.color(this, R.color.text_secondary), 0x30));
        return g;
    }

    private void styleChip(TextView c, boolean on) {
        c.setBackground(Ui.rect(Ui.color(this, on ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(this, 100)));
        c.setTextColor(Ui.color(this, on ? R.color.on_accent : R.color.text_primary));
    }

    private TextView panelLabel(String text) {
        TextView t = Ui.text(this, text, 13, R.color.text_secondary);
        t.setTypeface(Ui.medium());
        t.setPaddingRelative(Ui.dp(this, 2), Ui.dp(this, 10), 0, Ui.dp(this, 4));
        return t;
    }

    /** One column holding, bottom-up: the controls card (recitation + options) and the selected-ayah card above it. */
    private void buildDock() {
        dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setVisibility(View.GONE);
        dock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot && selected >= 0) scrollAyahIntoViewLater(selected);
        });
        buildSelectionCard();
        buildControlsCard();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 10));
        root.addView(dock, lp);
    }

    private void updateDockVis() {
        boolean any = (selBar != null && selBar.getVisibility() == View.VISIBLE)
                || (pill != null && pill.getVisibility() == View.VISIBLE);
        dock.setVisibility(any ? View.VISIBLE : View.GONE);
    }

    private void buildSelectionCard() {
        selBar = new LinearLayout(this);
        selBar.setOrientation(LinearLayout.VERTICAL);
        selBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 12));
        selBar.setBackground(cardBg());
        selBar.setElevation(Ui.dpf(this, 14));
        selBar.setVisibility(View.GONE);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(Ui.dp(this, 8), 0, 0, 0);
        selText = Ui.text(this, "", 15, R.color.text_secondary);
        selText.setTypeface(Ui.medium());
        selText.setSingleLine(true);
        head.addView(selText, new LinearLayout.LayoutParams(0, -2, 1f));
        selDl = Ui.iconButton(this, R.drawable.ic_download, R.string.ayah_dl, false, v -> downloadSelected());
        selMark = Ui.iconButton(this, R.drawable.ic_bookmark, R.string.quran_marks, false, v -> toggleMark());
        ImageButton close = Ui.iconButton(this, R.drawable.ic_x, R.string.cancel, false, v -> select(-1));
        for (View v : new View[]{selDl, selMark, close}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38));
            lp.setMarginStart(Ui.dp(this, 6));
            head.addView(v, lp);
        }
        selBar.addView(head);

        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(this, 8), 0, 0);
        View[] tiles = {
                tile(R.drawable.ic_quran, getString(R.string.quran_tafsir), true, v -> openTafsir()),
                tile(R.drawable.ic_play_fill, getString(R.string.quran_listen_here), false, v -> playSelected()),
                tile(R.drawable.ic_share, getString(R.string.quran_share), false, v -> share()),
                tile(R.drawable.ic_copy, getString(R.string.quran_copy), false, v -> copy())
        };
        for (int i = 0; i < tiles.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 58), i == 0 ? 1.25f : 1f);
            if (i < tiles.length - 1) lp.setMarginEnd(Ui.dp(this, 8));
            row.addView(tiles[i], lp);
        }
        selBar.addView(row);
        selBar.removeAllViews();
        selBar.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
        selBar.addView(strip(
                stripBtn(getString(R.string.quran_tafsir), v -> openTafsir()),
                stripBtn(getString(R.string.quran_listen_here), v -> playSelected()),
                stripBtn(getString(R.string.quran_share), v -> share()),
                stripBtn("⋯", v -> ayahMore()),
                stripBtn("✕", v -> select(-1))));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.bottomMargin = Ui.dp(this, 8);
        glassCapsule(selBar);
        dock.addView(selBar, sl);
    }

    /** Icon over a short label; the primary tile is filled with the accent colour. */
    private View tile(int icon, String label, boolean primary, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        int fg = Ui.color(this, primary ? R.color.on_accent : R.color.text_primary);
        b.setBackground(Ui.rect(Ui.color(this, primary ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(this, 18)));
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setImageTintList(ColorStateList.valueOf(fg));
        b.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12);
        t.setTypeface(Ui.medium());
        t.setTextColor(fg);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = Ui.dp(this, 4);
        b.addView(t, tl);
        b.setOnClickListener(click);
        Ui.press(this, b);
        return b;
    }

    private void glassCapsule(LinearLayout host) {
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        inner.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        while (host.getChildCount() > 0) {
            View child = host.getChildAt(0);
            host.removeViewAt(0);
            inner.addView(child);
        }
        GlassView glass = Glass.panel(this, 100, Glass.panelFill(this));
        if (Glass.enabled(this)) {
            glass.setBlurDp(Glass.blurDp(this));
            glass.setSource(glassSrc);
        }
        glass.addView(inner, new FrameLayout.LayoutParams(-1, -2));
        host.setBackground(null);
        host.setPadding(0, 0, 0, 0);
        host.setElevation(0);
        host.setClipChildren(false);
        host.setClipToPadding(false);
        host.addView(glass, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override
    GlassSource glassTarget() {
        return Glass.enabled(this) ? glassSrc : null;
    }

    private View detach(View v) {
        ((android.view.ViewGroup) v.getParent()).removeView(v);
        return v;
    }

    private TextView stripBtn(String text, View.OnClickListener click) {
        TextView t = Ui.chipView(this, text, click);
        t.setTextColor(Ui.color(this, R.color.text_primary));
        t.setBackground(null);
        return t;
    }

    private LinearLayout strip(View... items) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (View v : items) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), v == asToggle ? 1.8f : 1f);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            v.setPadding(0, 0, 0, 0);
            if (v instanceof TextView) {
                ((TextView) v).setGravity(Gravity.CENTER);
                ((TextView) v).setSingleLine(true);
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                        (TextView) v, 10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            }
            row.addView(v, lp);
        }
        return row;
    }

    private void ayahMore() {
        CharSequence[] items = {getString(R.string.quran_copy),
                (QuranData.isMarked(this, selected) ? "✓ " : "") + getString(R.string.quran_marks),
                getString(R.string.ayah_dl)};
        new GlassList(this).setItems(items, (d, w) -> {
            if (w == 0) copy();
            else if (w == 1) toggleMark();
            else downloadSelected();
        }).show();
    }

    private void moreOptions() {
        CharSequence[] items = {t2("سرعة التلاوة", "Speed"), t2("المزامنة", "Sync"), t2("سرعة التمرير", "Scroll speed"),
                getString(R.string.quran_bg), t2("التمرير والخط", "Scroll & font")};
        new GlassList(this).setItems(items, (d, w) -> {
            if (w == 0) {
                String[] l = new String[AUDIO_SPEEDS.length];
                int cur = 0;
                for (int i = 0; i < l.length; i++) {
                    l[i] = speedLabel(AUDIO_SPEEDS[i]);
                    if (Math.abs(AUDIO_SPEEDS[i] - player.speed()) < 0.01f) cur = i;
                }
                pick(l, cur, i -> setAudioSpeed(AUDIO_SPEEDS[i]));
            } else if (w == 1) {
                pick(new String[]{t2("كلمة بكلمة", "Word by word"), t2("الآية كاملة", "Whole verse"), t2("بدون", "Off")}, syncMode, i -> setSync(i));
            } else if (w == 2) {
                String[] l = new String[10];
                for (int i = 0; i < 10; i++) l[i] = QuranData.num(i + 1);
                pick(l, asLevel - 1, i -> {
                    asLevel = i + 1;
                    Store.putRaw(this, "quran_as_level", String.valueOf(asLevel));
                });
            } else if (w == 3) chooseReadBg();
            else setPanel(true);
        }).show();
    }

    private void pick(String[] labels, int current, Ui.IntCb cb) {
        CharSequence[] items = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++) items[i] = (i == current ? "✓ " : "") + labels[i];
        new GlassList(this).setItems(items, (d, w) -> cb.on(w)).show();
    }

    private void buildControlsCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 12));
        card.setBackground(cardBg());
        card.setElevation(Ui.dpf(this, 10));
        card.setVisibility(View.GONE);
        pill = card;

        // --- recitation: wave on top, transport underneath
        playerRows = new LinearLayout(this);
        playerRows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout r1 = new LinearLayout(this);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        wave = new WaveView(this);
        wave.setColors(Ui.color(this, R.color.accent_text), Ui.alpha(Ui.color(this, R.color.text_secondary), 0x66));
        wave.seek = f -> player.seekFraction(f);
        r1.addView(wave, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f));
        ImageButton rec = Ui.iconButton(this, R.drawable.ic_mic, R.string.quran_reciter, false, v -> showReciters());
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38));
        rl.setMarginStart(Ui.dp(this, 8));
        r1.addView(rec, rl);
        playerRows.addView(r1);

        LinearLayout r2 = new LinearLayout(this);
        r2.setGravity(Gravity.CENTER);
        r2.setPadding(0, Ui.dp(this, 4), 0, 0);
        speedChip = Ui.chipView(this, "1\u00D7", v -> cycleAudioSpeed());
        syncChip = Ui.chipView(this, "", v -> cycleSync());
        ImageButton prev = Ui.iconButton(this, R.drawable.ic_ayah_prev, R.string.quran_prev_ayah, false, v -> player.previous());
        pillPlay = Ui.iconButton(this, R.drawable.ic_play_fill, R.string.quran_play, true, v -> togglePlay());
        ImageButton next = Ui.iconButton(this, R.drawable.ic_ayah_next, R.string.quran_next_ayah, false, v -> player.next());
        for (TextView c : new TextView[]{speedChip, syncChip}) {
            LinearLayout.LayoutParams cl = (LinearLayout.LayoutParams) c.getLayoutParams();
            cl.setMarginEnd(0);
            cl.setMarginStart(0);
            c.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            styleChip(c, false);
        }
        r2.addView(speedChip);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42));
        p1.setMarginStart(Ui.dp(this, 14));
        r2.addView(prev, p1);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        p2.setMargins(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        r2.addView(pillPlay, p2);
        r2.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 42), Ui.dp(this, 42)));
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(-2, -2);
        p3.setMarginStart(Ui.dp(this, 14));
        r2.addView(syncChip, p3);
        speedChip.setVisibility(View.GONE);
        syncChip.setVisibility(View.GONE);
        TextView more = Ui.chipView(this, t2("خيارات", "Options"), v -> setPanel(true));
        styleChip(more, false);
        r2.addView(more);
        playerRows.addView(r2);
        card.addView(playerRows);

        // --- options panel
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setVisibility(View.GONE);

        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        TextView ht = Ui.text(this, t2("التمرير التلقائي", "Auto scroll"), 16, R.color.text_primary);
        ht.setTypeface(Ui.medium());
        h.addView(ht, new LinearLayout.LayoutParams(0, -2, 1f));
        asToggle = Ui.chipView(this, "", v -> setAuto(!autoOn));
        ((LinearLayout.LayoutParams) asToggle.getLayoutParams()).setMarginEnd(Ui.dp(this, 8));
        asToggle.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        h.addView(asToggle);
        ImageButton hide = Ui.iconButton(this, R.drawable.ic_x, R.string.cancel, false, v -> setPanel(false));
        h.addView(hide, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        panel.addView(h);

        LinearLayout sp = new LinearLayout(this);
        sp.setGravity(Gravity.CENTER_VERTICAL);
        sp.addView(Ui.text(this, t2("بطيء", "Slow"), 12, R.color.text_secondary));
        asSeek = new android.widget.SeekBar(this);
        asSeek.setMax(9);
        asSeek.setProgress(asLevel - 1);
        asSeek.setProgressTintList(ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        asSeek.setThumbTintList(ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        asSeek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar sb, int progress, boolean fromUser) {
                asLevel = progress + 1;
                if (asValue != null) asValue.setText(QuranData.num(asLevel));
                if (fromUser) Store.putRaw(QuranReaderActivity.this, "quran_as_level", String.valueOf(asLevel));
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar sb) {
            }
        });
        sp.addView(asSeek, new LinearLayout.LayoutParams(0, Ui.dp(this, 40), 1f));
        sp.addView(Ui.text(this, t2("سريع", "Fast"), 12, R.color.text_secondary));
        asValue = Ui.text(this, QuranData.num(asLevel), 15, R.color.accent_text);
        asValue.setTypeface(Ui.medium());
        asValue.setGravity(Gravity.CENTER);
        sp.addView(asValue, new LinearLayout.LayoutParams(Ui.dp(this, 30), -2));
        panel.addView(sp);
        TextView hint = Ui.text(this, t2("أثناء التلاوة يتبع التمرير الآية تلقائياً، ويتوقف عند لمس الشاشة.",
                "While reciting, the page follows the verse. Touching the screen pauses it."), 12, R.color.text_secondary);
        panel.addView(hint);

        panel.addView(panelLabel(t2("سرعة التلاوة", "Recitation speed")));
        LinearLayout sr = new LinearLayout(this);
        final TextView[] sc = new TextView[AUDIO_SPEEDS.length];
        for (int i = 0; i < sc.length; i++) {
            final float v = AUDIO_SPEEDS[i];
            sc[i] = Ui.chipView(this, speedLabel(v), x -> {
                setAudioSpeed(v);
                for (int k = 0; k < sc.length; k++) styleChip(sc[k], AUDIO_SPEEDS[k] == v);
            });
            ((LinearLayout.LayoutParams) sc[i].getLayoutParams()).setMarginEnd(Ui.dp(this, 6));
            styleChip(sc[i], Math.abs(AUDIO_SPEEDS[i] - player.speed()) < 0.01f);
            sr.addView(sc[i]);
        }
        panel.addView(horizontal(sr));

        panel.addView(panelLabel(t2("مزامنة الكلام مع الآية", "Sync with the recitation")));
        LinearLayout sy = new LinearLayout(this);
        String[] syl = {t2("كلمة بكلمة", "Word by word"), t2("الآية كاملة", "Whole verse"), t2("بدون", "Off")};
        final TextView[] syc = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int m = i;
            syc[i] = Ui.chipView(this, syl[i], x -> {
                setSync(m);
                for (int k = 0; k < 3; k++) styleChip(syc[k], k == syncMode);
            });
            ((LinearLayout.LayoutParams) syc[i].getLayoutParams()).setMarginEnd(Ui.dp(this, 6));
            styleChip(syc[i], i == syncMode);
            sy.addView(syc[i]);
        }
        panel.addView(horizontal(sy));

        panel.addView(panelLabel(t2("حجم الخط", "Text size")));
        LinearLayout fr = new LinearLayout(this);
        fr.setGravity(Gravity.CENTER_VERTICAL);
        TextView fm = Ui.chipView(this, "A\u2212", v -> changeFont(-2));
        fontVal = Ui.text(this, QuranData.num(fontSp), 16, R.color.text_primary);
        fontVal.setGravity(Gravity.CENTER);
        TextView fp = Ui.chipView(this, "A+", v -> changeFont(2));
        fr.addView(fm);
        fr.addView(fontVal, new LinearLayout.LayoutParams(Ui.dp(this, 56), -2));
        fr.addView(fp);
        panel.addView(fr);
        card.addView(panel);

        playerRows.removeAllViews();
        playerRows.addView(strip(
                stripBtn(t2("القارئ", "Reciter"), v -> showReciters()),
                stripBtn("⏮", v -> player.previous()),
                detach(pillPlay),
                stripBtn("⏭", v -> player.next()),
                stripBtn("⋯", v -> moreOptions())));
        panel.removeAllViews();
        panel.addView(strip(
                stripBtn("A−", v -> changeFont(-2)),
                detach(asToggle),
                stripBtn("A+", v -> changeFont(2)),
                stripBtn("⋯", v -> moreOptions()),
                stripBtn("✕", v -> setPanel(false))));
        card.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));

        syncPanelState();
        glassCapsule(card);
        dock.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private HorizontalScrollView horizontal(LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        hs.addView(row, new HorizontalScrollView.LayoutParams(-2, -2));
        return hs;
    }

    private static String speedLabel(float v) {
        return (v == (int) v ? String.valueOf((int) v) : String.valueOf(v)) + "\u00D7";
    }

    private void syncPanelState() {
        if (asToggle == null) return;
        asToggle.setText(autoOn ? t2("إيقاف", "Stop") : t2("تمرير", "Start"));
        styleChip(asToggle, autoOn);
        if (autoBtn != null) {
            autoBtn.setImageTintList(ColorStateList.valueOf(Ui.color(this, autoOn ? R.color.accent : R.color.text_primary)));
        }
        if (speedChip != null) speedChip.setText(speedLabel(player.speed()));
        if (syncChip != null) {
            syncChip.setText(syncMode == 0 ? t2("\u2726 كلمة", "\u2726 Word") : syncMode == 1 ? t2("\u2726 آية", "\u2726 Verse") : t2("\u2726 بدون", "\u2726 Off"));
        }
    }

    /** Top bar button: starts or stops the auto scroll and shows its options. */
    private void onAutoButton() {
        if (autoOn) {
            setAuto(false);
            return;
        }
        setPanel(true);
        setAuto(true);
    }

    private void setPanel(boolean open) {
        panelOpen = open;
        if (open && selected >= 0) select(-1);
        updatePill();
    }

    private void setAuto(boolean on) {
        autoOn = on;
        if (on) {
            lastFrameAt = SystemClock.uptimeMillis();
            carry = 0f;
            select(-1);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            pager.removeCallbacks(autoStep);
            pager.postOnAnimation(autoStep);
        } else {
            pager.removeCallbacks(autoStep);
            applyKeepOn();
        }
        syncPanelState();
    }

    private void setAudioSpeed(float v) {
        player.setSpeed(v);
        Store.putRaw(this, "quran_audio_speed", String.valueOf(v));
        syncPanelState();
    }

    private void cycleAudioSpeed() {
        int i = 0;
        for (int k = 0; k < AUDIO_SPEEDS.length; k++) if (Math.abs(AUDIO_SPEEDS[k] - player.speed()) < 0.01f) i = k;
        setAudioSpeed(AUDIO_SPEEDS[(i + 1) % AUDIO_SPEEDS.length]);
    }

    private void setSync(int m) {
        syncMode = m;
        Store.putRaw(this, "quran_sync", String.valueOf(m));
        clearWord();
        refreshHighlights();
        syncPanelState();
        updatePill();
    }

    private void cycleSync() {
        setSync((syncMode + 1) % 3);
    }

    /** Shows or hides the controls card to match what is going on (recitation, options panel). */
    private void updatePill() {
        if (pill == null) return;
        boolean audio = player.isPlaying() || player.canResume();
        pillPlay.setImageResource(player.isPlaying() ? R.drawable.ic_pause_fill : R.drawable.ic_play_fill);
        wave.setLive(player.isPlaying());
        playerRows.setVisibility(audio && !panelOpen ? View.VISIBLE : View.GONE);
        panel.setVisibility(panelOpen ? View.VISIBLE : View.GONE);
        boolean show = (audio || panelOpen) && selected < 0;
        boolean was = pill.getVisibility() == View.VISIBLE;
        pill.setVisibility(show ? View.VISIBLE : View.GONE);
        updateDockVis();
        syncPanelState();
        dock.removeCallbacks(tick);
        if (show) {
            if (!was) {
                pill.setAlpha(0f);
                pill.setTranslationY(Ui.dp(this, 16));
                pill.animate().alpha(1f).translationY(0f).setDuration(Anim.D_MED).setInterpolator(Anim.OUT).start();
            }
            dock.post(tick);
        }
        if (selected >= 0) scrollAyahIntoViewLater(selected);
    }

    // ------------------------------------------------------------------ word sync

    private AyahTextView findAyahView(int ayah) {
        RecyclerView.ViewHolder vh = pager.findViewHolderForAdapterPosition(d.page[ayah] - 1);
        if (!(vh instanceof PageVH)) return null;
        LinearLayout c = ((PageVH) vh).content;
        for (int i = 0; i < c.getChildCount(); i++) {
            View v = c.getChildAt(i);
            if (!(v instanceof AyahTextView) || !(v.getTag() instanceof Seg)) continue;
            Seg sg = (Seg) v.getTag();
            if (ayah >= sg.from && ayah < sg.to) return (AyahTextView) v;
        }
        return null;
    }

    private void clearWord() {
        if (wordView != null) wordView.setWord(-1, -1, 0);
        wordView = null;
    }

    /** Words of an ayah with the share of the recitation time each one gets, by its number of letters (no timing data is available). */
    private void prepareWords(int ayah) {
        if (wordAyah == ayah) return;
        wordAyah = ayah;
        String t = d.text[ayah];
        java.util.ArrayList<int[]> ws = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> wt = new java.util.ArrayList<>();
        int i = 0, n = t.length();
        while (i < n) {
            while (i < n && t.charAt(i) == ' ') i++;
            int st = i, weight = 0;
            boolean letter = false;
            while (i < n && t.charAt(i) != ' ') {
                char ch = t.charAt(i);
                if (Character.isLetter(ch)) letter = true;
                if (ch == '\u0653') weight += 3;
                else if (ch == '\u0651') weight++;
                int ty = Character.getType(ch);
                if (ty != Character.NON_SPACING_MARK && ty != Character.ENCLOSING_MARK && ty != Character.COMBINING_SPACING_MARK) weight++;
                i++;
            }
            if (i > st && letter) {
                ws.add(new int[]{st, i});
                wt.add(weight);
            }
        }
        int m = ws.size();
        wordSt = new int[m];
        wordEn = new int[m];
        wordCum = new float[m + 1];
        wordWeights = new float[m];
        for (int k = 0; k < m; k++) wordWeights[k] = wt.get(k);
        float total = 0;
        for (int k = 0; k < m; k++) total += wt.get(k);
        float acc = 0;
        for (int k = 0; k < m; k++) {
            wordSt[k] = ws.get(k)[0];
            wordEn[k] = ws.get(k)[1];
            wordCum[k] = acc / Math.max(1f, total);
            acc += wt.get(k);
        }
        wordCum[m] = 1f;
    }

    /** Moves the word highlight along with the recitation. */
    private void syncWord() {
        if (d == null || syncMode != 0 || !player.isPlaying() || playing < 0) {
            if (wordView != null) clearWord();
            return;
        }
        int dur = player.duration();
        if (dur <= 0) return;
        prepareWords(playing);
        if (wordSt == null || wordSt.length == 0) return;
        int pos = player.position();
        int from = -1, to = -1;
        int[][] seg = QuranTiming.get(this, QuranAudio.current(this), d, playing, wordWeights);
        if (seg != null) {
            for (int[] x : seg) {
                if (x[2] > pos) break;
                from = x[0];
                to = x[1];
            }
        } else {
            float g = Math.max(0f, Math.min(0.999f, (pos / (float) dur - 0.04f) / 0.93f));
            from = 0;
            while (from < wordSt.length - 1 && wordCum[from + 1] <= g) from++;
            to = from + 1;
        }
        if (from < 0) {
            clearWord();
            return;
        }
        from = Math.min(from, wordSt.length - 1);
        to = Math.max(from + 1, Math.min(to, wordSt.length));
        AyahTextView v = findAyahView(playing);
        if (v == null) {
            clearWord();
            return;
        }
        if (v != wordView) clearWord();
        wordView = v;
        Seg sg = (Seg) v.getTag();
        int base = sg.st[playing - sg.from];
        v.setWord(base + wordSt[from], base + wordEn[to - 1], Ui.color(this, R.color.accent));
    }

    private void buildBadge() {
        badge = Ui.text(this, "", 15, R.color.text_primary);
        badge.setTypeface(Ui.medium());
        badge.setGravity(Gravity.CENTER);
        GradientDrawable g = Ui.rect(Ui.color(this, R.color.surface_high), Ui.dpf(this, 100));
        g.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.color(this, R.color.text_secondary), 0x38));
        badge.setBackground(g);
        badge.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
        badge.setElevation(Ui.dpf(this, 8));
        badge.setAlpha(0f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Ui.dp(this, 64);
        root.addView(badge, lp);
    }

    private void flashBadge() {
        if (badge == null || curPos < 0) return;
        badge.setText(QuranData.ar(curPos + 1));
        badge.removeCallbacks(hideBadge);
        badge.animate().cancel();
        badge.animate().alpha(1f).setDuration(Anim.D_TAP).start();
        badge.postDelayed(hideBadge, 900);
    }

    private void updateDlIcon() {
        if (selDl == null || d == null || selected < 0) return;
        boolean have = QuranAudio.haveAyah(this, QuranAudio.current(this), d.surahOf[selected], d.num[selected]);
        selDl.setImageResource(have ? R.drawable.ic_check_circle : R.drawable.ic_download);
        selDl.setImageTintList(ColorStateList.valueOf(Ui.color(this, have ? R.color.ok : R.color.text_primary)));
    }

    private void downloadSelected() {
        if (d == null || selected < 0) return;
        final int a = selected;
        final QuranAudio.Reciter r = QuranAudio.current(this);
        if (QuranAudio.haveAyah(this, r, d.surahOf[a], d.num[a])) {
            Ui.toast(this, getString(R.string.ayah_dl_have));
            return;
        }
        QuranAudio.downloadAyah(this, r, d.surahOf[a], d.num[a], ok -> {
            if (isFinishing() || isDestroyed()) return;
            Ui.toast(this, getString(ok ? R.string.ayah_dl_done : R.string.ayah_dl_fail));
            if (selected == a) updateDlIcon();
        });
    }

    private void playSelected() {
        if (d == null || selected < 0 || selected >= QuranData.AYAHS) return;
        player.listener = audioListener;
        player.play(this, d, QuranAudio.current(this), selected);
    }

    private void showReciters() {
        final QuranAudio.Reciter cur = QuranAudio.current(this);
        CharSequence[] items = new CharSequence[QuranAudio.RECITERS.length];
        for (int i = 0; i < items.length; i++) {
            QuranAudio.Reciter r = QuranAudio.RECITERS[i];
            items[i] = (r == cur ? "\u2713 " : "") + r.name();
        }
        new GlassList(this).setTitle(R.string.quran_reciter).setItems(items, (dlg, which) -> {
            QuranAudio.Reciter r = QuranAudio.RECITERS[which];
            QuranAudio.setCurrent(this, r);
            Ui.toast(this, getString(R.string.quran_reciter_now, r.name()));
            updateDlIcon();
            if (d != null && player.isPlaying() && playing >= 0) {
                player.listener = audioListener;
                player.play(this, d, r, playing);
            }
        }).show();
    }

    /** The verse the options act on: the selected one, otherwise the first verse of the current page. */
    private int targetAyah() {
        if (selected >= 0) return selected;
        return d.pageFirst[Math.max(0, Math.min(QuranData.PAGES - 1, curPos)) + 1];
    }

    // ------------------------------------------------------------------ reading look

    private boolean keepOn() {
        return !"0".equals(Store.raw(this, "quran_keep_on"));
    }

    private void applyKeepOn() {
        if (keepOn()) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private int pageText() {
        if (readBg > 0) return PageArt.style(readBg - 1).text;
        return Ui.color(this, R.color.text_primary);
    }

    private int pageSub() {
        if (readBg > 0) return PageArt.style(readBg - 1).sub();
        return Ui.color(this, R.color.text_secondary);
    }

    private int pageAccent() {
        if (readBg > 0) return PageArt.style(readBg - 1).orn;
        return Ui.color(this, R.color.accent_text);
    }

    private android.graphics.drawable.Drawable pageBackground() {
        if (readBg == 0) {
            GradientDrawable f = Ui.rect(Ui.color(this, R.color.bg), Ui.dpf(this, 10));
            f.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.color(this, R.color.accent_text), 0x99));
            return f;
        }
        return PageArt.sheet(this, readBg - 1, 22);
    }

    private void padPage(LinearLayout content) {
        PageArt.Style s = readBg > 0 ? PageArt.style(readBg - 1) : null;
        int in = s == null ? 0 : (int) s.inset();
        int extra = s != null && s.kind == 9 ? 44 : 0;
        content.setPadding(Ui.dp(this, 14 + in), Ui.dp(this, 12 + in + extra), Ui.dp(this, 14 + in), Ui.dp(this, 14 + in));
    }

    private void chooseReadBg() {
        final android.app.Dialog[] dlg = new android.app.Dialog[1];
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        sv.addView(grid, new android.view.ViewGroup.LayoutParams(-1, -2));
        TextView head = Ui.text(this, getString(R.string.quran_bg), 19, R.color.text_primary);
        head.setTypeface(Ui.medium());
        head.setGravity(Gravity.CENTER);
        head.setPadding(0, 0, 0, Ui.dp(this, 8));
        grid.addView(head);
        LinearLayout row = null;
        int count = PageArt.STYLES.length + 1;
        for (int i = 0; i < count; i++) {
            final int idx = i;
            if (i % 3 == 0) {
                row = new LinearLayout(this);
                grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            TextView cell = new TextView(this);
            cell.setText(i == 0 ? getString(R.string.quran_bg_auto) : PageArt.STYLES[i - 1].name());
            cell.setTextSize(12);
            cell.setTypeface(Ui.medium());
            cell.setGravity(Gravity.CENTER);
            cell.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            cell.setTextColor(i == 0 ? Ui.color(this, R.color.text_primary) : PageArt.STYLES[i - 1].text);
            android.graphics.drawable.Drawable bg = i == 0 ? Ui.rect(Ui.color(this, R.color.neutral_soft), Ui.dpf(this, 12))
                    : PageArt.sheet(this, i - 1, 12);
            cell.setBackground(bg);
            if (i == readBg) {
                GradientDrawable ring = Ui.rect(0, Ui.dpf(this, 12));
                ring.setStroke(Ui.dp(this, 3), Ui.color(this, R.color.accent));
                cell.setForeground(ring);
            }
            Ui.press(this, cell);
            cell.setOnClickListener(v -> {
                readBg = idx;
                Store.putRaw(this, "quran_read_bg", String.valueOf(idx));
                rebindAll();
                dlg[0].dismiss();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 120), 1f);
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            row.addView(cell, lp);
        }
        for (int i = count; i % 3 != 0; i++) row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        dlg[0] = new Dlg(this).setView(sv).create();
        dlg[0].show();
    }

    private void askPage() {
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        in.setHint("1 - " + QuranData.PAGES);
        in.setTextColor(Ui.color(this, R.color.text_primary));
        in.setHintTextColor(Ui.color(this, R.color.text_secondary));
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 8), Ui.dp(this, 22), Ui.dp(this, 4));
        box.addView(in, new android.widget.FrameLayout.LayoutParams(-1, -2));
        new Dlg(this).setTitle(R.string.quran_goto).setView(box)
                .setPositiveButton(R.string.quran_goto, (dlg, w) -> {
                    try {
                        int p = Integer.parseInt(in.getText().toString().trim());
                        if (p < 1 || p > QuranData.PAGES || pager == null) return;
                        select(-1);
                        lm.scrollToPositionWithOffset(p - 1, 0);
                    } catch (NumberFormatException ignored) {
                    }
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void showMenu() {
        if (d == null) return;
        CharSequence[] items = {
                getString(R.string.quran_reciter_now, QuranAudio.current(this).name()),
                getString(R.string.quran_audio),
                getString(R.string.quran_tafsir),
                getString(R.string.quran_share),
                getString(R.string.quran_bg),
                getString(R.string.quran_goto),
                (keepOn() ? "\u2713 " : "") + getString(R.string.quran_keep_on),
                getString(R.string.quran_goto_surah),
                getString(R.string.quran_goto_juz),
                t2("التمرير التلقائي والتلاوة والمزامنة", "Auto scroll, recitation & sync"),
                t2("الأذكار والأدعية والأحاديث", "Adhkar & Hadith"),
                t2("مشاركة الصفحة كصورة", "Share page as image")
        };
        new GlassList(this).setTitle(R.string.quran_more).setItems(items, (dlg, which) -> {
            if (which == 0) showReciters();
            else if (which == 1) startActivity(new Intent(this, QuranAudioActivity.class));
            else if (which == 2) startActivity(new Intent(this, QuranTafsirActivity.class)
                    .putExtra(QuranTafsirActivity.EXTRA_AYAH, targetAyah()));
            else if (which == 4) chooseReadBg();
            else if (which == 5) askPage();
            else if (which == 6) {
                Store.putRaw(this, "quran_keep_on", keepOn() ? "0" : "1");
                applyKeepOn();
            } else if (which == 7) chooseSurah();
            else if (which == 8) chooseJuz();
            else if (which == 9) setPanel(true);
            else if (which == 10) startActivity(new Intent(this, AzkarActivity.class));
            else if (which == 11) PageShare.show(this, targetAyah());
            else {
                int a = targetAyah();
                ShareCard.show(this, d.surahShort(d.surahOf[a]), QuranData.num(d.num[a]), d.text[a], ayahShare(a));
            }
        }).show();
    }

    private void chooseSurah() {
        String[] labels = new String[QuranData.SURAHS];
        for (int i = 1; i <= QuranData.SURAHS; i++) labels[i - 1] = QuranData.num(i) + " \u00B7 " + d.surahShort(i);
        int cur = curPos < 0 ? 0 : d.surahOf[d.pageFirst[Math.max(0, curPos) + 1]] - 1;
        GlassList.choose(this, R.string.quran_goto_surah, labels, cur, i -> jumpToPage(d.surahs[i + 1].page));
    }

    private void chooseJuz() {
        String[] labels = new String[30];
        for (int i = 1; i <= 30; i++) labels[i - 1] = getString(R.string.quran_juz_n, QuranData.num(i));
        int cur = curPos < 0 ? 0 : d.juz[d.pageFirst[Math.max(0, curPos) + 1]] - 1;
        GlassList.choose(this, R.string.quran_goto_juz, labels, cur, i -> jumpToPage(d.juzPage[i + 1]));
    }

    private void jumpToPage(int p) {
        if (p < 1 || p > QuranData.PAGES || pager == null) return;
        select(-1);
        lm.scrollToPositionWithOffset(p - 1, 0);
    }

    // ------------------------------------------------------------------ paging

    private int centerPos(RecyclerView rv) {
        float probe = rv.getHeight() * 0.4f;
        int best = -1;
        for (int i = 0; i < rv.getChildCount(); i++) {
            View v = rv.getChildAt(i);
            if (v.getTop() <= probe && v.getBottom() > probe) return rv.getChildAdapterPosition(v);
            if (best < 0) best = rv.getChildAdapterPosition(v);
        }
        return best;
    }

    private void rebindAll() {
        if (pager.getAdapter() == null) return;
        View first = lm.findViewByPosition(Math.max(0, curPos));
        int off = first != null ? first.getTop() : 0;
        pager.getAdapter().notifyDataSetChanged();
        lm.scrollToPositionWithOffset(Math.max(0, curPos), off);
    }

    /** Pager-relative top and bottom of an ayah when its page is on screen, otherwise null. */
    private float[] ayahBounds(int ayah) {
        RecyclerView.ViewHolder vh = pager.findViewHolderForAdapterPosition(d.page[ayah] - 1);
        if (!(vh instanceof PageVH)) return null;
        LinearLayout c = ((PageVH) vh).content;
        for (int i = 0; i < c.getChildCount(); i++) {
            View v = c.getChildAt(i);
            if (!(v instanceof AyahTextView) || !(v.getTag() instanceof Seg)) continue;
            Seg sg = (Seg) v.getTag();
            if (ayah < sg.from || ayah >= sg.to) continue;
            Layout l = ((AyahTextView) v).getLayout();
            if (l == null) return null;
            int a = ayah - sg.from;
            float base = vh.itemView.getTop() + c.getTop() + v.getTop() + ((AyahTextView) v).getTotalPaddingTop();
            float top = base + l.getLineTop(l.getLineForOffset(sg.st[a]));
            float bottom = base + l.getLineBottom(l.getLineForOffset(Math.max(sg.st[a], sg.en[a] - 1)));
            return new float[]{top, bottom};
        }
        return null;
    }

    private void scrollAyahIntoView(int ayah) {
        if (d == null || ayah < 0) return;
        float[] y = ayahBounds(ayah);
        if (y == null) return;
        float safeTop = Ui.dp(this, 12);
        float safeBottom = pager.getHeight() - (dock != null && dock.getVisibility() == View.VISIBLE ? dock.getHeight() + Ui.dp(this, 22) : Ui.dp(this, 24));
        float delta = 0f;
        if (y[1] - y[0] > safeBottom - safeTop || y[0] < safeTop) delta = y[0] - safeTop - Ui.dp(this, 28);
        else if (y[1] > safeBottom) delta = y[1] - safeBottom + Ui.dp(this, 20);
        if (Math.abs(delta) > 2f) pager.smoothScrollBy(0, (int) delta, Anim.OUT, 420);
    }

    private void scrollAyahIntoViewLater(final int ayah) {
        pager.postDelayed(() -> scrollAyahIntoView(ayah), 90);
    }

    /** Keeps the recited ayah in view unless the reader just scrolled by hand. */
    private void follow(int ayah) {
        if (SystemClock.uptimeMillis() - userScrollAt < 4000 || pager.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) return;
        int pg = d.page[ayah] - 1;
        if (lm.findViewByPosition(pg) == null) {
            if (Math.abs(pg - curPos) > 2) lm.scrollToPositionWithOffset(pg, 0);
            else pager.smoothScrollToPosition(pg);
            scrollAyahIntoViewLater(ayah);
        } else {
            scrollAyahIntoView(ayah);
        }
    }

    private void setCurrent(int pos) {
        if (d == null || pos < 0 || pos >= QuranData.PAGES) return;
        curPos = pos;
        int p = pos + 1;
        int first = d.pageFirst[p];
        title.setText(d.surahTitle(d.surahOf[first]));
        subtitle.setText(getString(R.string.quran_juz_n, QuranData.num(d.juz[first])) + " \u00B7 "
                + getString(R.string.quran_page, QuranData.num(p)));
    }

    private void saveProgress() {
        if (d == null || curPos < 0) return;
        int p = curPos + 1;
        QuranData.saveLast(this, p, d.surahTitle(d.surahOf[d.pageFirst[p]]));
    }

    private void changeFont(int delta) {
        int n = Math.max(MIN_FONT, Math.min(MAX_FONT, fontSp + delta));
        if (n == fontSp) return;
        fontSp = n;
        Store.putRaw(this, "quran_font", String.valueOf(n));
        if (fontVal != null) fontVal.setText(QuranData.num(n));
        rebindAll();
    }

    // ------------------------------------------------------------------ selection

    private void select(int ayah) {
        int old = selected;
        selected = ayah == old ? -1 : ayah;
        if (backCb != null) backCb.setEnabled(selected >= 0);
        if (selected < 0) hideSelection();
        else {
            showSelection();
            scrollAyahIntoViewLater(selected);
        }
        refreshHighlights();
    }

    private void showSelection() {
        if (d == null || selected < 0) return;
        selText.setText(d.surahShort(d.surahOf[selected]) + " \u00B7 " + QuranData.num(d.num[selected]));
        selMark.setImageResource(QuranData.isMarked(this, selected) ? R.drawable.ic_bookmark_fill : R.drawable.ic_bookmark);
        updateDlIcon();
        selBar.animate().cancel();
        if (pill != null) pill.setVisibility(View.GONE);
        if (selBar.getVisibility() != View.VISIBLE) {
            selBar.setVisibility(View.VISIBLE);
            updateDockVis();
            selBar.setAlpha(0f);
            selBar.setTranslationY(Ui.dpf(this, 36));
        }
        selBar.animate().alpha(1f).translationY(0f).setDuration(Anim.D_LONG).setInterpolator(Anim.SPRING).start();
    }

    private void hideSelection() {
        selBar.animate().cancel();
        selBar.animate().alpha(0f).translationY(Ui.dpf(this, 30)).setDuration(Anim.D_SHORT).setInterpolator(Anim.IN)
                .withEndAction(() -> {
                    if (selected < 0) {
                        selBar.setVisibility(View.GONE);
                        updatePill();
                    }
                }).start();
    }

    private String ayahShare(int a) {
        return "\uFD3F" + d.text[a] + "\uFD3E [" + d.surahShort(d.surahOf[a]) + ": " + QuranData.num(d.num[a]) + "]";
    }

    private void toggleMark() {
        if (selected < 0) return;
        boolean on = QuranData.toggleMark(this, selected);
        selMark.setImageResource(on ? R.drawable.ic_bookmark_fill : R.drawable.ic_bookmark);
        Ui.toast(this, getString(on ? R.string.quran_bookmarked : R.string.quran_unbookmarked));
        if (pager.getAdapter() != null) pager.getAdapter().notifyItemChanged(d.page[selected] - 1);
        pager.post(this::refreshHighlights);
    }

    private void openTafsir() {
        if (selected < 0) return;
        startActivity(new Intent(this, QuranTafsirActivity.class).putExtra(QuranTafsirActivity.EXTRA_AYAH, selected));
    }

    private void copy() {
        if (selected < 0) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("quran", ayahShare(selected)));
        Ui.toast(this, getString(R.string.quran_copied));
    }

    private void share() {
        if (selected < 0) return;
        ShareCard.show(this, d.surahShort(d.surahOf[selected]), QuranData.num(d.num[selected]), d.text[selected], ayahShare(selected));
    }

    // ------------------------------------------------------------------ pages

    private static final class Seg {
        final int from, to;
        final int[] st, en;

        Seg(int from, int to, int[] st, int[] en) {
            this.from = from;
            this.to = to;
            this.st = st;
            this.en = en;
        }
    }

    private final class PageVH extends RecyclerView.ViewHolder {
        final LinearLayout content;

        PageVH(FrameLayout card, LinearLayout content) {
            super(card);
            this.content = content;
        }
    }

    private final class PageAdapter extends RecyclerView.Adapter<PageVH> {
        @Override
        public int getItemCount() {
            return QuranData.PAGES;
        }

        @NonNull
        @Override
        public PageVH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FrameLayout card = new FrameLayout(QuranReaderActivity.this);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.setMargins(0, Ui.dp(QuranReaderActivity.this, 3), 0, Ui.dp(QuranReaderActivity.this, 3));
            card.setLayoutParams(lp);
            card.setBackground(pageBackground());
            card.setClipToOutline(true);
            LinearLayout content = new LinearLayout(QuranReaderActivity.this);
            content.setOrientation(LinearLayout.VERTICAL);
            content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            content.setPadding(Ui.dp(QuranReaderActivity.this, 14), Ui.dp(QuranReaderActivity.this, 12),
                    Ui.dp(QuranReaderActivity.this, 14), Ui.dp(QuranReaderActivity.this, 14));
            card.addView(content, new FrameLayout.LayoutParams(-1, -2));
            return new PageVH(card, content);
        }

        @Override
        public void onBindViewHolder(@NonNull PageVH h, int pos) {
            h.itemView.setBackground(pageBackground());
            padPage(h.content);
            bindPage(h, pos + 1);
        }
    }

    private void bindPage(PageVH h, int p) {
        LinearLayout c = h.content;
        c.removeAllViews();
        c.setMinimumHeight(Math.max(0, viewportH - Ui.dp(this, 6)));
        int from = d.pageFirst[p], to = d.pageFirst[p + 1];
        java.util.HashSet<Integer> marks = new java.util.HashSet<>(QuranData.marks(this));

        LinearLayout strip = new LinearLayout(this);
        strip.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView juz = Ui.text(this, getString(R.string.quran_juz_n, QuranData.num(d.juz[from])), 12, R.color.text_secondary);
        TextView sur = Ui.text(this, d.surahShort(d.surahOf[from]), 12, R.color.text_secondary);
        sur.setGravity(Gravity.RIGHT);
        juz.setGravity(Gravity.LEFT);
        juz.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        sur.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        juz.setTextColor(pageSub());
        sur.setTextColor(pageSub());
        strip.addView(juz, new LinearLayout.LayoutParams(0, -2, 1f));
        strip.addView(sur, new LinearLayout.LayoutParams(0, -2, 1f));
        c.addView(strip, new LinearLayout.LayoutParams(-1, -2));

        int i = from;
        while (i < to) {
            int s = d.surahOf[i];
            if (d.num[i] == 1) {
                c.addView(banner(s));
                if (s != 1 && s != 9) c.addView(basmala());
            }
            int j = i + 1;
            while (j < to && d.num[j] != 1) j++;
            c.addView(ayahText(i, j, marks));
            i = j;
        }

        View spacer = new View(this);
        c.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView foot = Ui.text(this, QuranData.ar(p), 14, R.color.text_secondary);
        foot.setGravity(Gravity.CENTER);
        foot.setTextColor(pageSub());
        foot.setTypeface(Ui.medium());
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = Ui.dp(this, 14);
        c.addView(foot, fl);
    }

    private View banner(int s) {
        QuranData.Surah x = d.surahs[s];
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        GradientDrawable bb = Ui.rect(readBg > 0 ? Ui.alpha(pageAccent(), 0x1E) : Ui.color(this, R.color.accent_soft), Ui.dpf(this, 12));
        bb.setStroke(Ui.dp(this, 1), pageAccent());
        b.setBackground(bb);
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        TextView n = new TextView(this);
        n.setText(d.surahTitle(s));
        n.setTypeface(face, Typeface.BOLD);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(20, fontSp - 2));
        n.setTextColor(pageAccent());
        n.setGravity(Gravity.CENTER);
        TextView m = new TextView(this);
        m.setText(getString(x.meccan ? R.string.quran_meccan : R.string.quran_medinan) + " \u00B7 "
                + getString(R.string.quran_ayahs, QuranData.num(x.ayahs)));
        m.setTextSize(12);
        m.setTextColor(pageSub());
        m.setGravity(Gravity.CENTER);
        b.addView(n);
        b.addView(m);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 10);
        lp.bottomMargin = Ui.dp(this, 8);
        b.setLayoutParams(lp);
        return b;
    }

    private View basmala() {
        TextView t = new TextView(this);
        t.setText("\u0628\u0650\u0633\u0652\u0645\u0650 \u0671\u0644\u0644\u0651\u064E\u0647\u0650 \u0671\u0644\u0631\u0651\u064E\u062D\u0652\u0645\u064E\u0670\u0646\u0650 \u0671\u0644\u0631\u0651\u064E\u062D\u0650\u064A\u0645\u0650");
        t.setTypeface(face);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSp);
        t.setTextColor(pageText());
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 4);
        lp.bottomMargin = Ui.dp(this, 4);
        t.setLayoutParams(lp);
        return t;
    }

    private View ayahText(int from, int to, java.util.Set<Integer> marks) {
        final int accent = pageAccent();
        final int warn = Ui.color(this, R.color.warn);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        final int[] sts = new int[to - from], ens = new int[to - from];
        for (int k = from; k < to; k++) {
            final int ayah = k;
            int st = sb.length();
            sb.append(d.text[k]);
            int mk = sb.length();
            sb.append("\u00A0\uFD3F").append(QuranData.ar(d.num[k])).append("\uFD3E");
            int en = sb.length();
            sb.append(' ');
            sb.setSpan(new ForegroundColorSpan(marks.contains(k) ? warn : accent), mk, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new RelativeSizeSpan(0.8f), mk, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            sts[k - from] = st;
            ens[k - from] = en;
            sb.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    select(ayah);
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    ds.setUnderlineText(false);
                }
            }, st, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        AyahTextView t = new AyahTextView(this);
        t.setText(sb);
        t.setTag(new Seg(from, to, sts, ens));
        t.setTypeface(face);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSp);
        t.setTextColor(pageText());
        t.setLineSpacing(0f, 1.6f);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setGravity(Gravity.START);
        t.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
        t.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
        if (Build.VERSION.SDK_INT >= 26) t.setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD);
        t.setMovementMethod(LinkMovementMethod.getInstance());
        t.setHighlightColor(Color.TRANSPARENT);
        t.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 6);
        t.setLayoutParams(lp);
        applyHighlights(t);
        return t;
    }

    /** Paints the bubble behind the selected and the recited ayah without rebuilding the page. */
    private void applyHighlights(AyahTextView t) {
        if (!(t.getTag() instanceof Seg)) return;
        Seg sg = (Seg) t.getTag();
        int[] rr = new int[4], cc = new int[2];
        int cnt = 0;
        for (int k = sg.from; k < sg.to && cnt < 2; k++) {
            if (k != selected && !(k == playing && syncMode != 2)) continue;
            rr[cnt * 2] = sg.st[k - sg.from];
            rr[cnt * 2 + 1] = sg.en[k - sg.from];
            cc[cnt] = Ui.alpha(pageText(), 0xFF);
            cnt++;
        }
        t.setHighlights(java.util.Arrays.copyOf(rr, cnt * 2), java.util.Arrays.copyOf(cc, cnt));
    }

    private void refreshHighlights() {
        for (int i = 0; i < pager.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = pager.getChildViewHolder(pager.getChildAt(i));
            if (!(vh instanceof PageVH)) continue;
            LinearLayout c = ((PageVH) vh).content;
            for (int k = 0; k < c.getChildCount(); k++) {
                View v = c.getChildAt(k);
                if (v instanceof AyahTextView) applyHighlights((AyahTextView) v);
            }
        }
    }

    private final QuranPlayer.Listener audioListener = new QuranPlayer.Listener() {
        @Override
        public void onAyah(int ayah) {
            playing = ayah;
            clearWord();
            refreshHighlights();
            wave.setAyah(ayah, QuranData.ar(d.num[ayah]));
            updatePill();
            follow(ayah);
        }

        @Override
        public void onState(boolean on) {
            playBtn.setImageResource(on ? R.drawable.ic_pause_fill : R.drawable.ic_play_fill);
            updatePill();
            if (!on) clearWord();
            if (!on && !player.canResume() && playing >= 0) {
                playing = -1;
                refreshHighlights();
            }
        }

        @Override
        public void onError() {
            Ui.toast(QuranReaderActivity.this, getString(R.string.quran_audio_err));
        }
    };

    private void togglePlay() {
        if (d == null) return;
        player.listener = audioListener;
        if (player.isPlaying()) {
            player.pause();
        } else if (player.canResume()) {
            player.resume();
        } else {
            int from = selected >= 0 ? selected : d.pageFirst[Math.max(0, curPos) + 1];
            player.play(this, d, QuranAudio.current(this), from);
        }
    }

    @Override
    protected void onDestroy() {
        if (dock != null) dock.removeCallbacks(tick);
        if (pager != null) pager.removeCallbacks(autoStep);
        if (badge != null) badge.removeCallbacks(hideBadge);
        if (player.listener == audioListener) {
            player.listener = null;
            player.stop();
        }
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        saveProgress();
        if (autoOn) setAuto(false);
        super.onPause();
    }
}
