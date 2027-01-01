package com.clock.app;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.clock.app.glass.GlassView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.splashscreen.SplashScreen;

/** Clock, Alarms, Timers and Tasks live here as four tabs; Settings is its own screen. */
public class MainActivity extends BaseActivity implements TabView.Host {
    static final String A_NEW_ALARM = "app.clock.action.NEW_ALARM";
    static final String A_NEW_TIMER = "app.clock.action.NEW_TIMER";
    static final String A_NEW_TASK = "app.clock.action.NEW_TASK";
    /** From the Semo Calendar: opens the new-alarm sheet prefilled (hour, minute, label); the person presses Save. */
    static final String A_SEMO_ALARM = "app.semo.clock.NEW_ALARM";

    private final TabView[] tabs = new TabView[4];
    private NavBar nav;
    private LinearLayout rootView;
    private boolean revealed;
    private int tab = NavBar.CLOCK;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private OnBackPressedCallback backCb;
    private View pill;
    private TextView pillMsg;
    private Runnable undoAction;
    private final Runnable hideUndo = this::hidePill;
    private final Runnable onBus = this::refreshAll;
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (tabs[tab] != null) tabs[tab].tick();
            ui.postDelayed(this, 1000 - System.currentTimeMillis() % 1000);
        }
    };

    private final ActivityResultLauncher<String> notifPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> { });

    private final ActivityResultLauncher<Intent> cityLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                Intent d = r.getData();
                if (r.getResultCode() == RESULT_OK && d != null && d.getStringExtra("zone") != null) {
                    WorldClockView.addZone(this, d.getStringExtra("zone"));
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen splash = SplashScreen.installSplashScreen(this);
        splash.setOnExitAnimationListener(provider -> {
            try {
                final View sv = provider.getView();
                View ic = provider.getIconView();
                long wait = 0;
                try {
                    long end = provider.getIconAnimationStartMillis() + provider.getIconAnimationDurationMillis();
                    wait = Math.max(0L, Math.min(120L, end - System.currentTimeMillis()));
                } catch (Throwable ignored) {
                }
                final long delay = wait;
                reveal(delay + 90);
                if (ic != null) {
                    ic.animate().setStartDelay(delay).scaleX(1.12f).scaleY(1.12f).alpha(0f).setDuration(Anim.D_MED)
                            .setInterpolator(Anim.IN).start();
                }
                if (sv != null) {
                    sv.animate().setStartDelay(delay + 90).alpha(0f).setDuration(Anim.D_MED).setInterpolator(Anim.OUT)
                            .withEndAction(provider::remove).start();
                } else {
                    provider.remove();
                }
            } catch (Throwable t) {
                reveal(0);
                try {
                    provider.remove();
                } catch (Throwable ignored) {
                }
            }
        });
        super.onCreate(savedInstanceState);
        DhikrSync.maybe(getApplicationContext());
        LinearLayout root = new LinearLayout(this);
        rootView = root;
        root.setOrientation(LinearLayout.VERTICAL);
        FrameLayout stage = new FrameLayout(this);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        // the app opens like iOS: the content settles from slightly zoomed-in once the splash lets go
        root.setAlpha(0f);
        root.setScaleX(1.05f);
        root.setScaleY(1.05f);
        ui.postDelayed(() -> reveal(0), 1600);
        ui.postDelayed(() -> Updater.autoCheck(this), 5000);

        tabs[0] = new WorldClockView(this, this);
        tabs[1] = new AlarmsView(this, this);
        tabs[2] = new TimersView(this, this);
        tabs[3] = new TasksView(this, this);
        for (TabView t : tabs) stage.addView(t, new FrameLayout.LayoutParams(-1, -1));

        final GlassView pillPanel = Glass.panel(this, 100, Glass.panelFill(this));
        pill = pillPanel;
        LinearLayout pillRow = new LinearLayout(this);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillRow.setPadding(Ui.dp(this, 20), Ui.dp(this, 11), Ui.dp(this, 18), Ui.dp(this, 11));
        pillMsg = Ui.text(this, "", 15, R.color.text_primary);
        pillMsg.setTypeface(Ui.medium());
        pillRow.addView(pillMsg);
        TextView act = Ui.text(this, getString(R.string.undo), 15, R.color.accent);
        act.setTypeface(Ui.medium());
        act.setPadding(Ui.dp(this, 16), 0, 0, 0);
        act.setOnClickListener(v -> {
            Runnable r = undoAction;
            hidePill();
            if (r != null) r.run();
        });
        pillRow.addView(act);
        pillPanel.addView(pillRow, new FrameLayout.LayoutParams(-2, -2));
        pill.setVisibility(View.GONE);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        glassOverlay().addView(pill, pl);

        nav = NavBar.attach(this, NavBar.CLOCK, idx -> {
            if (idx == NavBar.SETTINGS) startActivity(new Intent(this, SettingsActivity.class));
            else showTab(idx);
        });
        nav.setOnReselect(idx -> {
            if (idx < 4) tabs[idx].scrollToTop();
        });
        // the bar floats over the tabs: their lists scroll underneath it and the undo pill rides above it
        setOnGlassInsets(this::layoutAboveBar);
        nav.view().addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot) layoutAboveBar();
        });
        nav.view().post(this::layoutAboveBar);

        backCb = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                showTab(NavBar.CLOCK);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCb);

        showTab(NavBar.CLOCK, false);
        if (savedInstanceState == null) handle(getIntent());

        if (Build.VERSION.SDK_INT >= 33 && !Store.askedNotifications(this)
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Store.setAskedNotifications(this);
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private void layoutAboveBar() {
        if (nav == null || pill == null) return;
        nav.setBottomInset(glassInsetBottom());
        int h = nav.height();
        if (h <= 0) return;
        int room = h + Ui.dp(this, 10) + glassInsetBottom();
        setGlassReserved(h + Ui.dp(this, 10));
        for (TabView t : tabs) {
            if (t != null) Glass.padBottom(t, h + Ui.dp(this, 22));
        }
        FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) pill.getLayoutParams();
        int want = room + Ui.dp(this, 12);
        if (pl.bottomMargin != want) {
            pl.bottomMargin = want;
            pill.setLayoutParams(pl);
        }
    }

    /** Fades the content in and lets the tab bar rise with a soft spring. Runs once. */
    private void reveal(long delay) {
        if (revealed || rootView == null) return;
        revealed = true;
        rootView.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(Anim.D_LONG)
                .setInterpolator(Anim.OUT).start();
        if (nav != null) {
            View bar = nav.view();
            bar.setTranslationY(Ui.dp(this, 90));
            bar.animate().translationY(0f).setStartDelay(delay + 120).setDuration(Anim.D_LONG).setInterpolator(Anim.SPRING).start();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handle(intent);
    }

    private void handle(Intent in) {
        try {
            handleIntent(in);
        } catch (Throwable t) {
            // an unexpected intent from another app must never crash the clock
        }
    }

    private void handleIntent(Intent in) {
        if (in == null) return;
        String a = in.getAction();
        if (A_NEW_ALARM.equals(a)) {
            showTab(NavBar.ALARMS);
            editAlarm(0);
        } else if (A_SEMO_ALARM.equals(a)) {
            showTab(NavBar.ALARMS);
            int h = in.getIntExtra("hour", -1), m = in.getIntExtra("minute", 0);
            String label = in.getStringExtra("label");
            Intent ed = new Intent(this, AlarmEditActivity.class).putExtra("id", 0);
            if (h >= 0 && h < 24 && m >= 0 && m < 60) {
                ed.putExtra("pre_h", h).putExtra("pre_m", m);
                long date = in.getLongExtra("date", 0L);
                if (date > System.currentTimeMillis() - 24L * 3600 * 1000) ed.putExtra("pre_date", date);
                if (label != null) ed.putExtra("pre_label", label.length() > 60 ? label.substring(0, 60) : label);
            }
            Ui.openSheet(this, ed);
        } else if (A_NEW_TIMER.equals(a)) {
            showTab(NavBar.TIMERS);
        } else if (A_NEW_TASK.equals(a)) {
            showTab(NavBar.TASKS);
            editTask(0);
        } else if (Intent.ACTION_VIEW.equals(a) || Intent.ACTION_SEND.equals(a)) {
            if ("application/zip".equals(in.getType())) {
                Intent share = new Intent(in).setClass(this, AudioShareActivity.class);
                share.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(share);
            }
        } else if (in.hasExtra("tab")) {
            int t = in.getIntExtra("tab", NavBar.CLOCK);
            if (t >= 0 && t <= NavBar.TASKS) showTab(t);
        }
        in.setAction(null);
        in.removeExtra("tab");
    }

    private void showTab(int i) {
        showTab(i, true);
    }

    private void showTab(int i, boolean animate) {
        int prev = tab;
        tab = i;
        for (int k = 0; k < tabs.length; k++) tabs[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
        tabs[i].refresh();
        tabs[i].animate().cancel();
        if (animate && prev != i) {
            float dir = i > prev ? 1f : -1f;
            tabs[i].setAlpha(0f);
            tabs[i].setTranslationX(dir * Ui.dp(this, 26));
            tabs[i].animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(Anim.D_MED).setInterpolator(Anim.OUT).start();
        } else {
            tabs[i].setAlpha(1f);
            tabs[i].setTranslationX(0f);
        }
        nav.render(i);
        backCb.setEnabled(i != NavBar.CLOCK);
    }

    private void refreshAll() {
        if (tabs[tab] != null) tabs[tab].refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Bus.listen(onBus);
        refreshAll();
        PrayerTimes.autoRefresh(this, null);
        ui.removeCallbacks(ticker);
        ui.post(ticker);
    }

    @Override
    protected void onPause() {
        Bus.unlisten(onBus);
        ui.removeCallbacks(ticker);
        super.onPause();
    }

    // ---- TabView.Host

    @Override
    public void undo(CharSequence message, Runnable undo) {
        undoAction = undo;
        pillMsg.setText(message);
        pill.animate().cancel();
        pill.setVisibility(View.VISIBLE);
        pill.setAlpha(0f);
        pill.setTranslationY(Ui.dp(this, 36));
        pill.setScaleX(0.92f);
        pill.setScaleY(0.92f);
        pill.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(Anim.D_LONG)
                .setInterpolator(Anim.SPRING).start();
        ui.removeCallbacks(hideUndo);
        ui.postDelayed(hideUndo, 4500);
    }

    private void hidePill() {
        undoAction = null;
        ui.removeCallbacks(hideUndo);
        if (pill.getVisibility() != View.VISIBLE) return;
        pill.animate().cancel();
        pill.animate().alpha(0f).translationY(Ui.dp(this, 20)).setStartDelay(0).setDuration(Anim.D_SHORT)
                .setInterpolator(Anim.IN).withEndAction(() -> pill.setVisibility(View.GONE)).start();
    }

    @Override
    public void editAlarm(int id) {
        Ui.openSheet(this, new Intent(this, AlarmEditActivity.class).putExtra("id", id));
    }

    @Override
    public void editTask(int id) {
        Ui.openSheet(this, new Intent(this, TaskEditActivity.class).putExtra("id", id));
    }

    @Override
    public void pickCity() {
        cityLauncher.launch(new Intent(this, CityPickerActivity.class));
    }
}
