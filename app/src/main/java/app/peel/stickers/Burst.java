package app.peel.stickers;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;

import java.util.Random;

/** A short shower in the theme's own colours for a pack that is ready or has arrived in WhatsApp. */
final class Burst extends View {
    static volatile boolean wanted;
    private static final float LASTS = 2.1f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final float[][] bits = new float[54][];
    private final int[] colors;
    private final float dp;
    private final boolean round;
    private long start;

    static void showIfWanted(Activity activity) {
        if (wanted) {
            wanted = false;
            Burst burst = new Burst(activity);
            ((ViewGroup) activity.getWindow().getDecorView()).addView(burst, new ViewGroup.LayoutParams(-1, -1));
            burst.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    }

    private Burst(Activity activity) {
        super(activity);
        dp = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Look look = Look.current(activity);
        colors = new int[]{Look.color(activity, R.attr.accent), Look.color(activity, R.attr.accentEnd), look.light, look.sky[3]};
        round = look.art == Look.Art.TIDE || look.art == Look.Art.JELLY || look.art == Look.Art.KOI || look.art == Look.Art.FIREFLY;
        if (look.art == Look.Art.SAKURA) {
            shape.moveTo(0, 1);
            shape.cubicTo(-.95f, .25f, -.65f, -.85f, 0, -.8f);
            shape.cubicTo(.65f, -.85f, .95f, .25f, 0, 1);
        } else {
            shape.moveTo(0, -1);
            shape.quadTo(.15f, -.15f, 1, 0);
            shape.quadTo(.15f, .15f, 0, 1);
            shape.quadTo(-.15f, .15f, -1, 0);
            shape.quadTo(-.15f, -.15f, 0, -1);
        }
        shape.close();
        Random random = new Random();
        for (int i = 0; i < bits.length; i++) {
            bits[i] = new float[]{random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat()};
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (start == 0) {
            start = now;
        }
        float t = (now - start) / 1000f;
        if (t > LASTS) {
            post(() -> {
                if (getParent() != null) {
                    ((ViewGroup) getParent()).removeView(this);
                }
            });
            return;
        }
        float height = getHeight();
        for (int i = 0; i < bits.length; i++) {
            float[] b = bits[i];
            float x = getWidth() * .5f + (b[0] - .5f) * getWidth() * 1.5f * (1 - (float) Math.exp(-t * 2.2f));
            float y = height * .92f - (.75f + b[1] * .75f) * height * t * 1.25f + .72f * height * t * t;
            float size = (5 + b[2] * 9) * dp;
            paint.setColor(colors[i % colors.length]);
            paint.setAlpha(Math.round(255 * Math.min(1, (LASTS - t) * 1.6f)));
            canvas.save();
            canvas.translate(x, y);
            canvas.rotate((b[3] - .5f) * 500 * t + b[3] * 360);
            if (round) {
                canvas.drawCircle(0, 0, size * .5f, paint);
            } else {
                canvas.scale(size, size);
                canvas.drawPath(shape, paint);
            }
            canvas.restore();
        }
        postInvalidateOnAnimation();
    }
}
