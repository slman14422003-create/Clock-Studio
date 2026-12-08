package com.clock.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receives every scheduled trigger (alarm, snooze, timer, task) and the buttons of the notifications. */
public class ClockReceiver extends BroadcastReceiver {
    static final String A_TIMER_PAUSE = "app.clock.action.TIMER_PAUSE";
    static final String A_TIMER_RESUME = "app.clock.action.TIMER_RESUME";
    static final String A_TIMER_CANCEL = "app.clock.action.TIMER_CANCEL";
    static final String A_TASK_DONE = "app.clock.action.TASK_DONE";
    static final String A_TASK_LATER = "app.clock.action.TASK_LATER";
    static final String A_PRAYER_DONE = "app.clock.action.PRAYER_DONE";

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (a == null) return;
        int id = i.getIntExtra("id", 0);
        try {
            if (Sched.ACTION_FIRE.equals(a)) {
                fire(c, i.getStringExtra("kind"), id, Sched.KIND_PRAYER.equals(i.getStringExtra("kind")) ? goAsync() : null);
            } else if (A_TIMER_PAUSE.equals(a)) {
                Timers.pause(c, id);
            } else if (A_TIMER_RESUME.equals(a)) {
                Timers.resume(c, id);
            } else if (A_TIMER_CANCEL.equals(a)) {
                Timers.cancel(c, id);
            } else if (A_TASK_DONE.equals(a)) {
                Tasks.toggle(c, id);
            } else if (A_TASK_LATER.equals(a)) {
                Tasks.postpone(c, id, 10 * 60000L);
            } else if (A_PRAYER_DONE.equals(a)) {
                PrayerLog.markToday(c, id, true);
                Notif.cancelPrayer(c, id);
            }
        } catch (Throwable ignored) {
            // A failure in one trigger must never crash the process that other alarms depend on.
        }
        try {
            Bus.changed();
        } catch (Throwable ignored) {
        }
    }

    /** Starts the ringing service; when the system refuses, the person still gets a visible notification. */
    private static void startRing(Context c, String kind, int id, String label, long chain, String chainLabel) {
        try {
            Ring.start(c, kind, id, label, chain, chainLabel);
        } catch (Throwable e) {
            try {
                Notif.missedRing(c, kind, label);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void fire(Context c, String kind, int id, final PendingResult pending) {
        if (kind == null) {
            if (pending != null) pending.finish();
            return;
        }
        if (Sched.KIND_ALARM.equals(kind)) {
            Alarm a = Alarms.get(c, id);
            if (a == null || !a.enabled) return;
            try {
                Alarms.afterFire(c, a);
            } catch (Throwable ignored) {
            }
            startRing(c, Ring.KIND_ALARM, id, a.label, 0, "");
        } else if (Sched.KIND_SNOOZE.equals(kind)) {
            Alarm a = Alarms.get(c, id);
            if (a == null) return;
            startRing(c, Ring.KIND_ALARM, id, a.label, 0, "");
        } else if (Sched.KIND_TIMER.equals(kind)) {
            TimerItem t = Timers.get(c, id);
            if (t == null || t.state != TimerItem.RUNNING) return;
            Timers.cancel(c, id);
            startRing(c, Ring.KIND_TIMER, id, t.label, t.chain, t.chainLabel);
        } else if (Sched.KIND_TASK.equals(kind)) {
            Task t = Tasks.get(c, id);
            if (t == null || t.done) return;
            Notif.taskDue(c, t);
        } else if (Sched.KIND_BEDTIME.equals(kind)) {
            Bedtime b = Bedtime.load(c);
            if (b.configured && b.enabled) Notif.bedtime(c);
            Bedtime.reschedule(c);
        } else if (Sched.KIND_PRAYER.equals(kind)) {
            try {
                if (id != PrayerTimes.RETRY) {
                    PrayerTimes.Cfg pc = PrayerTimes.cfg(c);
                    boolean adhan = pc.adhan && id >= 0 && id < 10 && id != PrayerTimes.SUNRISE;
                    if (adhan) {
                        String[] names = c.getResources().getStringArray(R.array.prayer_names);
                        try {
                            Ring.start(c, Ring.KIND_ADHAN, id, id < names.length ? names[id] : "", 0, "");
                        } catch (Throwable e) {
                            Notif.prayer(c, id);
                        }
                    } else {
                        Notif.prayer(c, id);
                    }
                }
                PrayerTimes.scheduleNext(c);
            } catch (Throwable t) {
                // fall through: the background refresh below still has to run and release the broadcast
            }
            PrayerTimes.ensureFresh(c, pending == null ? null : pending::finish);
        }
    }
}
