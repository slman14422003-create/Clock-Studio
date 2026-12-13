package com.clock.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.io.File;

/** Plays a recitation ayah after ayah from the first requested one to the end of the Quran, local file first, else streamed. */
final class QuranPlayer {
    interface Listener {
        void onAyah(int ayah);

        void onState(boolean playing);

        void onError();
    }

    private static QuranPlayer inst;

    static QuranPlayer get() {
        if (inst == null) inst = new QuranPlayer();
        return inst;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private MediaPlayer mp;
    private Context app;
    private QuranData d;
    private QuranAudio.Reciter reciter;
    private int idx = -1;
    private boolean playing, prepared, resumeOnGain;
    private float vol = 1f;
    private int retries;
    Listener listener;

    /** Calls, other apps and the adhan take the audio focus: pause for a short loss, duck for a quiet one, stop for a full one. */
    private final AudioManager.OnAudioFocusChangeListener focus = f -> {
        switch (f) {
            case AudioManager.AUDIOFOCUS_LOSS:
                resumeOnGain = false;
                pause();
                abandonFocus();
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (playing) {
                    resumeOnGain = true;
                    pause();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                setVol(0.3f);
                break;
            case AudioManager.AUDIOFOCUS_GAIN:
                setVol(1f);
                if (resumeOnGain) {
                    resumeOnGain = false;
                    resume();
                }
                break;
            default:
                break;
        }
    };

    private void setVol(float v) {
        vol = v;
        try {
            if (mp != null) mp.setVolume(v, v);
        } catch (Throwable ignored) {
        }
    }

    private float speed = 1f;

    float speed() {
        return speed;
    }

    /** Recitation speed (0.5 - 2). Applied at once while playing, otherwise when the next ayah starts or playback resumes. */
    void setSpeed(float s) {
        speed = Math.max(0.5f, Math.min(2f, s));
        if (mp != null && prepared && playing) applySpeed(mp);
    }

    private void applySpeed(MediaPlayer p) {
        try {
            PlaybackParams pp = p.getPlaybackParams();
            pp.setSpeed(speed);
            p.setPlaybackParams(pp);
        } catch (Throwable ignored) {
        }
    }

    private void abandonFocus() {
        try {
            if (app == null) return;
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(focus);
        } catch (Throwable ignored) {
        }
    }

    boolean isPlaying() {
        return playing;
    }

    int current() {
        return idx;
    }

    int position() {
        try {
            return mp != null && prepared ? mp.getCurrentPosition() : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    int duration() {
        try {
            return mp != null && prepared ? mp.getDuration() : 0;
        } catch (Throwable e) {
            return 0;
        }
    }

    void seekFraction(float f) {
        int dur = duration();
        if (dur <= 0) return;
        try {
            mp.seekTo((int) (Math.max(0f, Math.min(1f, f)) * dur));
        } catch (Throwable ignored) {
        }
    }

    void next() {
        if (idx >= 0 && d != null) start(Math.min(QuranData.AYAHS - 1, idx + 1));
    }

    void previous() {
        if (idx >= 0 && d != null) start(Math.max(0, idx - 1));
    }

    /** Paused with a loaded ayah that can continue. */
    boolean canResume() {
        return mp != null && prepared && !playing;
    }

    void play(Context c, QuranData data, QuranAudio.Reciter r, int from) {
        app = c.getApplicationContext();
        d = data;
        reciter = r;
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        } catch (Throwable ignored) {
        }
        resumeOnGain = false;
        retries = 0;
        vol = 1f;
        start(from);
    }

    private void start(int i) {
        release();
        if (i < 0 || i >= QuranData.AYAHS) {
            idx = -1;
            playing = false;
            fireState();
            return;
        }
        idx = i;
        final int mine = i;
        try {
            MediaPlayer m = new MediaPlayer();
            mp = m;
            m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            m.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK);
            File f = QuranAudio.file(app, reciter, d.surahOf[i], d.num[i]);
            if (f.length() > 0) m.setDataSource(f.getAbsolutePath());
            else m.setDataSource(QuranAudio.url(reciter, d.surahOf[i], d.num[i]));
            m.setOnPreparedListener(p -> {
                if (mp != p) return;
                prepared = true;
                retries = 0;
                try {
                    p.setVolume(vol, vol);
                } catch (Throwable ignored) {
                }
                if (speed != 1f) applySpeed(p);
                p.start();
                playing = true;
                if (listener != null) listener.onAyah(mine);
                fireState();
            });
            m.setOnCompletionListener(p -> {
                if (mp != p) return;
                main.post(() -> start(mine + 1));
            });
            m.setOnErrorListener((p, what, extra) -> {
                if (mp != p) return true;
                if (retries < 2) {
                    // a dropped connection between two ayahs should not end the whole recitation: try the same ayah again
                    retries++;
                    release();
                    main.postDelayed(() -> {
                        if (idx == mine && mp == null) start(mine);
                    }, 900L * retries);
                } else {
                    retries = 0;
                    fail();
                }
                return true;
            });
            m.prepareAsync();
        } catch (Throwable e) {
            fail();
        }
    }

    private void fail() {
        stop();
        if (listener != null) listener.onError();
    }

    void pause() {
        if (mp != null && playing) {
            try {
                mp.pause();
            } catch (Throwable ignored) {
            }
            playing = false;
            fireState();
        }
    }

    void resume() {
        if (canResume()) {
            try {
                if (speed != 1f) applySpeed(mp);
                mp.start();
                playing = true;
            } catch (Throwable ignored) {
            }
            fireState();
        }
    }

    void stop() {
        release();
        playing = false;
        resumeOnGain = false;
        idx = -1;
        abandonFocus();
        fireState();
    }

    private void release() {
        prepared = false;
        if (mp != null) {
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
            mp = null;
        }
    }

    private void fireState() {
        if (listener != null) listener.onState(playing);
    }
}
