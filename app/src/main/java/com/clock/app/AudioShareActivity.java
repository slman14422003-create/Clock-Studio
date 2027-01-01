package com.clock.app;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

public class AudioShareActivity extends BaseActivity {
    private LinearLayout col;
    private TextView count;
    private QuranData d;
    private final Set<File> selected = new LinkedHashSet<>();
    private final Set<String> open = new LinkedHashSet<>();
    private final List<File> all = new ArrayList<>();
    private boolean busy;

    private final ActivityResultLauncher<String[]> picker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) importFrom(uri);
            });

    private final ActivityResultLauncher<String> saver = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"), uri -> {
                if (uri == null) return;
                final List<File> files = new ArrayList<>(selected);
                work(() -> {
                    try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                        AudioPack.write(files, os);
                    }
                    return t2("تم حفظ الملف المضغوط", "Zip saved");
                });
            });

    private interface Job {
        String run() throws Exception;
    }

    private static String t2(String ar, String en) {
        return Lang.isAr() ? ar : en;
    }

    private void work(Job job) {
        if (busy) return;
        busy = true;
        Ui.toast(this, t2("جارٍ التنفيذ…", "Working…"));
        new Thread(() -> {
            String msg;
            try {
                msg = job.run();
            } catch (Throwable e) {
                msg = t2("تعذّر تنفيذ العملية، تأكد من الملف والمساحة", "Failed, check the file and free space");
            }
            final String m = msg;
            runOnUiThread(() -> {
                busy = false;
                if (isFinishing() || isDestroyed()) return;
                if (m != null) Ui.toast(this, m);
                build();
            });
        }).start();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        d = QuranData.peek(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Header hd = new Header(this, t2("مشاركة التلاوات", "Share recitations"));
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> finish()), 0,
                new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        ((LinearLayout.LayoutParams) hd.getChildAt(0).getLayoutParams()).setMarginEnd(Ui.dp(this, 10));
        root.addView(hd);
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        hd.bindScroll(sv);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 12));
        count = Ui.text(this, "", 13, R.color.text_secondary);
        count.setGravity(Gravity.CENTER);
        foot.addView(count, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout actions = new LinearLayout(this);
        actions.addView(button(t2("مشاركة", "Share"), true, v -> share()), weight());
        actions.addView(button(t2("حفظ zip", "Save zip"), false, v -> {
            if (need()) saver.launch("recitations.zip");
        }), weight());
        actions.addView(button(t2("استيراد", "Import"), false, v -> picker.launch(new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"})), weight());
        foot.addView(actions);
        root.addView(foot);
        setContentView(root);
        build();
        if (b == null) incoming(getIntent());
    }

    @SuppressWarnings("deprecation")
    private void incoming(Intent i) {
        if (i == null) return;
        Uri u = null;
        if (Intent.ACTION_VIEW.equals(i.getAction())) u = i.getData();
        else if (Intent.ACTION_SEND.equals(i.getAction())) u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u == null || !"content".equals(u.getScheme())) return;
        final Uri uri = u;
        new Dlg(this).setTitle(t2("استيراد التلاوات من الملف؟", "Import recitations from this file?"))
                .setPositiveButton(t2("استيراد", "Import"), (x, w) -> importFrom(uri))
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void importFrom(Uri uri) {
        work(() -> {
            int[] r = AudioPack.read(getApplicationContext(), uri);
            if (r[0] + r[1] == 0) return t2("الملف لا يحتوي تلاوات", "No recitations in this file");
            return t2("أُضيف " + r[0] + " · موجود مسبقاً " + r[1], "Added " + r[0] + " · already there " + r[1]);
        });
    }

    private TextView button(String label, boolean primary, View.OnClickListener click) {
        TextView t = Ui.text(this, label, 15, primary ? R.color.on_accent : R.color.text_primary);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.rect(Ui.color(this, primary ? R.color.glass_primary : R.color.neutral_soft), Ui.dpf(this, 16)));
        Ui.press(this, t);
        t.setOnClickListener(click);
        return t;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 48), 1f);
        lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 6), Ui.dp(this, 3), 0);
        return lp;
    }

    private boolean need() {
        if (!selected.isEmpty()) return true;
        Ui.toast(this, t2("حدّد آية أو أكثر", "Select at least one ayah"));
        return false;
    }

    private void share() {
        if (!need()) return;
        final List<File> files = new ArrayList<>(selected);
        work(() -> {
            File dir = new File(getCacheDir(), "share");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("dir");
            File[] old = dir.listFiles();
            if (old != null) {
                for (File o : old) if (o.getName().endsWith(".zip") && o.lastModified() < System.currentTimeMillis() - 3600000L) o.delete();
            }
            File zip = new File(dir, "recitations_" + System.currentTimeMillis() + ".zip");
            try (OutputStream os = new FileOutputStream(zip)) {
                AudioPack.write(files, os);
            }
            Uri u = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", zip);
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("", u));
                startActivity(Intent.createChooser(i, t2("مشاركة التلاوات", "Share recitations")));
            });
            return null;
        });
    }

    private void counter() {
        long bytes = 0;
        for (File f : selected) bytes += f.length();
        count.setText(t2("المحدد: ", "Selected: ") + QuranData.num(selected.size()) + " · "
                + android.text.format.Formatter.formatShortFileSize(this, bytes));
    }

    private CheckBox box(String label, boolean checked) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setTextSize(15);
        c.setTextColor(Ui.color(this, R.color.text_primary));
        c.setChecked(checked);
        c.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        return c;
    }

    private String surahName(int s) {
        return d != null ? d.surahShort(s) : t2("سورة ", "Surah ") + QuranData.num(s);
    }

    private void build() {
        col.removeAllViews();
        all.clear();
        for (QuranAudio.Reciter r : QuranAudio.RECITERS) {
            File[] files = new File(new File(getFilesDir(), "audio"), r.folder).listFiles((dir, n) -> n.matches("\\d{6}\\.mp3"));
            if (files == null || files.length == 0) continue;
            Arrays.sort(files);
            TreeMap<Integer, List<File>> bySurah = new TreeMap<>();
            for (File f : files) {
                int s = Integer.parseInt(f.getName().substring(0, 3));
                if (s < 1 || s > 114) continue;
                if (!bySurah.containsKey(s)) bySurah.put(s, new ArrayList<>());
                bySurah.get(s).add(f);
                all.add(f);
            }
            col.addView(Ui.sectionTitle(this, r.name()));
            for (java.util.Map.Entry<Integer, List<File>> e : bySurah.entrySet()) group(r, e.getKey(), e.getValue());
        }
        selected.retainAll(all);
        if (all.isEmpty()) {
            col.addView(Ui.footnote(this, t2("لا توجد تلاوات محمّلة. حمّل من شاشة التلاوة أو استورد ملفاً.",
                    "Nothing downloaded yet. Download a recitation or import a file.")));
        } else {
            CheckBox every = box(t2("تحديد الكل", "Select all"), selected.size() == all.size());
            every.setOnClickListener(v -> {
                if (every.isChecked()) selected.addAll(all);
                else selected.clear();
                build();
            });
            col.addView(every, 0);
        }
        counter();
    }

    private void group(QuranAudio.Reciter r, int s, List<File> files) {
        final String key = r.folder + s;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rect(Ui.color(this, R.color.surface), Ui.dpf(this, 16)));
        card.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        CheckBox whole = box(surahName(s) + "  (" + QuranData.num(files.size()) + ")", selected.containsAll(files));
        whole.setOnClickListener(v -> {
            if (whole.isChecked()) selected.addAll(files);
            else selected.removeAll(files);
            build();
        });
        head.addView(whole, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView arrow = Ui.text(this, open.contains(key) ? "▴" : "▾", 22, R.color.accent_text);
        arrow.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        arrow.setOnClickListener(v -> {
            if (!open.remove(key)) open.add(key);
            build();
        });
        head.addView(arrow);
        card.addView(head);
        if (open.contains(key)) {
            for (File f : files) {
                int a = Integer.parseInt(f.getName().substring(3, 6));
                CheckBox one = box(t2("الآية ", "Ayah ") + QuranData.num(a), selected.contains(f));
                one.setOnClickListener(v -> {
                    if (one.isChecked()) selected.add(f);
                    else selected.remove(f);
                    whole.setChecked(selected.containsAll(files));
                    counter();
                });
                card.addView(one);
            }
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 8);
        col.addView(card, lp);
    }
}
