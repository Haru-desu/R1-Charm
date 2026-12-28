package com.charm.launcher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import java.io.File;

/**
 * Gemini Charm v8.0 — Flagship Google Material 3 Expressive + Atmospheric Charm design tokens.
 * Velvet obsidian surfaces, crisp vector controls, dynamic Material You album-color synthesis,
 * Google 4-color Gemini light spectrum, and preinstalled Rubik geometric typography.
 */
final class Ui {
    private Ui() {}

    // Deep true-black canvas & Material 3 Expressive dark graphite surface ramp
    static final int BG = 0xFF000000;
    static final int TILE = 0xFF14161B;
    static final int TILE_HIGH = 0xFF1F222A;
    static final int TILE_HIGHEST = 0xFF2C303A;

    // Material 3 Expressive tonal roles + deep on-container inks
    static final int PRIMARY = 0xFFA8C7FA;
    static final int ON_PRIMARY = 0xFF062E6F;
    static final int PRIMARY_CONTAINER = 0xFF0B3B66;
    static final int ON_PRIMARY_CONTAINER = 0xFFC2E7FF;

    static final int SECONDARY = 0xFFC4EED0;
    static final int TERTIARY = 0xFFE9DDFF;

    static final int AMBER_TONAL = 0xFFFDE293;
    static final int ON_AMBER = 0xFF3F2E00;

    // Official Google Gemini blue
    static final int G_BLUE = 0xFF4285F4;

    // Crisp porcelain & warm slate inks
    static final int TEXT = 0xFFF1F3F4;
    static final int TEXT_SUB = 0xFFBDC1C6;
    static final int GREY = 0xFF8A8E96;

    // Preinstalled geometric humanist font on R1 (/product/fonts/Rubik-*.ttf)
    static final Typeface REGULAR = loadFont("/product/fonts/Rubik-Regular.ttf", "sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = loadFont("/product/fonts/Rubik-Medium.ttf", "sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = loadFont("/product/fonts/Rubik-Bold.ttf", "sans-serif", Typeface.BOLD);

    // Material 3 Expressive motion curves
    static final Interpolator EMPHASIZED = new PathInterpolator(0.2f, 0f, 0f, 1f);
    static final Interpolator SPRING = new OvershootInterpolator(1.15f);

    private static Typeface loadFont(String path, String fallbackFamily, int style) {
        try {
            File f = new File(path);
            if (f.exists() && f.canRead()) return Typeface.createFromFile(f);
        } catch (Exception ignored) {}
        return Typeface.create(fallbackFamily, style);
    }

    static int sc(Context c, float px) {
        int w = 0, h = 0;
        try {
            WindowManager wm = c.getSystemService(WindowManager.class);
            if (wm != null) {
                Rect b = wm.getCurrentWindowMetrics().getBounds();
                w = b.width();
                h = b.height();
            }
        } catch (Exception ignored) {}
        if (w <= 0 || h <= 0) {
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            w = dm.widthPixels;
            h = dm.heightPixels;
        }
        float s = Math.min(w / 480f, h / 640f);
        return Math.max(1, Math.round(px * (s > 0f ? s : 1f)));
    }

    static TextView text(Context c, String s, float px, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    static ImageView icon(Context c, int res, int color, int sizePx) {
        ImageView v = new ImageView(c);
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        v.setImageDrawable(d);
        v.setLayoutParams(new android.view.ViewGroup.LayoutParams(sizePx, sizePx));
        return v;
    }

    static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable circle(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    /** Sub-pixel centered vector back button (52px circular Material 3 touch target). */
    static FrameLayout backCircle(Context c, View.OnClickListener click) {
        int sz = sc(c, 52);
        FrameLayout f = new FrameLayout(c);
        f.setBackground(circle(TILE));
        ImageView iv = icon(c, R.drawable.ic_back, TEXT, sc(c, 24));
        f.addView(iv, new FrameLayout.LayoutParams(sc(c, 24), sc(c, 24), Gravity.CENTER));
        f.setOnClickListener(click);
        f.setContentDescription("Back");
        f.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
        noFocus(f);
        springTouch(f);
        return f;
    }

    /** Tactile Material 3 Expressive spring press squish (returns false so OnClickListener runs normally). */
    static void springTouch(View v) {
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).setInterpolator(EMPHASIZED).start();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(240L).setInterpolator(SPRING).start();
            }
            return false;
        });
    }

    /** Smoothly morphs a view's GradientDrawable fill color and corner radius over 220ms. */
    static void morph(View v, int toColor, float toRadius, boolean animate) {
        GradientDrawable g = v.getBackground() instanceof GradientDrawable
                ? (GradientDrawable) v.getBackground() : null;
        if (g == null || !animate) {
            GradientDrawable fresh = rounded(toColor, toRadius);
            v.setBackground(fresh);
            v.setTag(R.id.morph_state, new Object[]{toColor, toRadius});
            return;
        }
        Object prev = v.getTag(R.id.morph_state);
        if (!(prev instanceof Object[])) {
            GradientDrawable fresh = rounded(toColor, toRadius);
            v.setBackground(fresh);
            v.setTag(R.id.morph_state, new Object[]{toColor, toRadius});
            return;
        }
        Object[] cur = (Object[]) prev;
        int fromColor = (Integer) cur[0];
        float fromRad = (Float) cur[1];
        if (fromColor == toColor && Math.abs(fromRad - toRadius) < 0.5f) return;
        Object oldAnim = v.getTag(R.id.morph_anim);
        if (oldAnim instanceof ValueAnimator) ((ValueAnimator) oldAnim).cancel();
        ArgbEvaluator eval = new ArgbEvaluator();
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f).setDuration(220L);
        va.setInterpolator(EMPHASIZED);
        va.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            int c = (Integer) eval.evaluate(t, fromColor, toColor);
            float r = fromRad + (toRadius - fromRad) * t;
            g.setColor(c);
            g.setCornerRadius(r);
            cur[0] = c;
            cur[1] = r;
        });
        v.setTag(R.id.morph_anim, va);
        va.start();
    }

    /** Pastelizes an arbitrary RGB seed into a Material You tonal accent guaranteed readable with dark ink. */
    static int pastelize(int rgb) {
        float[] hsv = new float[3];
        Color.colorToHSV(rgb, hsv);
        if (hsv[1] < 0.14f) return PRIMARY;
        hsv[1] = Math.max(0.28f, Math.min(0.46f, hsv[1] * 0.72f));
        hsv[2] = Math.max(0.86f, Math.min(0.96f, hsv[2] * 1.15f));
        return Color.HSVToColor(hsv);
    }

    /** Deep dark on-accent ink matched to a Material You pastel seed. */
    static int onPastel(int pastel) {
        float[] hsv = new float[3];
        Color.colorToHSV(pastel, hsv);
        hsv[1] = Math.min(0.85f, hsv[1] * 1.4f);
        hsv[2] = 0.22f;
        return Color.HSVToColor(hsv);
    }

    static int withAlpha(int color, float a) {
        return Color.argb(Math.round(Math.max(0f, Math.min(1f, a)) * 255),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    /** Extracts the most vibrant color from album artwork and pastelizes it for Material You harmony. */
    static int sampleAccent(Bitmap src) {
        if (src == null) return PRIMARY;
        try {
            Bitmap s = Bitmap.createScaledBitmap(src, 12, 12, true);
            float best = 0f;
            int bestC = PRIMARY;
            float[] hsv = new float[3];
            for (int y = 0; y < 12; y++) {
                for (int x = 0; x < 12; x++) {
                    int p = s.getPixel(x, y);
                    Color.colorToHSV(p, hsv);
                    float sc = hsv[1] * hsv[2];
                    if (hsv[2] > 0.25f && hsv[1] > 0.22f && sc > best) { best = sc; bestC = p; }
                }
            }
            if (s != src) s.recycle();
            return best > 0.12f ? pastelize(bestC) : PRIMARY;
        } catch (Exception e) {
            return PRIMARY;
        }
    }

    static void noFocus(View v) {
        v.setFocusable(View.NOT_FOCUSABLE);
        v.setFocusableInTouchMode(false);
    }

    /**
     * Keeps Android's real status and navigation bars visible and transparent over Charm's dark canvas,
     * applying system-bar insets on top of each view's base padding so transitions never pop or reflow.
     */
    static void edgeToEdge(Activity a, View... paddedViews) {
        Window w = a.getWindow();
        w.getDecorView();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setNavigationBarContrastEnforced(false);
        WindowInsetsController ctrl = w.getInsetsController();
        if (ctrl != null) {
            ctrl.show(WindowInsets.Type.systemBars());
            ctrl.setSystemBarsAppearance(0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
        for (View v : paddedViews) {
            if (v == null) continue;
            final int bl = v.getPaddingLeft();
            final int bt = v.getPaddingTop();
            final int br = v.getPaddingRight();
            final int bb = v.getPaddingBottom();
            v.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bl + bars.left, bt + bars.top, br + bars.right, bb + bars.bottom);
                return insets;
            });
            v.requestApplyInsets();
        }
    }
}
