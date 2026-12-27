package com.zubie.stingergauges;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;
import java.util.Locale;

/**
 * N-style Custom + G-Force page. Custom tiles are read-only (or open stock settings).
 * Launch Control is a read-only "Launch ready" indicator — no activate action.
 */
public class NCustomActivity extends Activity {
    private Screen screen;
    private final Handler h = new Handler();
    private final Runnable tick = new Runnable() {
        public void run() { if (screen != null) screen.invalidate(); h.postDelayed(this, 80); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Hub.start(this);
        BcmDriveMode.poll();
        screen = new Screen(this);
        setContentView(screen);
    }
    @Override protected void onStart() { super.onStart(); CarPower.visible(true); }
    @Override protected void onStop() { CarPower.visible(false); super.onStop(); }
    @Override protected void onResume() { super.onResume(); h.post(tick); }
    @Override protected void onPause() { h.removeCallbacks(tick); super.onPause(); }

    static final String[] TILES = {
        "Engine", "Steering", "Suspension", "Transmission", "e-LSD / M-LSD", "ESC", "Exhaust Sound"
    };

    final class Screen extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        final RectF backHit = new RectF();
        final RectF[] tileHit = new RectF[8];
        final RectF gHit = new RectF(), optHit = new RectF();
        int pressed = -1;
        Screen(android.content.Context ctx) {
            super(ctx);
            setBackgroundColor(0xFF07080C);
            setClickable(true);
            for (int i = 0; i < tileHit.length; i++) tileHit[i] = new RectF();
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            float x = ev.getX(), y = ev.getY();
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                if (backHit.contains(x, y)) { pressed = 100; invalidate(); return true; }
                if (optHit.contains(x, y)) { pressed = 101; invalidate(); return true; }
                for (int i = 0; i < tileHit.length; i++) if (tileHit[i].contains(x, y)) { pressed = i; invalidate(); return true; }
            }
            if (ev.getAction() == MotionEvent.ACTION_UP) {
                int was = pressed; pressed = -1; invalidate();
                if (was == 100 && backHit.contains(x, y)) { finish(); return true; }
                if (was == 101 && optHit.contains(x, y)) { StockScreens.openDriveMode(NCustomActivity.this); return true; }
                // Custom tiles and launch-ready: open stock settings so Nathan can change modes the proven way.
                if (was >= 0 && was < tileHit.length && tileHit[was].contains(x, y)) {
                    StockScreens.openDriveMode(NCustomActivity.this);
                    return true;
                }
            }
            if (ev.getAction() == MotionEvent.ACTION_CANCEL) { pressed = -1; invalidate(); }
            return true;
        }

        void card(Canvas c, RectF box, int fill) {
            p.setStyle(Paint.Style.FILL); p.setColor(fill); c.drawRoundRect(box, 16, 16, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); p.setColor(0x55CBD5E1);
            c.drawRoundRect(box, 16, 16, p);
        }
        void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align a) {
            p.setStyle(Paint.Style.FILL); p.setStrokeWidth(0);
            p.setColor(color); p.setTextSize(size); p.setFakeBoldText(bold); p.setTextAlign(a);
            c.drawText(s, x, y, p);
        }

        @Override protected void onDraw(Canvas c) {
            int W = getWidth(), H = getHeight();
            float pad = 16f, g = 12f;
            backHit.set(12, 10, 90, 52);
            text(c, "‹  Back", 20, 40, 24, 0xFFCBD5E1, false, Paint.Align.LEFT);
            text(c, "STINGER CUSTOM", W / 2f, 40, 22, 0xFF7DD3FC, true, Paint.Align.CENTER);
            int dm = BcmDriveMode.poll();
            if (dm < 0 && Hub.ok[Sig.DMODE]) dm = (int) Math.round(Hub.now[Sig.DMODE]);
            String mode = dm < 0 ? "drive mode: waiting for a knob push" : "drive mode: " + Sig.modeName(dm);
            text(c, mode, W - 20, 38, 16, 0xFFD98A4E, false, Paint.Align.RIGHT);

            float top = 60, bot = H - pad;
            float rightW = W * 0.40f;
            float x1 = W - pad - rightW;
            float leftW = x1 - pad - g;

            // header
            text(c, "CUSTOM", pad + 4, top + 24, 22, 0xFF7DD3FC, true, Paint.Align.LEFT);
            text(c, "Levels: not decoded until the self-test getter is confirmed  ·  tap a tile to open stock Vehicle Settings",
                    pad + 4, top + 44, 13, 0xFF64748B, false, Paint.Align.LEFT);

            // 4x2 grid of 7 channels + stock settings
            float gridTop = top + 56;
            int cols = 4, rows = 2;
            float tw = (leftW - 3 * g) / cols, th = (bot - gridTop - g) / rows;
            String[] labels = { "Engine", "Steering", "Suspension", "Transmission", "e-LSD / M-LSD", "ESC", "Exhaust Sound", "Stock Drive Mode" };
            String[] subs = new String[8];
            String raw = SystemModeProbe.individualRaw;
            for (int i = 0; i < 7; i++) {
                if (raw != null && raw.length() > 0 && !raw.startsWith("(") && !raw.startsWith("error") && !raw.equals("null"))
                    subs[i] = "raw " + raw + "  ·  not decoded";
                else
                    subs[i] = "not reported  ·  tap for stock settings";
            }
            if (iNoteLsd()) { /* keep */ }
            subs[7] = "opens stock Vehicle Settings  ·  no unproven setter";
            // e-LSD note
            if (SystemModeProbe.trimRaw != null && SystemModeProbe.trimRaw.length() > 0)
                subs[4] = "trim " + SystemModeProbe.trimRaw + "  ·  show only what the car reports";

            for (int i = 0; i < 8; i++) {
                int row = i / 4, col = i % 4;
                float x = pad + col * (tw + g), y = gridTop + row * (th + g);
                tileHit[i].set(x, y, x + tw, y + th);
                int fill = pressed == i ? 0xE0181A22 : 0xE00A0C10;
                card(c, tileHit[i], fill);
                // red level placeholders (empty) — do not invent SPORT/SPORT+
                float bx = x + 14, by = y + 20;
                for (int k = 0; k < 3; k++) {
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(0x44EF4444);
                    c.drawRoundRect(new RectF(bx, by + k * 10, bx + 8, by + k * 10 + 7), 2, 2, p);
                }
                text(c, labels[i], x + 30, y + 36, 18, 0xFFF8FAFC, true, Paint.Align.LEFT);
                text(c, subs[i], x + 16, y + th - 18, 12, 0xFF94A3B8, false, Paint.Align.LEFT);
            }

            // right: G-force
            gHit.set(x1, top, W - pad, top + (bot - top) * 0.62f);
            card(c, gHit, 0xE00A0C10);
            text(c, "G-Force", gHit.left + 18, gHit.top + 32, 20, 0xFFCBD5E1, true, Paint.Align.LEFT);
            boolean lok = Hub.ok[Sig.GLONG], aok = Hub.ok[Sig.GLAT];
            double lg = lok ? Hub.now[Sig.GLONG] : 0, ag = aok ? Hub.now[Sig.GLAT] : 0;
            text(c, aok ? String.format(Locale.US, "L  %+.2f G", ag) : "L  —",
                    gHit.left + 18, gHit.centerY() - 10, 28, 0xFFF8FAFC, true, Paint.Align.LEFT);
            text(c, lok ? String.format(Locale.US, "Long  %+.2f G", lg) : "Long  —",
                    gHit.left + 18, gHit.centerY() + 28, 28, 0xFFF8FAFC, true, Paint.Align.LEFT);
            text(c, "EST  ·  long from d(speed)/dt  ·  lat from speed²·steer/wheelbase",
                    gHit.left + 18, gHit.bottom - 16, 12, 0xFF64748B, false, Paint.Align.LEFT);
            if (SystemModeProbe.longAccelRaw != null && SystemModeProbe.longAccelRaw.length() > 0
                    && !SystemModeProbe.longAccelRaw.startsWith("("))
                text(c, "HSCAN getLongAccelVal " + SystemModeProbe.longAccelRaw,
                        gHit.left + 18, gHit.bottom - 32, 11, 0xFF64748B, false, Paint.Align.LEFT);

            drawTarget(c, gHit.right - gHit.height() * 0.42f, gHit.centerY(), gHit.height() * 0.36f,
                    aok ? (float) ag : Float.NaN, lok ? (float) lg : Float.NaN);

            // launch ready (read-only) + performance options
            float rowH = bot - gHit.bottom - g;
            float half = (rightW - g) / 2f;
            RectF launch = new RectF(x1, gHit.bottom + g, x1 + half, bot);
            tileHit[7].set(tileHit[7]); // already set
            // Don't reuse tileHit[7]. Dedicated launch rect is display + opens settings? Parent said read-only, never fake activate.
            // Tapping it should NOT pretend to arm. I'll make it not a mode-change; it can still open the same activity details (already here).
            // Leave launch as display-only (no action). Performance Options opens stock settings.
            // Need a launchHit that's NOT in the tileHit stock-settings group... use a local and skip action.
            // I'll store launch in a field... using r temporarily then draw. Tap on launch does nothing but show the status (already visible).

            card(c, launch, 0xE00A0C10);
            LaunchReady.Snapshot lr = LaunchReady.evaluate();
            int verdCol = lr.readyExceptTcs ? 0xFF10B981 : 0xFFEF4444;
            text(c, "LAUNCH READY", launch.left + 14, launch.top + 26, 14, 0xFFD98A4E, true, Paint.Align.LEFT);
            text(c, lr.verdict, launch.left + 14, launch.top + 48, 13, verdCol, true, Paint.Align.LEFT);
            text(c, lr.modeLine, launch.left + 14, launch.top + 70, 12, 0xFFCBD5E1, false, Paint.Align.LEFT);
            text(c, lr.speedLine, launch.left + 14, launch.top + 86, 12, 0xFFCBD5E1, false, Paint.Align.LEFT);
            text(c, lr.brakeLine, launch.left + 14, launch.top + 102, 12, 0xFFCBD5E1, false, Paint.Align.LEFT);
            text(c, lr.tcsLine, launch.left + 14, launch.bottom - 12, 11, 0xFF94A3B8, false, Paint.Align.LEFT);

            optHit.set(x1 + half + g, gHit.bottom + g, W - pad, bot);
            card(c, optHit, pressed == 101 ? 0xE0181A22 : 0xE00A0C10);
            text(c, "Performance Options", optHit.centerX(), optHit.centerY() - 8, 16, 0xFFF8FAFC, true, Paint.Align.CENTER);
            text(c, "opens stock Vehicle Settings", optHit.centerX(), optHit.centerY() + 16, 12, 0xFF94A3B8, false, Paint.Align.CENTER);
        }

        boolean iNoteLsd() { return true; }

        void drawTarget(Canvas c, float cx, float cy, float rad, float lat, float lng) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f); p.setColor(0x8864748B);
            for (int i = 1; i <= 3; i++) c.drawCircle(cx, cy, rad * i / 3f, p);
            c.drawLine(cx - rad, cy, cx + rad, cy, p);
            c.drawLine(cx, cy - rad, cx, cy + rad, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF94A3B8); p.setTextSize(10); p.setTextAlign(Paint.Align.LEFT);
            c.drawText("1.5G", cx + rad * 0.72f, cy - 6, p);
            if (!Float.isNaN(lat) && !Float.isNaN(lng)) {
                // lat: left/right, long: up = accel (forward) is up or down? Convention: +long accel forward = up, +lat right.
                float scale = rad / 1.5f;
                float px = cx + lat * scale;
                float py = cy - lng * scale;
                p.setColor(0xFFEF4444);
                c.drawCircle(px, py, 7, p);
            }
        }
    }
}
