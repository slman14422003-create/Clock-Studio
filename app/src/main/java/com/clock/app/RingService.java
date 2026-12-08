package com.clock.app;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.provider.Settings;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import java.util.TimeZone;

/** Plays the alarm / timer sound, vibrates and shows the full-screen ring notification until it is stopped. */
public class RingService extends Service {
    static final String A_START = "app.clock.action.RING_START";
    static final String A_STOP = "app.clock.action.RING_STOP";
    static final String A_SNOOZE = "app.clock.action.RING_SNOOZE";
    static final String A_PLUS = "app.clock.action.RING_PLUS";
    static final String A_ENDED = "app.clock.action.RING_ENDED";
    private static final int NOTIF_ID = 4242;

    static volatile boolean active;

    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private Vibrator vibrator;
    private PowerManager.WakeLock wakeLock;
    private float vol = 1f;
    private float maxVol = 1f;
    private float rampInc = 0.06f;
    private boolean snoozed;
    private boolean adhanSpecial;
    private AudioManager audio;
    private ContentObserver volumeGuard;
    private int guardVolume = -1;

    private String kind = Ring.KIND_ALARM;
    private int id;
    private String label = "";
    private long chain;
    private String chainLabel = "";

    private final Runnable rampStep = new Runnable() {
        @Override
        public void run() {
            vol = Math.min(maxVol, vol + rampInc);
            applyVolume();
            if (vol < maxVol) h.postDelayed(this, 1000);
        }
    };

    private final Runnable autoStop = () -> {
        if (!Ring.KIND_ADHAN.equals(kind)) Notif.missedRing(this, kind, label);
        end();
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (a == null) {
            if (!active) stopSelf();
            return START_NOT_STICKY;
        }
        switch (a) {
            case A_START:
                begin(i);
                break;
            case A_STOP:
                onStop();
                break;
            case A_SNOOZE:
                if (active && Ring.KIND_ALARM.equals(kind)) {
                    Alarm sa = Alarms.get(this, id);
                    Alarms.snooze(this, id, sa != null && sa.snoozeMin > 0 ? sa.snoozeMin : Store.snoozeMin(this));
                    snoozed = true;
                }
                end();
                break;
            case A_PLUS:
                if (active) Timers.start(this, 60000L, label, 0, "");
                end();
                break;
            default:
                break;
        }
        return START_NOT_STICKY;
    }

    private void begin(Intent i) {
        if (active) stopEffects();
        kind = i.getStringExtra("kind") == null ? Ring.KIND_ALARM : i.getStringExtra("kind");
        id = i.getIntExtra("id", 0);
        label = i.getStringExtra("label") == null ? "" : i.getStringExtra("label");
        chain = i.getLongExtra("chain", 0);
        chainLabel = i.getStringExtra("chainLabel") == null ? "" : i.getStringExtra("chainLabel");
        active = true;
        snoozed = false;
        adhanSpecial = false;
        final boolean adhan = Ring.KIND_ADHAN.equals(kind);
        if (!adhan) startVolumeGuard();

        Alarm al = Ring.KIND_ALARM.equals(kind) ? Alarms.get(this, id) : null;
        boolean vibrate = al != null ? al.vibrate : Store.defaultVibrate(this);
        boolean ramp = al != null && al.ramp;
        String sound = al != null ? al.sound : "";
        if (adhan) {
            ramp = true;
            sound = AdhanSounds.forPrayer(PrayerTimes.cfg(this).adhanSound, id);
            try {
                QuranPlayer.get().pause();
            } catch (Throwable ignored) {
            }
        }

        try {
            ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(al), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } catch (Throwable ignored) {
        }

        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "clock:ring");
            wakeLock.acquire(15 * 60 * 1000L);
        } catch (Exception ignored) {
        }

        maxVol = al != null ? al.volume / 100f : adhan ? 0.9f : 1f;
        rampInc = al != null ? maxVol * 0.9f / Math.max(5, al.rampSec) : adhan ? 0.16f : 0.06f;
        vol = ramp ? Math.min(adhan ? 0.25f : 0.1f, maxVol) : maxVol;
        startSound(sound);
        if (ramp) h.postDelayed(rampStep, 1000);
        if (vibrate) startVibration();
        int stopMin = al != null && al.silenceMin > 0 ? al.silenceMin : Store.silenceMin(this);
        if (adhan) stopMin = adhanSpecial ? 8 : 1;
        h.postDelayed(autoStop, stopMin * 60000L);
        try {
            startActivity(activityIntent());
        } catch (Exception ignored) {
        }
    }

    private Intent activityIntent() {
        return new Intent(this, RingActivity.class)
                .putExtra("kind", kind).putExtra("id", id).putExtra("label", label)
                .putExtra("chain", chain).putExtra("chainLabel", chainLabel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    private PendingIntent svc(String action, int req) {
        Intent i = new Intent(this, RingService.class).setAction(action);
        return PendingIntent.getService(this, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification buildNotification(Alarm al) {
        boolean isAlarm = Ring.KIND_ALARM.equals(kind);
        if (Ring.KIND_ADHAN.equals(kind)) return buildAdhanNotification();
        String title = getString(isAlarm ? R.string.alarm : R.string.timer);
        String text = label.isEmpty()
                ? (isAlarm ? Fmt.time(this, System.currentTimeMillis(), TimeZone.getDefault(), false) : getString(R.string.timer_done))
                : label;
        PendingIntent full = PendingIntent.getActivity(this, 7, activityIntent(), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, Notif.CH_RING)
                .setSmallIcon(isAlarm ? R.drawable.ic_alarm : R.drawable.ic_timer)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(full, true)
                .setContentIntent(full);
        boolean canSnooze = !isAlarm || al == null || al.snooze;
        if (canSnooze) {
            b.addAction(0, getString(isAlarm ? R.string.snooze : R.string.plus_one), svc(isAlarm ? A_SNOOZE : A_PLUS, 2));
        }
        boolean challenge = al != null && al.challenge;
        b.addAction(0, getString(R.string.stop), challenge ? full : svc(A_STOP, 3));
        return b.build();
    }

    private Notification buildAdhanNotification() {
        PendingIntent full = PendingIntent.getActivity(this, 7, activityIntent(), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        return new NotificationCompat.Builder(this, Notif.CH_RING)
                .setSmallIcon(R.drawable.ic_mosque)
                .setContentTitle(getString(R.string.adhan_now, label))
                .setContentText(g.place)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .addAction(0, getString(R.string.stop), svc(A_STOP, 3))
                .build();
    }

    private void startSound(String sound) {
        final boolean adhan = Ring.KIND_ADHAN.equals(kind);
        Uri uri = null;
        if (sound != null && !sound.isEmpty()) {
            try {
                uri = sound.startsWith("raw:") ? AdhanSounds.uri(this, sound) : Uri.parse(sound);
                adhanSpecial = adhan && uri != null;
            } catch (Exception ignored) {
            }
        }
        if (adhan && uri == null) {
            uri = AdhanSounds.uri(this, AdhanSounds.DEFAULT);
            if (uri != null) adhanSpecial = true;
        }
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        if (uri == null) return;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            mp.setDataSource(this, uri);
            mp.setLooping(!(adhan && adhanSpecial));
            if (adhan && adhanSpecial) mp.setOnCompletionListener(x -> end());
            mp.prepare();
            mp.setVolume(vol, vol);
            mp.start();
            player = mp;
        } catch (Exception e) {
            adhanSpecial = false;
            if (sound != null && !sound.isEmpty()) startSound("");
        }
    }

    private void applyVolume() {
        if (player != null) {
            try {
                player.setVolume(vol, vol);
            } catch (Exception ignored) {
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void startVibration() {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                vibrator = vm == null ? null : vm.getDefaultVibrator();
            } else {
                vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator == null || !vibrator.hasVibrator()) return;
            final boolean adhan = Ring.KIND_ADHAN.equals(kind);
            long[] pattern = adhan ? new long[]{0, 450, 300, 450} : new long[]{0, 700, 500, 700, 1000};
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, adhan ? -1 : 0), attrs);
        } catch (Exception ignored) {
        }
    }

    private void onStop() {
        if (!active) {
            stopSelf();
            return;
        }
        if (Ring.KIND_TIMER.equals(kind) && chain > 0) Timers.start(this, chain, chainLabel, 0, "");
        end();
    }

    /** While it rings the alarm volume cannot be turned down: any drop is put straight back. */
    private void startVolumeGuard() {
        stopVolumeGuard();
        try {
            audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return;
            guardVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM);
            volumeGuard = new ContentObserver(h) {
                @Override
                public void onChange(boolean selfChange) {
                    if (!active || audio == null) return;
                    try {
                        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) < guardVolume) {
                            audio.setStreamVolume(AudioManager.STREAM_ALARM, guardVolume, 0);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            };
            getContentResolver().registerContentObserver(Settings.System.CONTENT_URI, true, volumeGuard);
        } catch (Throwable ignored) {
        }
    }

    private void stopVolumeGuard() {
        if (volumeGuard != null) {
            try {
                getContentResolver().unregisterContentObserver(volumeGuard);
            } catch (Throwable ignored) {
            }
            volumeGuard = null;
        }
    }

    private void stopEffects() {
        stopVolumeGuard();
        h.removeCallbacks(rampStep);
        h.removeCallbacks(autoStop);
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (Exception ignored) {
            }
        }
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) {
            }
        }
    }

    private void end() {
        stopEffects();
        boolean wasAlarm = active && Ring.KIND_ALARM.equals(kind);
        active = false;
        if (wasAlarm && !snoozed) {
            try {
                Alarms.cleanupAfterRing(this, id);
            } catch (Throwable ignored) {
            }
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {
        }
        sendBroadcast(new Intent(A_ENDED).setPackage(getPackageName()));
        stopSelf();
    }

    @Override
    public void onDestroy() {
        stopEffects();
        active = false;
        super.onDestroy();
    }
}
