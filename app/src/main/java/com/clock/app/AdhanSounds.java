package com.clock.app;

import android.content.Context;
import android.net.Uri;

final class AdhanSounds {
    private AdhanSounds() {
    }

    static final String[] RAW = {"adhan_abed_albasit", "adhan_ahmad_nuaina", "adhan_malek_shabaa_fajr", "adhan_hamad_aldaghriri", "adhan_hamdan_almalki", "adhan_ibrahim_alarkani", "adhan_majed_alhamathani", "adhan_makkah", "adhan_mansoor_alzahrani", "adhan_mishary_alafasi", "adhan_mohammad_almenshawy", "adhan_mohammad_refaat", "adhan_nasser_alqatami", "adhan_suhaib_khatba"};

    /** Used when no muezzin is chosen: the Makkah adhan that ships with the app. */
    static final String DEFAULT = "raw:adhan_makkah";

    /** The recording that contains "as-salatu khayrun minan-nawm" and is meant for Fajr only. */
    static final String FAJR_ONLY = "raw:adhan_malek_shabaa_fajr";

    /** The sound to play for a prayer: the Fajr-only adhan is replaced by the standard one for the other prayers. */
    static String forPrayer(String sound, int prayer) {
        if (FAJR_ONLY.equals(sound) && prayer != PrayerTimes.FAJR) return DEFAULT;
        return sound;
    }

    static int indexOf(String s) {
        if (s == null || !s.startsWith("raw:")) return -1;
        String n = s.substring(4);
        for (int i = 0; i < RAW.length; i++) if (RAW[i].equals(n)) return i;
        return -1;
    }

    static Uri uri(Context c, String s) {
        int i = indexOf(s);
        if (i < 0) return null;
        int rid = c.getResources().getIdentifier(RAW[i], "raw", c.getPackageName());
        return rid == 0 ? null : Uri.parse("android.resource://" + c.getPackageName() + "/" + rid);
    }
}
