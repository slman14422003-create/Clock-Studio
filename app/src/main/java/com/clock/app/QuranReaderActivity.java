package com.clock.app;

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
    private FrameLayout.LayoutParams selLp;
    private final Runnable hideBadge = new Runnable() {
        @Override
        public void run() {
            if (badge != null) badge.animate().alpha(0f).setDuration(Anim.D_MED).start();
        }
    };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (pill == null || pill.getVisibility() != View.VISIBLE) return;
            int dur = player.duration();
            if (dur > 0) wave.setProgress(player.position() / (float) dur);
            pill.postDelayed(this, 90);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        applyKeepOn();
        try {
            readBg = Math.max(0, Math.min(2, Integer.parseInt(Store.raw(this, "quran_read_bg"))));
        } catch (Exception ignored) {
        }
        try {
            String f = Store.raw(this, "quran_font");
            if (f != null && !f.isEmpty()) fontSp = Math.max(MIN_FONT, Math.min(MAX_FONT, Integer.parseInt(f)));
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
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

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
        main.addView(playerPill());

        loading = Ui.text(this, getString(R.string.quran_loading), 16, R.color.text_secondary);
        loading.setGravity(Gravity.CENTER);
        root.addView(loading, new FrameLayout.LayoutParams(-1, -1));

        buildSelectionBar();
        buildBadge();
        setContentView(root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            androidx.core.graphics.Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return insets;
        });

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (selected >= 0) {
                    select(-1);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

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
        TextView minus = Ui.chipView(this, "A\u2212", v -> changeFont(-2));
        TextView plus = Ui.chipView(this, "A+", v -> changeFont(2));
        ((LinearLayout.LayoutParams) minus.getLayoutParams()).setMarginEnd(Ui.dp(this, 6));
        ((LinearLayout.LayoutParams) plus.getLayoutParams()).setMarginEnd(0);
        minus.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        plus.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        playBtn = Ui.iconButton(this, R.drawable.ic_play_fill, R.string.quran_play, true, v -> togglePlay());
        ImageButton more = Ui.iconButton(this, R.drawable.ic_more, R.string.quran_more, false, v -> showMenu());
        bar.addView(minus);
        bar.addView(plus);
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        pb.setMarginStart(Ui.dp(this, 6));
        bar.addView(playBtn, pb);
        LinearLayout.LayoutParams mb = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        mb.setMarginStart(Ui.dp(this, 6));
        bar.addView(more, mb);
        return bar;
    }

    private View playerPill() {
        pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        pill.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        GradientDrawable pbg = Ui.rect(Ui.alpha(Ui.color(this, R.color.surface_high), 0xF0), Ui.dpf(this, 30));
        pbg.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.color(this, R.color.text_secondary), 0x30));
        pill.setBackground(pbg);
        pill.setElevation(Ui.dpf(this, 6));
        pill.setVisibility(View.GONE);
        ImageButton prev = Ui.iconButton(this, R.drawable.ic_ayah_prev, R.string.quran_prev_ayah, false, v -> player.previous());
        pillPlay = Ui.iconButton(this, R.drawable.ic_play_fill, R.string.quran_play, true, v -> togglePlay());
        ImageButton next = Ui.iconButton(this, R.drawable.ic_ayah_next, R.string.quran_next_ayah, false, v -> player.next());
        pill.addView(prev, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
        pl.setMarginStart(Ui.dp(this, 4));
        pl.setMarginEnd(Ui.dp(this, 4));
        pill.addView(pillPlay, pl);
        pill.addView(next, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        wave = new WaveView(this);
        wave.setColors(Ui.color(this, R.color.accent_text), Ui.alpha(Ui.color(this, R.color.text_secondary), 0x66));
        wave.seek = f -> player.seekFraction(f);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, Ui.dp(this, 64), 1f);
        wl.setMarginStart(Ui.dp(this, 8));
        pill.addView(wave, wl);
        ImageButton rec = Ui.iconButton(this, R.drawable.ic_mic, R.string.quran_reciter, false, v -> showReciters());
        pill.addView(rec, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 4));
        pill.setLayoutParams(lp);
        return pill;
    }

    private void updatePill() {
        if (pill == null) return;
        boolean show = player.isPlaying() || player.canResume();
        pillPlay.setImageResource(player.isPlaying() ? R.drawable.ic_pause_fill : R.drawable.ic_play_fill);
        wave.setLive(player.isPlaying());
        boolean was = pill.getVisibility() == View.VISIBLE;
        pill.setVisibility(show ? View.VISIBLE : View.GONE);
        if (selLp != null && selBar != null) {
            selLp.bottomMargin = Ui.dp(this, show ? 144 : 56);
            selBar.setLayoutParams(selLp);
        }
        pill.removeCallbacks(tick);
        if (show) {
            if (!was) {
                pill.setAlpha(0f);
                pill.setTranslationY(Ui.dp(this, 16));
                pill.animate().alpha(1f).translationY(0f).setDuration(Anim.D_MED).setInterpolator(Anim.OUT).start();
            }
            pill.post(tick);
        }
    }

    private void buildSelectionBar() {
        selBar = new LinearLayout(this);
        selBar.setOrientation(LinearLayout.VERTICAL);
        selBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 12));
        GradientDrawable bg = Ui.rect(Ui.color(this, R.color.surface_high), Ui.dpf(this, 28));
        bg.setStroke(Ui.dp(this, 1), Ui.alpha(Ui.color(this, R.color.text_secondary), 0x38));
        selBar.setBackground(bg);
        selBar.setElevation(Ui.dpf(this, 16));
        selBar.setVisibility(View.GONE);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(Ui.dp(this, 6), 0, 0, 0);
        selText = Ui.text(this, "", 15, R.color.text_secondary);
        selText.setTypeface(Ui.medium());
        selText.setSingleLine(true);
        head.addView(selText, new LinearLayout.LayoutParams(0, -2, 1f));
        selDl = Ui.iconButton(this, R.drawable.ic_download, R.string.ayah_dl, false, v -> downloadSelected());
        selMark = Ui.iconButton(this, R.drawable.ic_bookmark, R.string.quran_marks, false, v -> toggleMark());
        ImageButton close = Ui.iconButton(this, R.drawable.ic_x, R.string.cancel, false, v -> select(-1));
        head.addView(selDl, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        head.addView(selMark, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        head.addView(close, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        selBar.addView(head);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 4), 0, 0);
        View tafsir = actionPill(R.drawable.ic_quran, R.string.quran_tafsir, true, v -> openTafsir());
        View listen = actionPill(R.drawable.ic_play_fill, R.string.quran_listen_here, false, v -> playSelected());
        View share = actionPill(R.drawable.ic_share, R.string.quran_share, false, v -> share());
        ImageButton copy = Ui.iconButton(this, R.drawable.ic_copy, R.string.quran_copy, false, v -> copy());
        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1.35f);
        t1.setMarginEnd(Ui.dp(this, 8));
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
        t2.setMarginEnd(Ui.dp(this, 8));
        LinearLayout.LayoutParams t3 = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
        t3.setMarginEnd(Ui.dp(this, 6));
        row.addView(tafsir, t1);
        row.addView(listen, t2);
        row.addView(share, t3);
        row.addView(copy, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        selBar.addView(row);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lp.setMargins(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 12));
        selLp = lp;
        root.addView(selBar, lp);
    }

    /** Capsule button with an icon and a label; the primary one is filled with the accent colour. */
    private View actionPill(int icon, int label, boolean primary, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), 0);
        int fg = Ui.color(this, primary ? R.color.on_accent : R.color.text_primary);
        b.setBackground(Ui.rect(Ui.color(this, primary ? R.color.accent : R.color.neutral_soft), Ui.dpf(this, 100)));
        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setImageTintList(ColorStateList.valueOf(fg));
        b.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(15);
        t.setTypeface(Ui.medium());
        t.setTextColor(fg);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(Ui.dp(this, 6));
        b.addView(t, tl);
        b.setOnClickListener(click);
        Ui.press(this, b);
        return b;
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
        new Dlg(this).setTitle(R.string.quran_reciter).setItems(items, (dlg, which) -> {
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

    private int pageBg() {
        if (readBg == 1) return 0xFFF3E7CF;
        if (readBg == 2) return 0xFF0B0B0D;
        return Ui.color(this, R.color.surface);
    }

    private int pageText() {
        if (readBg == 1) return 0xFF3B2A1A;
        if (readBg == 2) return 0xFFE9E6DD;
        return Ui.color(this, R.color.text_primary);
    }

    private int pageSub() {
        if (readBg == 1) return 0xAA3B2A1A;
        if (readBg == 2) return 0xAAE9E6DD;
        return Ui.color(this, R.color.text_secondary);
    }

    private GradientDrawable pageBackground() {
        GradientDrawable g = Ui.rect(pageBg(), Ui.dpf(this, 22));
        g.setStroke(Ui.hairPx(this), Ui.alpha(pageSub(), 0x28));
        return g;
    }

    private void chooseReadBg() {
        String[] labels = {getString(R.string.quran_bg_auto), getString(R.string.quran_bg_paper), getString(R.string.quran_bg_deep)};
        Dlg.choose(this, R.string.quran_bg, labels, readBg, i -> {
            readBg = i;
            Store.putRaw(this, "quran_read_bg", String.valueOf(i));
            rebindAll();
        });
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
                getString(R.string.quran_goto_juz)
        };
        new Dlg(this).setTitle(R.string.quran_more).setItems(items, (dlg, which) -> {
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
        Dlg.choose(this, R.string.quran_goto_surah, labels, cur, i -> jumpToPage(d.surahs[i + 1].page));
    }

    private void chooseJuz() {
        String[] labels = new String[30];
        for (int i = 1; i <= 30; i++) labels[i - 1] = getString(R.string.quran_juz_n, QuranData.num(i));
        int cur = curPos < 0 ? 0 : d.juz[d.pageFirst[Math.max(0, curPos) + 1]] - 1;
        Dlg.choose(this, R.string.quran_goto_juz, labels, cur, i -> jumpToPage(d.juzPage[i + 1]));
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
        float safeBottom = pager.getHeight() - Ui.dp(this, selBar != null && selBar.getVisibility() == View.VISIBLE ? 112 : 24);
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
        rebindAll();
    }

    // ------------------------------------------------------------------ selection

    private void select(int ayah) {
        int old = selected;
        selected = ayah == old ? -1 : ayah;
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
        if (selBar.getVisibility() != View.VISIBLE) {
            selBar.setVisibility(View.VISIBLE);
            selBar.setAlpha(0f);
            selBar.setTranslationY(Ui.dpf(this, 36));
        }
        selBar.animate().alpha(1f).translationY(0f).setDuration(Anim.D_LONG).setInterpolator(Anim.SPRING).start();
    }

    private void hideSelection() {
        selBar.animate().cancel();
        selBar.animate().alpha(0f).translationY(Ui.dpf(this, 30)).setDuration(Anim.D_SHORT).setInterpolator(Anim.IN)
                .withEndAction(() -> {
                    if (selected < 0) selBar.setVisibility(View.GONE);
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
        b.setBackground(Ui.rect(Ui.color(this, R.color.accent_soft), Ui.dpf(this, 14)));
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        TextView n = new TextView(this);
        n.setText(d.surahTitle(s));
        n.setTypeface(face, Typeface.BOLD);
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(20, fontSp - 2));
        n.setTextColor(Ui.color(this, R.color.accent_text));
        n.setGravity(Gravity.CENTER);
        TextView m = new TextView(this);
        m.setText(getString(x.meccan ? R.string.quran_meccan : R.string.quran_medinan) + " \u00B7 "
                + getString(R.string.quran_ayahs, QuranData.num(x.ayahs)));
        m.setTextSize(12);
        m.setTextColor(Ui.color(this, R.color.text_secondary));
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
        final int accent = Ui.color(this, R.color.accent_text);
        final int warn = Ui.color(this, R.color.warn);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        final int[] sts = new int[to - from], ens = new int[to - from];
        for (int k = from; k < to; k++) {
            final int ayah = k;
            int st = sb.length();
            sb.append(d.text[k]);
            int mk = sb.length();
            sb.append(" \uFD3F").append(QuranData.ar(d.num[k])).append("\uFD3E");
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
            if (k != selected && k != playing) continue;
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
            refreshHighlights();
            wave.setAyah(ayah, QuranData.ar(d.num[ayah]));
            updatePill();
            follow(ayah);
        }

        @Override
        public void onState(boolean on) {
            playBtn.setImageResource(on ? R.drawable.ic_pause_fill : R.drawable.ic_play_fill);
            updatePill();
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
        if (pill != null) pill.removeCallbacks(tick);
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
        super.onPause();
    }
}
