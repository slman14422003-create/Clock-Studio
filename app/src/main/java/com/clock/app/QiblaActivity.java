package com.clock.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.hardware.GeomagneticField;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import java.util.Locale;

public class QiblaActivity extends BaseActivity implements SensorEventListener {
    private static final double KAABA_LAT = 21.422487, KAABA_LON = 39.826206;
    private static final String KEY_OFF = "qibla_off";

    private SensorManager sm;
    private Sensor rot, acc, mag;
    private CompassView compass;
    private TextView guide, hint;
    private LinearLayout rowNow, rowDir, rowMag, rowDist, rowAcc, rowOff;
    private double qibla = -1;
    private float declination, expectedField;
    private float offset;
    private float hx, hy;
    private boolean hasHeading, upright;
    private float heading = Float.NaN;
    private boolean aligned;
    private long alignedSince, lastText;
    private final float[] grav = new float[3], geo = new float[3];
    private boolean hasAcc;
    private final float[] rm = new float[9], rm2 = new float[9], rv4 = new float[4];
    private float rawHeading = Float.NaN;
    private int magAcc = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM;
    private float headingAcc = -1f;
    private float fieldNow;
    private boolean fieldSeen;
    private String[] winds;
    private boolean destroyed;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        useGroupedBackground();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Header hd = new Header(this, getString(R.string.qibla));
        hd.addView(Ui.iconButton(this, R.drawable.ic_back, R.string.back, false, v -> finish()), 0,
                new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        ((LinearLayout.LayoutParams) hd.getChildAt(0).getLayoutParams()).setMarginEnd(Ui.dp(this, 10));
        root.addView(hd);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        hd.bindScroll(sv);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 30));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        PrayerTimes.Cfg g = PrayerTimes.cfg(this);
        sm = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        rot = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        acc = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        mag = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);

        if (!g.configured) {
            col.addView(Ui.footnote(this, getString(R.string.qibla_need_loc)));
            TextView go = Ui.navText(this, getString(R.string.location), true);
            go.setOnClickListener(v -> {
                startActivity(new Intent(this, PrayerActivity.class));
                finish();
            });
            col.addView(go);
            return;
        }
        try {
            offset = Float.parseFloat(Store.raw(this, KEY_OFF));
        } catch (Exception e) {
            offset = 0f;
        }
        winds = getResources().getStringArray(R.array.compass_names);
        double[] geod = geodesic(g.lat, g.lon);
        qibla = geod[1];
        updateField(g.lat, g.lon);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(Glass.card(this, 28));
        card.setPadding(Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 16));
        compass = new CompassView(this, qibla);
        card.addView(compass, new LinearLayout.LayoutParams(-1, -2));
        guide = Ui.text(this, getString(R.string.qibla_hold_flat), 19, R.color.text_primary);
        guide.setTypeface(Ui.medium());
        guide.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, -2);
        gl.topMargin = Ui.dp(this, 8);
        card.addView(guide, gl);
        hint = Ui.text(this, "", 13, R.color.text_secondary);
        hint.setGravity(Gravity.CENTER);
        card.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 14));
        col.addView(card, cardLp);
        Anim.riseIn(card, 24, 0);

        LinearLayout rows = Ui.group(this);
        rowDir = Ui.row(this, R.drawable.ic_kaaba, R.color.ok, getString(R.string.qibla_dir), "--", false, null);
        Ui.addRow(rows, rowDir, true);
        rowMag = Ui.row(this, R.drawable.ic_compass, R.color.info, getString(R.string.qibla_dir_mag), "--", false, null);
        Ui.addRow(rows, rowMag, true);
        rowDist = Ui.row(this, R.drawable.ic_globe, R.color.info, getString(R.string.qibla_distance), "--", false, null);
        Ui.addRow(rows, rowDist, true);
        Ui.addRow(rows, Ui.row(this, R.drawable.ic_mosque, R.color.violet, getString(R.string.location),
                g.place, true, v -> startActivity(new Intent(this, PrayerActivity.class))), true);
        rowNow = Ui.row(this, R.drawable.ic_standby, R.color.warn, getString(R.string.qibla_now), "--", false, null);
        Ui.addRow(rows, rowNow, true);
        rowAcc = Ui.row(this, R.drawable.ic_compass, R.color.accent, getString(R.string.qibla_accuracy), "--", false, null);
        Ui.addRow(rows, rowAcc, true);
        col.addView(rows);
        showLocation(g.lat, g.lon);

        LinearLayout adj = Ui.group(this);
        rowOff = Ui.row(this, R.drawable.ic_sliders, R.color.indigo, getString(R.string.qibla_offset), offsetText(), false, null);
        Ui.addRow(adj, rowOff, true);
        col.addView(Ui.sectionTitle(this, getString(R.string.qibla_offset)));
        col.addView(adj);
        LinearLayout chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER);
        chips.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 8), 0);
        chips.addView(Ui.chipView(this, "−5°", v -> nudge(-5f)));
        chips.addView(Ui.chipView(this, "−1°", v -> nudge(-1f)));
        chips.addView(Ui.chipView(this, "+1°", v -> nudge(1f)));
        chips.addView(Ui.chipView(this, "+5°", v -> nudge(5f)));
        chips.addView(Ui.chipView(this, getString(R.string.qibla_reset), v -> {
            offset = 0f;
            Store.putRaw(this, KEY_OFF, "0");
            Ui.setValue(rowOff, offsetText());
        }));
        col.addView(chips);
        LinearLayout setRow = Ui.group(this);
        Ui.addRow(setRow, Ui.row(this, R.drawable.ic_kaaba, R.color.ok, getString(R.string.qibla_calibrate_here),
                null, true, v -> calibrateHere()), true);
        LinearLayout.LayoutParams setLp = new LinearLayout.LayoutParams(-1, -2);
        setLp.topMargin = Ui.dp(this, 10);
        col.addView(setRow, setLp);
        col.addView(Ui.footnote(this, getString(R.string.qibla_calibrate_hint)));
        col.addView(Ui.footnote(this, getString(R.string.qibla_true_north)));

        if (rot == null && (acc == null || mag == null)) guide.setText(R.string.qibla_no_sensor);
        Anim.riseIn(rows, 20, 90);

        if (g.auto && PrayerLoc.has(this)) {
            PrayerLoc.locate(this, new PrayerLoc.Cb() {
                @Override
                public void on(double lat, double lon) {
                    if (destroyed || isFinishing()) return;
                    PrayerTimes.Cfg k = PrayerTimes.cfg(QiblaActivity.this);
                    float[] r = new float[1];
                    Location.distanceBetween(k.lat, k.lon, lat, lon, r);
                    if (r[0] < 300f) return;
                    double[] ng = geodesic(lat, lon);
                    qibla = ng[1];
                    compass.setQibla(qibla);
                    updateField(lat, lon);
                    showLocation(lat, lon);
                }

                @Override
                public void fail() {
                }
            });
        }
    }

    private void updateField(double lat, double lon) {
        try {
            GeomagneticField gf = new GeomagneticField((float) lat, (float) lon, 0f, System.currentTimeMillis());
            declination = gf.getDeclination();
            expectedField = gf.getFieldStrength() / 1000f;
        } catch (Throwable t) {
            declination = 0f;
            expectedField = 0f;
        }
    }

    private void showLocation(double lat, double lon) {
        double[] geod = geodesic(lat, lon);
        double distKm = geod[0] / 1000.0;
        String wind = winds[(int) Math.round(geod[1] / 45.0) % 8];
        float mag = (float) (((geod[1] - declination) % 360.0 + 360.0) % 360.0);
        if (rowDir != null) Ui.setValue(rowDir, getString(R.string.qibla_deg, Math.round(geod[1])) + " · " + wind);
        if (rowMag != null) Ui.setValue(rowMag, Math.round(mag) + "°");
        if (rowDist != null) Ui.setValue(rowDist, getString(R.string.qibla_km, String.format(Locale.US, "%,d", Math.round(distKm))));
    }

    private String offsetText() {
        return String.format(Locale.US, "%+.0f°", offset);
    }

    private void nudge(float d) {
        setOffset(offset + d);
    }

    private void setOffset(float v) {
        float o = ((v + 180f) % 360f + 360f) % 360f - 180f;
        offset = Math.max(-180f, Math.min(180f, o));
        Store.putRaw(this, KEY_OFF, String.valueOf(offset));
        Ui.setValue(rowOff, offsetText());
        Ui.tick(rowOff);
    }

    /** The phone is pointed at a Qibla known from a mihrab or a trusted compass: store the difference as the correction. */
    private void calibrateHere() {
        if (Float.isNaN(rawHeading)) {
            Ui.toast(this, getString(R.string.qibla_calibrate_wait));
            return;
        }
        setOffset(delta(rawHeading, (float) qibla));
        Ui.toast(this, getString(R.string.qibla_calibrate_done));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sm == null || compass == null) return;
        hasHeading = false;
        aligned = false;
        alignedSince = 0;
        if (rot != null) {
            sm.registerListener(this, rot, SensorManager.SENSOR_DELAY_GAME);
            if (mag != null) sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_UI);
        } else if (acc != null && mag != null) {
            sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
            sm.registerListener(this, mag, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    protected void onPause() {
        if (sm != null) sm.unregisterListener(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        super.onDestroy();
    }

    @Override
    public void onAccuracyChanged(Sensor s, int a) {
        if (s.getType() == Sensor.TYPE_MAGNETIC_FIELD) magAcc = a;
    }

    private boolean interference() {
        if (!fieldSeen || expectedField <= 0f) return false;
        float tol = Math.max(9f, expectedField * 0.22f);
        return Math.abs(fieldNow - expectedField) > tol;
    }

    private boolean reliable() {
        if (magAcc < SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) return false;
        if (headingAcc >= 0f && headingAcc > 0.35f) return false;
        return !interference();
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_MAGNETIC_FIELD) {
            float m = (float) Math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
            if (!fieldSeen) {
                fieldNow = m;
                fieldSeen = true;
            } else {
                fieldNow += (m - fieldNow) * 0.12f;
            }
            if (rot != null) return;
            for (int i = 0; i < 3; i++) geo[i] = geo[i] * 0.8f + e.values[i] * 0.2f;
            if (!hasAcc || !SensorManager.getRotationMatrix(rm, null, grav, geo)) return;
        } else if (type == Sensor.TYPE_ROTATION_VECTOR) {
            try {
                if (e.values.length > 4) {
                    System.arraycopy(e.values, 0, rv4, 0, 4);
                    SensorManager.getRotationMatrixFromVector(rm, rv4);
                } else {
                    SensorManager.getRotationMatrixFromVector(rm, e.values);
                }
            } catch (RuntimeException ex) {
                return;
            }
            headingAcc = e.values.length >= 5 ? e.values[4] : -1f;
        } else if (type == Sensor.TYPE_ACCELEROMETER) {
            for (int i = 0; i < 3; i++) grav[i] = grav[i] * 0.8f + e.values[i] * 0.2f;
            hasAcc = true;
            return;
        } else {
            return;
        }
        process();
    }

    private int displayRotation() {
        try {
            if (Build.VERSION.SDK_INT >= 30) return getDisplay().getRotation();
            return ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();
        } catch (Throwable t) {
            return Surface.ROTATION_0;
        }
    }

    private void process() {
        float[] m = rm;
        int r = displayRotation();
        if (r != Surface.ROTATION_0) {
            int ax, ay;
            if (r == Surface.ROTATION_90) {
                ax = SensorManager.AXIS_Y;
                ay = SensorManager.AXIS_MINUS_X;
            } else if (r == Surface.ROTATION_180) {
                ax = SensorManager.AXIS_MINUS_X;
                ay = SensorManager.AXIS_MINUS_Y;
            } else {
                ax = SensorManager.AXIS_MINUS_Y;
                ay = SensorManager.AXIS_X;
            }
            if (!SensorManager.remapCoordinateSystem(rm, ax, ay, rm2)) return;
            m = rm2;
        }
        float flat = Math.abs(m[8]);
        if (upright) {
            if (flat > 0.62f) upright = false;
        } else if (flat < 0.42f) {
            upright = true;
        }
        float east = upright ? -m[2] : m[1];
        float north = upright ? -m[5] : m[4];
        float len = (float) Math.hypot(east, north);
        if (len < 0.05f) return;
        east /= len;
        north /= len;
        if (!hasHeading) {
            hx = east;
            hy = north;
            hasHeading = true;
        } else {
            float dot = Math.max(-1f, Math.min(1f, hx * east + hy * north));
            float diffDeg = (float) Math.toDegrees(Math.acos(dot));
            float a = Math.max(0.07f, Math.min(0.6f, 0.07f + diffDeg / 40f * 0.5f));
            hx += (east - hx) * a;
            hy += (north - hy) * a;
            float n = (float) Math.hypot(hx, hy);
            if (n < 1e-4f) {
                hx = east;
                hy = north;
            } else {
                hx /= n;
                hy /= n;
            }
        }
        float h = (float) Math.toDegrees(Math.atan2(hx, hy));
        rawHeading = ((h + declination) % 360f + 360f) % 360f;
        heading = ((h + declination + offset) % 360f + 360f) % 360f;
        compass.setHeading(heading);

        long now = System.currentTimeMillis();
        boolean ok = reliable();
        float diff = delta(heading, (float) qibla);
        boolean within = Math.abs(diff) <= (aligned ? 4f : 2.5f);
        if (ok && within) {
            if (alignedSince == 0) alignedSince = now;
        } else {
            alignedSince = 0;
        }
        boolean nowAligned = ok && within && now - alignedSince >= 350;
        if (nowAligned != aligned) {
            aligned = nowAligned;
            compass.setAligned(nowAligned);
            if (nowAligned) {
                Ui.tick(compass);
                Anim.bounce(guide);
            }
        }
        compass.setReliable(ok);
        if (now - lastText > 120) {
            lastText = now;
            if (!ok) {
                guide.setTextColor(Ui.color(this, R.color.warn));
                guide.setText(interference() ? R.string.qibla_interference : R.string.qibla_calibrate);
            } else {
                guide.setTextColor(Ui.color(this, aligned ? R.color.ok : R.color.text_primary));
                int deg = Math.round(Math.abs(diff));
                guide.setText(aligned ? getString(R.string.qibla_aligned)
                        : getString(diff > 0 ? R.string.qibla_turn_right : R.string.qibla_turn_left, deg));
            }
            if (rowNow != null) Ui.setValue(rowNow, Math.round(heading) + "°");
            if (rowAcc != null) {
                int lvl = magAcc;
                Ui.setValue(rowAcc, getString(interference() ? R.string.qibla_acc_low
                        : lvl >= SensorManager.SENSOR_STATUS_ACCURACY_HIGH ? R.string.qibla_acc_high
                        : lvl >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM ? R.string.qibla_acc_medium : R.string.qibla_acc_low));
            }
        }
    }

    private static float delta(float from, float to) {
        float d = (to - from) % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    static double[] geodesic(double lat1d, double lon1d) {
        final double a = 6378137.0, f = 1 / 298.257223563, bb = (1 - f) * a;
        double L = Math.toRadians(KAABA_LON - lon1d);
        double u1 = Math.atan((1 - f) * Math.tan(Math.toRadians(lat1d)));
        double u2 = Math.atan((1 - f) * Math.tan(Math.toRadians(KAABA_LAT)));
        double sinU1 = Math.sin(u1), cosU1 = Math.cos(u1), sinU2 = Math.sin(u2), cosU2 = Math.cos(u2);
        double lambda = L, lambdaP;
        double sinSigma = 0, cosSigma = 0, sigma = 0, cosSqAlpha = 0, cos2SigmaM = 0, sinLambda, cosLambda;
        int iter = 0;
        do {
            sinLambda = Math.sin(lambda);
            cosLambda = Math.cos(lambda);
            sinSigma = Math.sqrt(Math.pow(cosU2 * sinLambda, 2) + Math.pow(cosU1 * sinU2 - sinU1 * cosU2 * cosLambda, 2));
            if (sinSigma == 0) return new double[]{0, 0};
            cosSigma = sinU1 * sinU2 + cosU1 * cosU2 * cosLambda;
            sigma = Math.atan2(sinSigma, cosSigma);
            double sinAlpha = cosU1 * cosU2 * sinLambda / sinSigma;
            cosSqAlpha = 1 - sinAlpha * sinAlpha;
            cos2SigmaM = cosSqAlpha == 0 ? 0 : cosSigma - 2 * sinU1 * sinU2 / cosSqAlpha;
            double c = f / 16 * cosSqAlpha * (4 + f * (4 - 3 * cosSqAlpha));
            lambdaP = lambda;
            lambda = L + (1 - c) * f * sinAlpha * (sigma + c * sinSigma * (cos2SigmaM + c * cosSigma * (-1 + 2 * cos2SigmaM * cos2SigmaM)));
        } while (Math.abs(lambda - lambdaP) > 1e-12 && ++iter < 100);
        if (iter >= 100) return sphere(lat1d, lon1d);
        double uSq = cosSqAlpha * (a * a - bb * bb) / (bb * bb);
        double A = 1 + uSq / 16384 * (4096 + uSq * (-768 + uSq * (320 - 175 * uSq)));
        double B = uSq / 1024 * (256 + uSq * (-128 + uSq * (74 - 47 * uSq)));
        double dSigma = B * sinSigma * (cos2SigmaM + B / 4 * (cosSigma * (-1 + 2 * cos2SigmaM * cos2SigmaM)
                - B / 6 * cos2SigmaM * (-3 + 4 * sinSigma * sinSigma) * (-3 + 4 * cos2SigmaM * cos2SigmaM)));
        double s = bb * A * (sigma - dSigma);
        double az = Math.atan2(cosU2 * Math.sin(lambda), cosU1 * sinU2 - sinU1 * cosU2 * Math.cos(lambda));
        return new double[]{s, (Math.toDegrees(az) + 360.0) % 360.0};
    }

    private static double[] sphere(double lat, double lon) {
        double p1 = Math.toRadians(lat), p2 = Math.toRadians(KAABA_LAT);
        double dl = Math.toRadians(KAABA_LON - lon);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        double h = Math.sin((p2 - p1) / 2) * Math.sin((p2 - p1) / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return new double[]{2 * 6371008.8 * Math.asin(Math.min(1.0, Math.sqrt(h))), (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0};
    }

    static final class CompassView extends View {
        private double qibla;
        private float heading, glow, trust = 1f;
        private boolean aligned, reliable = true;
        private ValueAnimator glowAnim, trustAnim;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] dirs;
        private final Path path = new Path();
        private final RectF box = new RectF();

        CompassView(Context c, double qibla) {
            super(c);
            this.qibla = qibla;
            dirs = c.getResources().getStringArray(R.array.compass_dirs);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        void setQibla(double q) {
            qibla = q;
            invalidate();
        }

        void setHeading(float h) {
            heading = h;
            invalidate();
        }

        void setReliable(boolean r) {
            if (r == reliable) return;
            reliable = r;
            if (trustAnim != null) trustAnim.cancel();
            trustAnim = ValueAnimator.ofFloat(trust, r ? 1f : 0f);
            trustAnim.setDuration(Anim.D_MED);
            trustAnim.addUpdateListener(v -> {
                trust = (float) v.getAnimatedValue();
                invalidate();
            });
            trustAnim.start();
        }

        void setAligned(boolean a) {
            aligned = a;
            if (glowAnim != null) glowAnim.cancel();
            glowAnim = ValueAnimator.ofFloat(glow, a ? 1f : 0f);
            glowAnim.setDuration(Anim.D_MED);
            glowAnim.setInterpolator(Anim.OUT);
            glowAnim.addUpdateListener(v -> {
                glow = (float) v.getAnimatedValue();
                invalidate();
            });
            glowAnim.start();
        }

        @Override
        protected void onMeasure(int w, int h) {
            int s = Math.min(MeasureSpec.getSize(w), Ui.dp(getContext(), 340));
            setMeasuredDimension(MeasureSpec.getSize(w), s);
        }

        @Override
        protected void onDraw(Canvas cv) {
            Context c = getContext();
            float d = Ui.dpf(c, 1);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 16 * d;
            int ok = Ui.color(c, R.color.ok);
            int warn = Ui.color(c, R.color.warn);
            int accent = ColorUtils.blendARGB(ColorUtils.blendARGB(warn, Ui.color(c, R.color.accent), trust), ok, glow);

            if (glow > 0.01f) {
                fill.setShader(new RadialGradient(cx, cy, r + 16 * d, new int[]{Ui.alpha(ok, 0), Ui.alpha(ok, (int) (110 * glow))},
                        new float[]{0.86f, 1f}, Shader.TileMode.CLAMP));
                cv.drawCircle(cx, cy, r + 16 * d, fill);
                fill.setShader(null);
            }
            fill.setColor(Ui.color(c, R.color.field));
            cv.drawCircle(cx, cy, r, fill);
            stroke.setStrokeWidth(2 * d);
            stroke.setColor(ColorUtils.blendARGB(Ui.color(c, R.color.stroke), ok, glow));
            cv.drawCircle(cx, cy, r, stroke);
            fill.setColor(Ui.color(c, R.color.surface));
            cv.drawCircle(cx, cy, r * 0.62f, fill);

            path.reset();
            path.moveTo(cx, cy - r + 6 * d);
            path.lineTo(cx - 8 * d, cy - r - 10 * d);
            path.lineTo(cx + 8 * d, cy - r - 10 * d);
            path.close();
            fill.setColor(accent);
            cv.drawPath(path, fill);

            cv.save();
            cv.rotate(-heading, cx, cy);
            for (int i = 0; i < 72; i++) {
                boolean big = i % 6 == 0;
                stroke.setStrokeWidth((big ? 2.2f : 1.2f) * d);
                stroke.setColor(Ui.color(c, big ? R.color.text_primary : R.color.text_hint));
                float len = (big ? 12 : 6) * d;
                cv.drawLine(cx, cy - r + 8 * d, cx, cy - r + 8 * d + len, stroke);
                cv.rotate(5f, cx, cy);
            }
            text.setTextSize(18 * d);
            for (int i = 0; i < 4; i++) {
                text.setColor(Ui.color(c, i == 0 ? R.color.bad : R.color.text_secondary));
                cv.drawText(dirs[i], cx, cy - r + 42 * d, text);
                cv.rotate(90f, cx, cy);
            }

            cv.save();
            cv.rotate((float) qibla, cx, cy);
            stroke.setStrokeWidth(4 * d);
            stroke.setColor(accent);
            cv.drawLine(cx, cy, cx, cy - r * 0.40f, stroke);
            path.reset();
            path.moveTo(cx, cy - r * 0.54f);
            path.lineTo(cx - 10 * d, cy - r * 0.38f);
            path.lineTo(cx + 10 * d, cy - r * 0.38f);
            path.close();
            fill.setColor(accent);
            cv.drawPath(path, fill);
            float kw = 15 * d * (1f + 0.12f * glow);
            float ky = cy - r * 0.76f;
            box.set(cx - kw, ky - kw, cx + kw, ky + kw);
            fill.setColor(0xFF1C1C1E);
            cv.drawRoundRect(box, 4 * d, 4 * d, fill);
            fill.setColor(0xFFD4AF37);
            cv.drawRect(box.left, box.top + kw * 0.5f, box.right, box.top + kw * 0.82f, fill);
            fill.setColor(0xFFD4AF37);
            cv.drawRoundRect(cx - kw * 0.22f, ky + kw * 0.1f, cx + kw * 0.22f, ky + kw * 0.78f, 1.5f * d, 1.5f * d, fill);
            cv.restore();
            cv.restore();

            fill.setColor(accent);
            cv.drawCircle(cx, cy, 7 * d, fill);
            fill.setColor(Ui.color(c, R.color.surface));
            cv.drawCircle(cx, cy, 3 * d, fill);
            text.setTextSize(15 * d);
            text.setColor(Ui.color(c, R.color.text_secondary));
            cv.drawText(Math.round(heading) + "°", cx, cy + r * 0.34f, text);
        }
    }
}
