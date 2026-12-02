package io.github.tqm470.daily;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Tiny helpers for building the UI in code with plain framework views. */
final class Ui {

    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Ui() {}

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static int color(Context c, int res) {
        return c.getColor(res);
    }

    static TextView text(Context c, CharSequence s, float sp, int colorRes, Typeface face) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color(c, colorRes));
        if (face != null) t.setTypeface(face);
        return t;
    }

    static GradientDrawable round(Context c, int colorRes, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color(c, colorRes));
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** A rounded background that shows a ripple when touched. */
    static Drawable pressable(Context c, int colorRes, float radiusDp) {
        GradientDrawable mask = round(c, R.color.text, radiusDp);
        Drawable content = colorRes == 0 ? null : round(c, colorRes, radiusDp);
        int ripple = (color(c, R.color.text) & 0x00FFFFFF) | 0x22000000;
        return new RippleDrawable(ColorStateList.valueOf(ripple), content, mask);
    }

    /** A compact rounded button. `filled` uses the accent color, otherwise a soft tint. */
    static TextView pill(Context c, String label, boolean filled, View.OnClickListener click) {
        TextView t = text(c, label, 14, filled ? R.color.on_accent : R.color.accent, MEDIUM);
        t.setBackground(pressable(c, filled ? R.color.accent : R.color.accent_soft, 18));
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(click);
        return t;
    }

    /** A borderless square-ish button for a single symbol. */
    static TextView icon(Context c, String symbol, String description, View.OnClickListener click) {
        TextView t = text(c, symbol, 22, R.color.text, null);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(c, 44));
        t.setMinHeight(dp(c, 44));
        t.setBackground(pressable(c, 0, 22));
        t.setContentDescription(description);
        t.setOnClickListener(click);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, Context c, int l, int t, int r, int b) {
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    /** Pads `v` by the system bars, display cutout and keyboard (the app draws edge to edge). */
    @SuppressWarnings("deprecation")
    static void padForInsets(View v) {
        v.setOnApplyWindowInsetsListener((view, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime()
                        | WindowInsets.Type.displayCutout());
                view.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                view.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                        in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            }
            return in;
        });
    }
}
