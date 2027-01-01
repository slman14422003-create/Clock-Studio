package com.clock.app;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

final class AudioPack {
    private AudioPack() {
    }

    private static final Pattern ENTRY = Pattern.compile("audio/([^/]+)/(\\d{3})(\\d{3})\\.mp3");
    private static final long MAX_FILE = 30L << 20, MAX_TOTAL = 3L << 30;

    static void write(List<File> files, OutputStream out) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.setLevel(Deflater.NO_COMPRESSION);
            byte[] buf = new byte[1 << 16];
            for (File f : files) {
                z.putNextEntry(new ZipEntry("audio/" + f.getParentFile().getName() + "/" + f.getName()));
                try (InputStream in = new FileInputStream(f)) {
                    int n;
                    while ((n = in.read(buf)) > 0) z.write(buf, 0, n);
                }
                z.closeEntry();
            }
        }
    }

    private static boolean known(String folder) {
        for (QuranAudio.Reciter r : QuranAudio.RECITERS) if (r.folder.equals(folder)) return true;
        return false;
    }

    static int[] read(Context c, Uri uri) throws IOException {
        int added = 0, skipped = 0;
        long total = 0;
        File base = new File(c.getFilesDir(), "audio");
        try (InputStream raw = c.getContentResolver().openInputStream(uri)) {
            if (raw == null) throw new IOException("open");
            ZipInputStream z = new ZipInputStream(raw);
            ZipEntry e;
            byte[] buf = new byte[1 << 16];
            while ((e = z.getNextEntry()) != null) {
                Matcher m = ENTRY.matcher(e.getName());
                if (e.isDirectory() || !m.matches() || !known(m.group(1))) continue;
                int s = Integer.parseInt(m.group(2)), a = Integer.parseInt(m.group(3));
                if (s < 1 || s > 114 || a < 1 || a > 286) continue;
                File dir = new File(base, m.group(1));
                File out = new File(dir, QuranAudio.name(s, a) + ".mp3");
                if (out.length() > 0) {
                    skipped++;
                    continue;
                }
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("dir");
                File tmp = new File(dir, out.getName() + ".imp");
                long size = 0;
                try (OutputStream os = new FileOutputStream(tmp)) {
                    int n;
                    while ((n = z.read(buf)) > 0) {
                        size += n;
                        total += n;
                        if (size > MAX_FILE || total > MAX_TOTAL) throw new IOException("size");
                        os.write(buf, 0, n);
                    }
                } catch (IOException x) {
                    tmp.delete();
                    throw x;
                }
                if (size > 500 && tmp.renameTo(out)) added++;
                else tmp.delete();
            }
        }
        return new int[]{added, skipped};
    }
}
