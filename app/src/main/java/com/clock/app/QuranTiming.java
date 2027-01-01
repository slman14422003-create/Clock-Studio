package com.clock.app;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.DataInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

final class QuranTiming {
    private QuranTiming() {
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EX = Executors.newSingleThreadExecutor();
    private static final LruCache<String, int[][]> LOCAL = new LruCache<>(60);
    private static final Set<String> PENDING = new HashSet<>();
    private static String folder;
    private static int[][][] table;
    private static String loading;

    static int[][] get(Context c, QuranAudio.Reciter r, QuranData d, int ayah, float[] weights) {
        final Context app = c.getApplicationContext();
        if (r.folder.equals(folder)) {
            if (table != null) {
                return table[ayah].length > 0 ? table[ayah] : local(app, r, d, ayah, weights);
            }
            return local(app, r, d, ayah, weights);
        }
        if (!r.folder.equals(loading)) {
            loading = r.folder;
            EX.execute(() -> {
                final int[][][] t = read(app, r.folder);
                MAIN.post(() -> {
                    folder = r.folder;
                    table = t;
                });
            });
        }
        return null;
    }

    private static int[][][] read(Context c, String name) {
        try (InputStream raw = c.getAssets().open("timing/" + name + ".bin");
             DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            int[][][] t = new int[QuranData.AYAHS][][];
            for (int g = 0; g < t.length; g++) {
                int n = in.readUnsignedByte();
                t[g] = new int[n][];
                for (int i = 0; i < n; i++) {
                    t[g][i] = new int[]{in.readUnsignedByte(), in.readUnsignedByte(), in.readUnsignedShort() * 10, in.readUnsignedShort() * 10};
                }
            }
            return t;
        } catch (Exception e) {
            return null;
        }
    }

    private static int[][] local(Context c, QuranAudio.Reciter r, QuranData d, int ayah, float[] weights) {
        final String key = r.folder + ":" + ayah;
        int[][] hit = LOCAL.get(key);
        if (hit != null) return hit.length > 0 ? hit : null;
        if (weights == null || weights.length == 0 || !PENDING.add(key)) return null;
        File f = QuranAudio.file(c, r, d.surahOf[ayah], d.num[ayah]);
        final String src = f.length() > 0 ? f.getAbsolutePath() : QuranAudio.url(r, d.surahOf[ayah], d.num[ayah]);
        final float[] w = weights.clone();
        EX.execute(() -> {
            int[][] res = new int[0][];
            try {
                res = align(energy(src), w);
            } catch (Throwable ignored) {
            }
            final int[][] out = res;
            MAIN.post(() -> {
                LOCAL.put(key, out);
                PENDING.remove(key);
            });
        });
        return null;
    }

    private static float[] energy(String src) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(src);
            MediaFormat fmt = ex.getTrackFormat(0);
            ex.selectTrack(0);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            float[] out = new float[1024];
            int frames = 0, count = 0;
            double sum = 0;
            boolean inputDone = false, outputDone = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long deadline = System.currentTimeMillis() + 20000;
            while (!outputDone && System.currentTimeMillis() < deadline) {
                if (!inputDone) {
                    int in = codec.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        ByteBuffer b = codec.getInputBuffer(in);
                        int size = ex.readSampleData(b, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(in, 0, size, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int o = codec.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat nf = codec.getOutputFormat();
                    rate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (o >= 0) {
                    ByteBuffer b = codec.getOutputBuffer(o);
                    b.position(info.offset);
                    b.limit(info.offset + info.size);
                    ShortBuffer s = b.order(ByteOrder.nativeOrder()).asShortBuffer();
                    int window = Math.max(1, rate / 50) * channels;
                    while (s.hasRemaining()) {
                        float v = s.get() / 32768f;
                        sum += v * v;
                        if (++count >= window) {
                            if (frames == out.length) out = Arrays.copyOf(out, frames * 2);
                            out[frames++] = (float) Math.sqrt(sum / count);
                            sum = 0;
                            count = 0;
                        }
                    }
                    codec.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                }
            }
            return Arrays.copyOf(out, frames);
        } finally {
            if (codec != null) codec.release();
            ex.release();
        }
    }

    private static int[][] align(float[] e, float[] weights) {
        int n = e.length, words = weights.length;
        if (n < 10) return new int[0][];
        float[] sorted = e.clone();
        Arrays.sort(sorted);
        float floor = sorted[n / 10], peak = sorted[n * 95 / 100];
        float limit = floor + (peak - floor) * 0.08f;
        boolean[] voice = new boolean[n];
        for (int i = 0; i < n; i++) voice[i] = e[i] > limit;
        int first = 0, last = n - 1;
        while (first < n && !voice[first]) first++;
        while (last > first && !voice[last]) last--;
        if (first >= last) return new int[0][];
        List<int[]> pauses = new ArrayList<>();
        for (int i = first; i <= last; ) {
            if (voice[i]) {
                i++;
                continue;
            }
            int j = i;
            while (j <= last && !voice[j]) j++;
            if (j - i >= 14) pauses.add(new int[]{i, j});
            else for (int k = i; k < j; k++) voice[k] = true;
            i = j;
        }
        int[] voiced = new int[n + 1];
        for (int i = 0; i < n; i++) voiced[i + 1] = voiced[i] + (i >= first && i <= last && voice[i] ? 1 : 0);
        float total = 0;
        for (float w : weights) total += w;
        float[] cum = new float[words + 1];
        for (int i = 0; i < words; i++) cum[i + 1] = cum[i] + weights[i] / total;
        int[] start = new int[words], end = new int[words];
        start[0] = first;
        end[words - 1] = last + 1;
        int segFrom = 0;
        int frameFrom = first;
        for (int[] p : pauses) {
            float at = voiced[p[0]] / (float) voiced[n];
            int best = -1;
            float bestD = 0.12f;
            for (int k = segFrom + 1; k < words; k++) {
                float dd = Math.abs(cum[k] - at);
                if (dd < bestD) {
                    bestD = dd;
                    best = k;
                }
            }
            if (best < 0) continue;
            spread(start, end, cum, voiced, segFrom, best, frameFrom, p[0]);
            segFrom = best;
            frameFrom = p[1];
        }
        spread(start, end, cum, voiced, segFrom, words, frameFrom, last + 1);
        int[][] out = new int[words][];
        for (int i = 0; i < words; i++) out[i] = new int[]{i, i + 1, start[i] * 20, end[i] * 20};
        return out;
    }

    private static void spread(int[] start, int[] end, float[] cum, int[] voiced, int a, int b, int from, int to) {
        int base = voiced[from], len = Math.max(1, voiced[to] - base);
        float span = Math.max(1e-6f, cum[b] - cum[a]);
        int f = from;
        for (int k = a; k < b; k++) {
            start[k] = f;
            float target = base + (cum[k + 1] - cum[a]) / span * len;
            while (f < to && voiced[f] < target) f++;
            end[k] = k == b - 1 ? to : f;
        }
    }
}
