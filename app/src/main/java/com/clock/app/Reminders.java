package com.clock.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;

final class Reminders {
    private Reminders() {
    }

    static final int AYAH = 0, QURAN_DUA = 1, DUA = 2, DHIKR = 3, CUSTOM = 4;
    private static final String KEY = "reminders_v1", CH = "remind_sound", CH_QUIET = "remind_quiet", TAG = "remind";

    static final class Item {
        int id, hour = 8, minute, days = 127, type = AYAH;
        boolean on = true, sound = true;
        String text = "";
    }

    static String typeName(int t) {
        String[] ar = {"آية قرآنية", "دعاء قرآني", "دعاء", "ذكر", "نص خاص"};
        String[] en = {"Ayah", "Quranic dua", "Dua", "Dhikr", "My text"};
        int k = Math.max(0, Math.min(4, t));
        return Lang.isAr() ? ar[k] : en[k];
    }

    static synchronized List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Store.raw(c, KEY));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item r = new Item();
                r.id = o.getInt("id");
                r.hour = o.getInt("h");
                r.minute = o.getInt("m");
                r.days = o.getInt("d");
                r.type = o.getInt("t");
                r.on = o.getBoolean("on");
                r.sound = o.optBoolean("s", true);
                r.text = o.optString("x", "");
                out.add(r);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void write(Context c, List<Item> items) {
        JSONArray a = new JSONArray();
        for (Item r : items) {
            try {
                a.put(new JSONObject().put("id", r.id).put("h", r.hour).put("m", r.minute).put("d", r.days)
                        .put("t", r.type).put("on", r.on).put("s", r.sound).put("x", r.text));
            } catch (Exception ignored) {
            }
        }
        Store.putRaw(c, KEY, a.toString());
    }

    static synchronized void put(Context c, Item item) {
        List<Item> l = list(c);
        if (item.id == 0) {
            int max = 0;
            for (Item r : l) max = Math.max(max, r.id);
            item.id = max + 1;
        }
        boolean found = false;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id == item.id) {
                l.set(i, item);
                found = true;
            }
        }
        if (!found) l.add(item);
        write(c, l);
        schedule(c, item);
    }

    static synchronized void remove(Context c, int id) {
        List<Item> l = list(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == id) l.remove(i);
        write(c, l);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(fire(c, id));
    }

    private static PendingIntent fire(Context c, int id) {
        Intent i = new Intent(c, ReminderReceiver.class).setData(Uri.parse("clock://remind/" + id)).putExtra("id", id);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static long nextAt(Item r) {
        long now = System.currentTimeMillis();
        for (int off = 0; off <= 7; off++) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_YEAR, off);
            c.set(Calendar.HOUR_OF_DAY, r.hour);
            c.set(Calendar.MINUTE, r.minute);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            int bit = 1 << (c.get(Calendar.DAY_OF_WEEK) - 1);
            if ((r.days & bit) != 0 && c.getTimeInMillis() > now + 1000) return c.getTimeInMillis();
        }
        return 0;
    }

    static void schedule(Context c, Item r) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = fire(c, r.id);
        am.cancel(pi);
        long at = r.on ? nextAt(r) : 0;
        if (at <= 0) return;
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static void rescheduleAll(Context c) {
        for (Item r : list(c)) schedule(c, r);
    }

    static void show(Context c, Item r) {
        Random rnd = new Random();
        String body = r.text, source = "";
        int ayah = -1;
        if (r.type == AYAH) {
            QuranData d = QuranData.peek(c);
            if (d != null) {
                for (int i = 0; i < 60; i++) {
                    ayah = rnd.nextInt(QuranData.AYAHS);
                    if (d.text[ayah].length() > 30 && d.text[ayah].length() < 220) break;
                }
                body = "\uFD3F" + d.text[ayah] + "\uFD3E";
                source = d.surahShort(d.surahOf[ayah]) + " \u00B7 " + QuranData.num(d.num[ayah]);
            }
        }
        if (r.type != CUSTOM && (r.type != AYAH || ayah < 0)) {
            int kind = r.type == DHIKR ? WCfg.K_DHIKR : WCfg.K_DUA;
            List<DhikrLib.Item> pool = new ArrayList<>();
            for (DhikrLib.Item it : DhikrLib.pool(c, kind, "")) {
                if ((r.type != QURAN_DUA && r.type != AYAH) || it.quran) pool.add(it);
            }
            if (!pool.isEmpty()) {
                DhikrLib.Item it = pool.get(rnd.nextInt(pool.size()));
                body = it.display();
                source = it.sourceLine();
            }
        }
        if (body.isEmpty()) body = typeName(r.type);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(CH, Lang.isAr() ? "التذكيرات" : "Reminders", NotificationManager.IMPORTANCE_HIGH));
                NotificationChannel q = new NotificationChannel(CH_QUIET, Lang.isAr() ? "التذكيرات الصامتة" : "Silent reminders", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(q);
            }
        }
        Intent open = ayah >= 0
                ? new Intent(c, QuranReaderActivity.class).putExtra(QuranReaderActivity.EXTRA_PAGE, (int) QuranData.peek(c).page[ayah])
                .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah).putExtra(QuranReaderActivity.EXTRA_HIGHLIGHT, true)
                : new Intent(c, RemindersActivity.class);
        open.setData(Uri.parse("clock://remindopen/" + r.id));
        PendingIntent tap = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String full = source.isEmpty() ? body : body + "\n\n" + source;
        Intent send = Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, full), null);
        PendingIntent share = PendingIntent.getActivity(c, r.id, send, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new NotificationCompat.Builder(c, r.sound ? CH : CH_QUIET)
                .setSmallIcon(R.drawable.ic_bell)
                .setContentTitle(typeName(r.type))
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(full))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .setPriority(r.sound ? NotificationCompat.PRIORITY_HIGH : NotificationCompat.PRIORITY_LOW)
                .addAction(R.drawable.ic_share, Lang.isAr() ? "مشاركة" : "Share", share)
                .build();
        try {
            NotificationManagerCompat.from(c).notify(TAG, r.id, n);
        } catch (SecurityException ignored) {
        }
    }
}
