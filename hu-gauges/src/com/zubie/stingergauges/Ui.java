package com.zubie.stingergauges;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/** Shared view builders: dark theme, big touch targets (52-56 dp) for the head unit. */
final class Ui {
    private Ui() { }
    static final int BG = GaugeRenderer.BG, CARD = GaugeRenderer.CARD, ACCENT = GaugeRenderer.ACCENT, DIM = GaugeRenderer.DIM,
            OK = GaugeRenderer.OK, WARN = GaugeRenderer.WARN, AMBER = GaugeRenderer.AMBER;

    static int dp(Context c, float v) { return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f); }

    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        return t;
    }

    static TextView header(Context c, String s) {
        TextView t = text(c, s, 19, ACCENT); t.setTypeface(Typeface.DEFAULT_BOLD); t.setPadding(0, 0, 0, dp(c, 6)); return t;
    }

    static GradientDrawable cardBg(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(c, 10));
        return g;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundDrawable(cardBg(c));
        l.setPadding(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        return l;
    }

    static Button pill(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s); b.setTextSize(17); b.setAllCaps(false); b.setTextColor(Color.WHITE);
        if (l != null) b.setOnClickListener(l);
        recolor(c, b, 0xFF222B36);
        b.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        b.setMinHeight(dp(c, 52)); b.setMinimumHeight(dp(c, 52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(c, 52));
        lp.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4));
        b.setLayoutParams(lp);
        return b;
    }

    static void recolor(Context c, View b, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(c, 8)); g.setStroke(dp(c, 1), 0xFF33404F);
        b.setBackgroundDrawable(g);
    }

    static Switch sw(Context c, String s, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch w = new Switch(c);
        w.setText(s); w.setTextSize(18); w.setTextColor(Color.WHITE); w.setChecked(on); w.setOnCheckedChangeListener(l);
        w.setPadding(dp(c, 8), dp(c, 8), dp(c, 8), dp(c, 8));
        w.setMinHeight(dp(c, 56));
        return w;
    }

    interface Num { float get(); void set(float v); }

    /** label ........ value unit  [−] [+] */
    static LinearLayout stepper(final Context c, String label, final String unit, final float step, final int decimals, final Num n) {
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 58));
        r.addView(text(c, label, 17, Color.WHITE), new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView val = text(c, "", 19, Color.WHITE);
        val.setTypeface(Typeface.DEFAULT_BOLD);
        val.setGravity(Gravity.END);
        final Runnable upd = new Runnable() { public void run() { val.setText(String.format(Locale.US, "%." + decimals + "f %s", n.get(), unit)); } };
        upd.run();
        r.addView(val, new LinearLayout.LayoutParams(dp(c, 130), -2));
        Button minus = pill(c, "−", new View.OnClickListener() { public void onClick(View v) { n.set(n.get() - step); upd.run(); } });
        Button plus = pill(c, "+", new View.OnClickListener() { public void onClick(View v) { n.set(n.get() + step); upd.run(); } });
        minus.setTextSize(22); plus.setTextSize(22);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 64), dp(c, 52)); lp.setMargins(dp(c, 6), dp(c, 3), 0, dp(c, 3));
        r.addView(minus, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(dp(c, 64), dp(c, 52)); lp2.setMargins(dp(c, 6), dp(c, 3), 0, dp(c, 3));
        r.addView(plus, lp2);
        return r;
    }

    static View gap(Context c, int h) { View v = new View(c); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h))); return v; }
}
