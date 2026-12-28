package com.charm.launcher;

import android.content.Context;
import android.graphics.Rect;
import android.view.Gravity;
import android.widget.FrameLayout;

/**
 * Seamless pure-black transition veil hosting the exact AGSL molded-glass Vega OrbView aligned
 * pixel-for-pixel to the Home (or Desk Stand) Orb so launching Gemini Live feels like one continuous
 * screen with zero shape jump or flash.
 */
final class LiveTransition extends FrameLayout {
    private final OrbView orb;

    LiveTransition(Context context, Rect orbAnchor) {
        super(context);
        setBackgroundColor(Ui.BG);
        orb = new OrbView(context, Ui.sc(context, 80f));
        orb.setState(OrbView.State.CONNECTING);
        Ui.noFocus(orb);

        FrameLayout.LayoutParams lp;
        if (orbAnchor != null && orbAnchor.width() > 0 && orbAnchor.height() >= Ui.sc(context, 120f)) {
            lp = new FrameLayout.LayoutParams(orbAnchor.width(), orbAnchor.height(), Gravity.TOP | Gravity.START);
            lp.leftMargin = orbAnchor.left;
            lp.topMargin = orbAnchor.top;
        } else {
            lp = new FrameLayout.LayoutParams(-1, Ui.sc(context, 240f), Gravity.CENTER);
        }
        addView(orb, lp);
    }

    void begin() {
        orb.setActive(true);
        orb.pulseOnWake();
        setAlpha(0f);
        animate().cancel();
        animate().alpha(1f).setDuration(140L).setInterpolator(Ui.EMPHASIZED).withLayer().start();
    }

    void stop() {
        animate().cancel();
        orb.setActive(false);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
