package com.zubie.stingergauges;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.Locale;

/** N-style Performance gauges at 1920x720. Lap timer is a real start/stop/lap clock. */
public class NPerformanceActivity extends Activity {
    private Screen screen;
    private final Handler h = new Handler();
    private final Runnable tick = new Runnable() {
        public void run() { if (screen != null) screen.invalidate(); h.postDelayed(this, 50); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Hub.start(this);
        screen = new Screen(this);
        setContentView(screen);
    }
    @Override protected void onStart() { super.onStart(); CarPower.visible(true); }
    @Override protected void onStop() { CarPower.visible(false); super.onStop(); }
    @Override protected void onResume() { super.onResume(); h.post(tick); }
    @Override protected void onPause() { h.removeCallbacks(tick); super.onPause(); }

    static String fmtLap(long ms) {
        if (ms < 0) ms = 0;
        int cs = (int) ((ms / 10) % 100);
        int s = (int) ((ms / 1000) % 60);
        int m = (int) (ms / 60000);
        return String.format(Locale.US, "%02d:%02d:%02d", m, s, cs);
    }

    final class Screen extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        final ArrayList<Long> laps = new ArrayList<Long>();
        long runStart, elapsedAtStop, best = -1;
        boolean running;
        final RectF timerHit = new RectF();
        final RectF backHit = new RectF();
        final RectF btnStart = new RectF(), btnLap = new RectF(), btnStop = new RectF(), btnReset = new RectF();
        int pressed = -1;

        Screen(android.content.Context ctx) { super(ctx); setBackgroundColor(0xFF07080C); setClickable(true); setLongClickable(true); }

        long shownMs() {
            if (running) return SystemClock.elapsedRealtime() - runStart;
            return elapsedAtStop;
        }

        void start() {
            if (running) return;
            runStart = SystemClock.elapsedRealtime() - elapsedAtStop;
            running = true;
        }
        void lap() {
            if (!running) return;
            long v = shownMs();
            laps.add(0, v);
            if (laps.size() > 99) laps.remove(laps.size() - 1);
            if (best < 0 || v < best) best = v;
        }
        void stop() {
            if (!running) return;
            elapsedAtStop = shownMs();
            running = false;
        }
        void reset() {
            running = false;
            runStart = elapsedAtStop = 0;
            laps.clear();
            best = -1;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            float x = ev.getX(), y = ev.getY();
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                if (backHit.contains(x, y)) { pressed = 10; invalidate(); return true; }
                if (btnStart.contains(x, y)) { pressed = 1; invalidate(); return true; }
                if (btnLap.contains(x, y)) { pressed = 2; invalidate(); return true; }
                if (btnStop.contains(x, y)) { pressed = 3; invalidate(); return true; }
                if (btnReset.contains(x, y)) { pressed = 4; invalidate(); return true; }
                if (timerHit.contains(x, y)) { pressed = 0; invalidate(); return true; }
            }
            if (ev.getAction() == MotionEvent.ACTION_UP) {
                int was = pressed; pressed = -1; invalidate();
                if (was == 10 && backHit.contains(x, y)) { finish(); return true; }
                if (was == 1 && btnStart.contains(x, y)) { start(); return true; }
                if (was == 2 && btnLap.contains(x, y)) { lap(); return true; }
                if (was == 3 && btnStop.contains(x, y)) { stop(); return true; }
                if (was == 4 && btnReset.contains(x, y)) { reset(); return true; }
                if (was == 0 && timerHit.contains(x, y)) {
                    if (!running && shownMs() == 0) start();
                    else if (running) lap();
                    else start();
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

        void bar(Canvas c, RectF box, float frac, int start, int end, boolean empty) {
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF1A1E26); c.drawRoundRect(box, 8, 8, p);
            if (!empty && frac > 0.005f) {
                float w = Math.max(10, box.width() * Math.min(1f, frac));
                r.set(box.left, box.top, box.left + w, box.bottom);
                p.setColor(frac > 0.85f ? end : start);
                c.drawRoundRect(r, 8, 8, p);
            }
        }

        void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align a) {
            p.setStyle(Paint.Style.FILL); p.setColor(color); p.setTextSize(size);
            p.setFakeBoldText(bold); p.setTextAlign(a); p.setStrokeWidth(0);
            c.drawText(s, x, y, p);
        }

        @Override protected void onDraw(Canvas c) {
            int W = getWidth(), H = getHeight();
            float g = 12f, pad = 16f;
            // back
            backHit.set(12, 10, 90, 52);
            text(c, "‹  Back", 20, 40, 24, 0xFFCBD5E1, false, Paint.Align.LEFT);
            text(c, "STINGER PERFORMANCE", W / 2f, 40, 22, 0xFFD98A4E, true, Paint.Align.CENTER);
            text(c, "Live HU data only  ·  no fake values", W - 20, 38, 14, 0xFF64748B, false, Paint.Align.RIGHT);

            float top = 60, bot = H - pad;
            float leftW = W * 0.20f, rightW = W * 0.26f;
            float x0 = pad, x1 = x0 + leftW + g, x2 = W - pad - rightW;
            float colH = bot - top;
            float rowH = (colH - 2 * g) / 3f;

            // left tiles
            drawLeftGauge(c, x0, top, leftW, rowH, "Throttle",
                    Hub.ok[Sig.PEDAL] ? String.format(Locale.US, "%.0f %%", Hub.now[Sig.PEDAL]) : "—",
                    Hub.ok[Sig.PEDAL] ? (float) (Hub.now[Sig.PEDAL] / 100.0) : 0, true, 0xFF22C55E, 0xFFEF4444);
            drawLeftGauge(c, x0, top + rowH + g, leftW, rowH, "Oil Temp",
                    "UNAVAILABLE", 0, false, 0xFF38BDF8, 0xFF38BDF8);
            drawLeftGauge(c, x0, top + 2 * (rowH + g), leftW, rowH, "Engine Temp",
                    "UNAVAILABLE", 0, false, 0xFF38BDF8, 0xFF38BDF8);

            // center hero + timer
            float heroH = colH * 0.58f;
            float timerH = colH - heroH - g;
            r.set(x1, top, x2 - g, top + heroH);
            card(c, r, 0xE00A0C10);
            text(c, "RPM   0 — 8", x1 + 20, top + 32, 16, 0xFF94A3B8, true, Paint.Align.LEFT);
            text(c, "UNAVAILABLE  ·  engine network is not shared with this head unit  ·  shift light off",
                    x1 + 20, top + 54, 13, 0xFF64748B, false, Paint.Align.LEFT);
            RectF tach = new RectF(x1 + 20, top + 70, x2 - g - 20, top + 102);
            bar(c, tach, 0, 0xFFF59E0B, 0xFFEF4444, true);
            // 0-8 ticks
            p.setColor(0xFF64748B); p.setTextSize(12); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(false);
            for (int i = 0; i <= 8; i++) {
                float tx = tach.left + (tach.width() * i / 8f);
                c.drawText(String.valueOf(i), tx, tach.bottom + 16, p);
                if (i >= 7) { p.setColor(0xFFEF4444); c.drawCircle(tx, tach.top - 6, 3, p); p.setColor(0xFF64748B); }
            }

            String spd = Hub.ok[Sig.SPEED] ? String.format(Locale.US, "%.0f", Hub.now[Sig.SPEED]) : "—";
            String gear = Hub.ok[Sig.GEAR] ? Sig.format(Sig.GEAR, Hub.now[Sig.GEAR]) : "—";
            text(c, spd, x1 + 40, top + heroH * 0.72f, 96, 0xFFF8FAFC, true, Paint.Align.LEFT);
            text(c, "MPH", x1 + 40, top + heroH * 0.72f + 28, 18, 0xFF94A3B8, false, Paint.Align.LEFT);
            text(c, gear, x2 - g - 40, top + heroH * 0.72f, 96, 0xFFF8FAFC, true, Paint.Align.RIGHT);

            // lap timer card
            timerHit.set(x1, top + heroH + g, x2 - g, bot);
            card(c, timerHit, pressed == 0 ? 0xE0181A22 : 0xE00A0C10);
            text(c, "Lap Timer", x1 + 20, top + heroH + g + 28, 18, 0xFF94A3B8, true, Paint.Align.LEFT);
            String clock = fmtLap(shownMs());
            text(c, clock, (x1 + x2 - g) / 2f, top + heroH + g + timerH * 0.48f, 56, 0xFFF8FAFC, true, Paint.Align.CENTER);
            String sub = running ? "RUNNING  ·  tap Lap or Stop" : (shownMs() > 0 ? "STOPPED  ·  Start to resume, Reset to clear" : "tap Start  ·  or tap this tile");
            if (best >= 0) sub = "Best " + fmtLap(best) + "   ·   " + laps.size() + " lap" + (laps.size() == 1 ? "" : "s") + "   ·   " + sub;
            text(c, sub, (x1 + x2 - g) / 2f, top + heroH + g + timerH * 0.48f + 28, 14, 0xFF94A3B8, false, Paint.Align.CENTER);

            float bw = (timerHit.width() - 50) / 4f, bh = 40, by = timerHit.bottom - 52;
            setBtn(btnStart, timerHit.left + 16, by, bw, bh);
            setBtn(btnLap, timerHit.left + 16 + (bw + 6), by, bw, bh);
            setBtn(btnStop, timerHit.left + 16 + 2 * (bw + 6), by, bw, bh);
            setBtn(btnReset, timerHit.left + 16 + 3 * (bw + 6), by, bw, bh);
            drawBtn(c, btnStart, "START", pressed == 1, 0xFF10B981);
            drawBtn(c, btnLap, "LAP", pressed == 2, 0xFF38BDF8);
            drawBtn(c, btnStop, "STOP", pressed == 3, 0xFFEF4444);
            drawBtn(c, btnReset, "RESET", pressed == 4, 0xFF94A3B8);

            // right: crest + brake
            RectF logo = new RectF(x2, top, W - pad, top + heroH);
            card(c, logo, 0xE00A0C10);
            drawCrest(c, logo);

            RectF br = new RectF(x2, top + heroH + g, W - pad, bot);
            card(c, br, 0xE00A0C10);
            boolean bok = Hub.ok[Sig.BRAKE];
            String bv = bok ? String.format(Locale.US, "%.0f", Hub.now[Sig.BRAKE]) : "—";
            text(c, "Brake Press", br.left + 18, br.top + 32, 18, 0xFF94A3B8, true, Paint.Align.LEFT);
            text(c, bv, br.right - 18, br.top + 48, 36, 0xFFF8FAFC, true, Paint.Align.RIGHT);
            RectF bb = new RectF(br.left + 18, br.bottom - 36, br.right - 18, br.bottom - 18);
            bar(c, bb, bok ? (float) (Hub.now[Sig.BRAKE] / 100.0) : 0, 0xFFEF4444, 0xFFF97316, !bok);
        }

        void drawLeftGauge(Canvas c, float x, float y, float w, float h, String title, String value, float frac, boolean live, int col, int col2) {
            r.set(x, y, x + w, y + h);
            card(c, r, 0xE00A0C10);
            text(c, title, x + 16, y + 28, 18, 0xFFCBD5E1, true, Paint.Align.LEFT);
            text(c, value, x + w - 16, y + h * 0.52f, live ? 36 : 22, live ? 0xFFF8FAFC : 0xFF94A3B8, true, Paint.Align.RIGHT);
            if (!live) text(c, "not on HU bus", x + 16, y + h * 0.52f, 13, 0xFF64748B, false, Paint.Align.LEFT);
            RectF b = new RectF(x + 16, y + h - 28, x + w - 16, y + h - 14);
            bar(c, b, frac, col, col2, !live);
        }

        void setBtn(RectF b, float x, float y, float w, float h) { b.set(x, y, x + w, y + h); }

        void drawBtn(Canvas c, RectF b, String label, boolean down, int accent) {
            p.setStyle(Paint.Style.FILL); p.setColor(down ? (accent & 0x00FFFFFF) | 0x55000000 : 0xFF151820);
            c.drawRoundRect(b, 10, 10, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); p.setColor(accent);
            c.drawRoundRect(b, 10, 10, p);
            text(c, label, b.centerX(), b.centerY() + 6, 16, 0xFFF8FAFC, true, Paint.Align.CENTER);
        }

        void drawCrest(Canvas c, RectF box) {
            float cx = box.centerX(), cy = box.centerY() - 10;
            Path path = new Path();
            path.moveTo(cx, box.top + 28);
            path.lineTo(box.right - 36, box.top + 70);
            path.lineTo(box.right - 36, cy + 10);
            path.quadTo(cx, box.bottom - 36, box.left + 36, cy + 10);
            path.lineTo(box.left + 36, box.top + 70);
            path.close();
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setColor(0xFFD98A4E);
            c.drawPath(path, p);
            text(c, "STINGER", cx, cy + 8, 36, 0xFFF8FAFC, true, Paint.Align.CENTER);
            text(c, "SPORT", cx, cy + 40, 18, 0xFFD98A4E, true, Paint.Align.CENTER);
        }
    }
}
