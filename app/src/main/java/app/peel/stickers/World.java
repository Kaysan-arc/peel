package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The scenes that are more than hills under a moon. Some fill the whole view (a pond, space, the deep
 * sea), the others live in the sky over SkyView's land. Lengths are parts of the width.
 */
final class World {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF place = new RectF();
    private final float dp;
    private final float[][] bits = new float[70][5];
    private Look look;
    private int w;
    private int h;
    private float line;
    private float unit;
    private boolean open; // room for the big things at the top
    private Shader water;
    private Shader[] tints = new Shader[0];
    private Bitmap[] pictures = new Bitmap[0];
    private String drawn = "";

    World(float dp) {
        this.dp = dp;
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Scenes without any land. */
    static boolean whole(Look look) {
        return look.art == Look.Art.KOI || look.art == Look.Art.PLANET || look.art == Look.Art.JELLY;
    }

    void set(Look look, int width, int height, float line, boolean open) {
        this.look = look;
        w = width;
        h = height;
        this.line = line;
        unit = Math.min(line, width * .75f);
        this.open = open && line > dp;
        Random random = new Random(look.seed * 17L + 3);
        for (float[] bit : bits) {
            for (int i = 0; i < bit.length; i++) {
                bit[i] = random.nextFloat();
            }
        }
        water = new LinearGradient(0, 0, 0, h, new int[]{look.sky[0], look.sky[1], look.sky[2], look.sky[3], look.sky[4], look.deep}, new float[]{0, .12f, .26f, .44f, .66f, 1}, Shader.TileMode.CLAMP);
    }

    private static int alpha(int color, float part) {
        return color & 0xFFFFFF | Math.round(255 * Math.max(0, Math.min(1, part))) << 24;
    }

    private static float wink(float t, float phase, float speed) {
        return .5f + .5f * (float) Math.sin(t * (.5 + speed * 1.4) + phase * 6.283);
    }

    /** What stands still is painted once, when it is first needed. */
    private void prepare() {
        String now = look + " " + w + " " + line;
        if (now.equals(drawn)) {
            return;
        }
        drawn = now;
        tints = new Shader[0];
        switch (look.art) {
            case KOI:
                pictures = new Bitmap[]{pad(0xFF3E9A6C, 0xFF2F7F5E), pad(0xFF2F8468, 0xFF246B58), lotus()};
                break;
            case PLANET:
                pictures = new Bitmap[]{
                        planet(.125f, true, 0xFFF6B48F, 0xFFFFDDB8, 0xFFE58A86, 0xFFC76A8C),
                        planet(.045f, false, 0xFF6FC7C4, 0xFF9BE0D2, 0xFF4FA3B4, 0xFF3F86A6),
                        planet(.075f, false, 0xFFB58AE0, 0xFFD3B0F0, 0xFF9A6FD0, 0xFF7F58BE)};
                break;
            case JELLY:
                pictures = new Bitmap[]{glow(0xFFFF9FD6), glow(0xFF8FB4FF), streak(0xFFD6F2FF, .26f)};
                tints = new Shader[]{bell(0xFFFFD3EC, 0xFFF283C4, 0xFF9A5FD8), bell(0xFFD6E6FF, 0xFF82A8FA, 0xFF5B62D6)};
                break;
            case LANTERN:
                pictures = new Bitmap[]{lantern(), glow(0xFFFFA54F)};
                break;
            case NEON:
                pictures = new Bitmap[]{streak(0xFFFF5FA8, .5f), streak(0xFF48E0F0, .42f), streak(0xFFFFC27A, .42f)};
                break;
            default:
                pictures = new Bitmap[0];
        }
    }

    private static Bitmap sheet(float width, float height) {
        return Bitmap.createBitmap(Math.max(1, Math.round(width)), Math.max(1, Math.round(height)), Bitmap.Config.ARGB_8888);
    }

    private void put(Canvas canvas, Bitmap picture, float x, float y, float halfWidth, float strength) {
        float tall = halfWidth * picture.getHeight() / picture.getWidth();
        place.set(x - halfWidth, y - tall, x + halfWidth, y + tall);
        paint.setShader(null);
        paint.setColor(Color.BLACK);
        paint.setAlpha(Math.round(255 * Math.max(0, Math.min(1, strength))));
        canvas.drawBitmap(picture, null, place, paint);
    }

    private static Bitmap glow(int color) {
        Bitmap glow = sheet(128, 128);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new RadialGradient(64, 64, 64, new int[]{alpha(color, .60f), alpha(color, .22f), alpha(color, 0)}, new float[]{0, .42f, 1}, Shader.TileMode.CLAMP));
        new Canvas(glow).drawCircle(64, 64, 64, paint);
        return glow;
    }

    /** A ray of light, soft at its sides and fading downwards. */
    private static Bitmap streak(int color, float strength) {
        int[] pixels = new int[32 * 128];
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 32; x++) {
                float side = (float) Math.sin(Math.PI * (x + .5f) / 32), down = 1 - y / 127f;
                pixels[y * 32 + x] = alpha(color, strength * side * side * down);
            }
        }
        return Bitmap.createBitmap(pixels, 32, 128, Bitmap.Config.ARGB_8888);
    }

    /** A scene that fills the view. */
    void draw(Canvas canvas, float t, float scroll) {
        prepare();
        paint.setAlpha(255);
        paint.setShader(water);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        canvas.save();
        canvas.translate(0, -scroll * .22f);
        if (look.art == Look.Art.KOI) {
            pond(canvas, t);
        } else if (look.art == Look.Art.PLANET) {
            space(canvas, t);
        } else {
            sea(canvas, t);
        }
        canvas.restore();
    }

    // ------------------------------------------------------------------ the pond, seen from above

    private static final float[][] PADS = {{1.0f, .185f, .10f, 200, 0}, {.525f, .455f, .05f, 40, 1}, {.93f, .50f, .058f, 120, 1}, {.02f, .60f, .085f, -30, 0}, {.985f, 1.08f, .10f, 160, 1},
            {.05f, 1.42f, .075f, 10, 0}, {.52f, 1.76f, .06f, 80, 1}, {.95f, 1.93f, .11f, 210, 0}, {.08f, 2.12f, .10f, -60, 1}, {.66f, 2.42f, .09f, 30, 0}};
    /** Half the width of a koi from nose to tail, for a length of one. */
    private static final float[] SHAPE = {.03f, .072f, .098f, .110f, .110f, .100f, .084f, .064f, .045f, .030f, .020f};
    private final float[] sx = new float[SHAPE.length];
    private final float[] sy = new float[SHAPE.length];

    private void pond(Canvas canvas, float t) {
        for (int i = 0; i < 5; i++) { // rings where something touched the water
            float turn = 5.5f, at = t / turn + i * .2f, part = at - (float) Math.floor(at);
            Random random = new Random((long) Math.floor(at) * 31 + i);
            float x = (.1f + random.nextFloat() * .85f) * w, y = (.3f + random.nextFloat() * 1.8f) * w;
            for (int k = 0; k < 2; k++) {
                float grown = part - k * .16f;
                if (grown > 0) {
                    pen.setStrokeWidth(1.3f * dp);
                    pen.setColor(alpha(0xFFDDF6EC, .26f * (1 - part) * (1 - part)));
                    canvas.drawCircle(x, y, grown * .13f * w, pen);
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            koi(canvas, t, i + 2, .19f + .015f * (i % 2), i % 3);
        }
        if (open) {
            koi(canvas, t, 0, .20f, 0);
            koi(canvas, t, 1, .20f, 1);
        }
        for (int i = open ? 0 : 3; i < PADS.length; i++) {
            float[] pad = PADS[i];
            float x = pad[0] * w + (float) Math.sin(t * .35 + i) * .006f * w, y = pad[1] * w + (float) Math.cos(t * .3 + i * 2) * .006f * w, r = pad[2] * w;
            paint.setColor(0x38021A1E);
            canvas.drawCircle(x + r * .10f, y + r * .18f, r * .98f, paint);
            canvas.save();
            canvas.rotate(pad[3] + (float) Math.sin(t * .28 + i * 1.7) * 3, x, y);
            put(canvas, pictures[(int) pad[4]], x, y, r, 1);
            canvas.restore();
            if (i == 0 || i == 5 || i == 7) {
                put(canvas, pictures[2], x - r * .42f * (i == 5 ? -1 : 1), y + r * .20f, r * .58f, 1);
            }
        }
    }

    /** Where a koi's nose is. The first two circle each other, the rest wander. */
    private void swim(int fish, float t, float[] at) {
        if (fish < 2) {
            double turn = t * .42 + fish * Math.PI;
            at[0] = (.765f + .112f * (float) Math.cos(turn)) * w;
            at[1] = (.335f + .104f * (float) Math.sin(turn)) * w;
        } else {
            float wide = (float) h / w;
            at[0] = (.5f + .46f * (float) Math.sin(t * (.085 + fish * .009) + fish * 2.1)) * w;
            at[1] = (wide * (.36f + fish * .10f) + wide * .20f * (float) Math.sin(t * (.061 + fish * .006) + fish * 1.3)) * w;
        }
    }

    private final float[] here = new float[2];

    private void koi(Canvas canvas, float t, int fish, float length, int dress) {
        float seg = length * w / (SHAPE.length - 1);
        swim(fish, t, here);
        sx[0] = here[0];
        sy[0] = here[1];
        swim(fish, t - .1f, here);
        float speed = Math.max(.004f * w, (float) Math.hypot(sx[0] - here[0], sy[0] - here[1]) * 10);
        float px = sx[0], py = sy[0], dx = 1, dy = 0;
        for (int i = 1; i < SHAPE.length; i++) {
            swim(fish, t - i * seg / speed, here);
            float ax = here[0] - px, ay = here[1] - py, far = (float) Math.hypot(ax, ay);
            px = here[0];
            py = here[1];
            if (far > .01f) {
                dx = ax / far;
                dy = ay / far;
            }
            float sway = (float) Math.sin(t * 3.4 - i * .62 + fish) * .16f * i / SHAPE.length;
            sx[i] = sx[i - 1] + (dx - dy * sway) * seg;
            sy[i] = sy[i - 1] + (dy + dx * sway) * seg;
        }
        int[][] dresses = {{0xFFFFF4E8, 0xFFF26B3A}, {0xFFF58645, 0xFFFFEBD2}, {0xFFFFCB6B, 0xFFFFF6E4}};
        int body = dresses[dress][0], patch = dresses[dress][1];
        boolean deep = fish > 1; // those that wander swim deeper, dimmed by the water
        if (deep) {
            body = mix(body, look.sky[4], .55f);
            patch = mix(patch, look.sky[4], .55f);
        }
        float len = length * w;
        if (!deep) {
            body(0, SHAPE.length - 1, 1, len);
            canvas.save();
            canvas.translate(.016f * w, .028f * w);
            paint.setColor(0x33021A1E);
            canvas.drawPath(path, paint);
            canvas.restore();
        }
        fins(canvas, t, len, body);
        body(0, SHAPE.length - 1, 1, len);
        paint.setColor(body);
        canvas.drawPath(path, paint);
        paint.setColor(patch);
        body(1, 3, .80f, len);
        canvas.drawPath(path, paint);
        body(4, 6, .92f, len);
        canvas.drawPath(path, paint);
        body(7, 9, .80f, len);
        canvas.drawPath(path, paint);
        pen.setColor(alpha(Color.WHITE, deep ? .2f : .5f)); // the fin along its back
        pen.setStrokeWidth(len * .018f);
        path.rewind();
        path.moveTo(sx[3], sy[3]);
        path.quadTo(sx[5], sy[5], sx[7], sy[7]);
        canvas.drawPath(path, pen);
        float ax = sx[0] - sx[2], ay = sy[0] - sy[2], far = Math.max(.01f, (float) Math.hypot(ax, ay));
        paint.setColor(0xFF26303A);
        for (int side = -1; side <= 1; side += 2) {
            canvas.drawCircle(sx[1] + side * -ay / far * len * .052f, sy[1] + side * ax / far * len * .052f, len * .014f, paint);
        }
    }

    /** The outline around the spine between two of its points. */
    private void body(int from, int to, float part, float len) {
        path.rewind();
        float fx = 0, fy = 0, lx = 0, ly = 0;
        int n = to - from + 1;
        for (int k = 0; k <= 2 * n; k++) {
            int j = k % (2 * n), i = j < n ? from + j : to - (j - n), side = j < n ? 1 : -1;
            int a = Math.max(0, i - 1), b = Math.min(SHAPE.length - 1, i + 1);
            float dx = sx[b] - sx[a], dy = sy[b] - sy[a], far = Math.max(.01f, (float) Math.hypot(dx, dy)), wide = SHAPE[i] * len * part * side;
            if (part < 1 && (i == from || i == to)) {
                wide *= .55f;
            }
            float x = sx[i] - dy / far * wide, y = sy[i] + dx / far * wide;
            if (k == 0) {
                fx = lx = x;
                fy = ly = y;
                continue;
            }
            if (k == 1) {
                path.moveTo((lx + x) / 2, (ly + y) / 2);
            } else {
                path.quadTo(lx, ly, (lx + x) / 2, (ly + y) / 2);
            }
            lx = x;
            ly = y;
        }
        path.quadTo(fx, fy, (fx + sx[from + 1]) / 2, (fy + sy[from + 1]) / 2);
        path.close();
    }

    private void fins(Canvas canvas, float t, float len, int color) {
        paint.setColor(alpha(color, .62f));
        int end = SHAPE.length - 1;
        for (int k = 0; k < 2; k++) { // at the chest, and small ones further back
            int i = k == 0 ? 3 : 6;
            float dx = sx[i + 1] - sx[i], dy = sy[i + 1] - sy[i], far = Math.max(.01f, (float) Math.hypot(dx, dy)), size = len * (k == 0 ? .20f : .10f);
            dx /= far;
            dy /= far;
            for (int side = -1; side <= 1; side += 2) {
                float open = .75f + .16f * (float) Math.sin(t * 2.6 + side + k), nx = -dy * side, ny = dx * side;
                float bx = sx[i] + nx * SHAPE[i] * len * .8f, by = sy[i] + ny * SHAPE[i] * len * .8f;
                path.rewind();
                path.moveTo(bx, by);
                path.quadTo(bx + nx * size * open - dx * size * .1f, by + ny * size * open - dy * size * .1f, bx + (nx * open + dx * .7f) * size, by + (ny * open + dy * .7f) * size);
                path.quadTo(bx + (nx * .3f + dx * .8f) * size, by + (ny * .3f + dy * .8f) * size, bx + dx * size * .4f, by + dy * size * .4f);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
        float dx = sx[end] - sx[end - 1], dy = sy[end] - sy[end - 1], far = Math.max(.01f, (float) Math.hypot(dx, dy)), size = len * .27f;
        dx /= far;
        dy /= far;
        float x = sx[end - 1], y = sy[end - 1], beat = (float) Math.sin(t * 3.4 - 6.4) * .22f;
        path.rewind();
        path.moveTo(x, y);
        for (int side = -1; side <= 1; side += 2) {
            float nx = -dy * side, ny = dx * side, lean = .46f + beat * side;
            float tx = x + (dx + nx * lean) * size, ty = y + (dy + ny * lean) * size;
            path.moveTo(x, y);
            path.quadTo(x + (dx * .35f + nx * lean * 1.05f) * size, y + (dy * .35f + ny * lean * 1.05f) * size, tx, ty);
            path.quadTo(x + (dx * .72f + nx * lean * .35f) * size, y + (dy * .72f + ny * lean * .35f) * size, x + dx * size * .55f, y + dy * size * .55f);
            path.close();
        }
        canvas.drawPath(path, paint);
    }

    private Bitmap pad(int leaf, int vein) {
        float r = w * .11f;
        Bitmap pad = sheet(r * 2, r * 2);
        Canvas canvas = new Canvas(pad);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path shape = new Path();
        shape.moveTo(r, r * 1.04f);
        shape.arcTo(new RectF(2, 2, r * 2 - 2, r * 2 - 2), 14, 332, false);
        shape.close();
        paint.setColor(leaf);
        canvas.drawPath(shape, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(vein);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 11; i++) {
            double a = Math.toRadians(30 + i * 30);
            paint.setStrokeWidth(r * .028f);
            canvas.drawLine(r, r, r + (float) Math.cos(a) * r * .84f, r + (float) Math.sin(a) * r * .84f, paint);
        }
        paint.setStrokeWidth(r * .07f);
        paint.setColor(alpha(0xFFBFE8B4, .5f));
        canvas.drawArc(new RectF(r * .03f, r * .03f, r * 1.97f, r * 1.97f), 170, 150, false, paint);
        return pad;
    }

    private Bitmap lotus() {
        float r = w * .062f;
        Bitmap lotus = sheet(r * 2, r * 2);
        Canvas canvas = new Canvas(lotus);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.translate(r, r);
        int[] colors = {0xFFE77FA8, 0xFFF6A9C2, 0xFFFFD6DE};
        for (int ring = 0; ring < 3; ring++) {
            float size = r * (1 - ring * .24f);
            int n = 9 - ring * 2;
            for (int i = 0; i < n; i++) {
                canvas.save();
                canvas.rotate(i * 360f / n + ring * 17);
                Path petal = new Path();
                petal.moveTo(0, 0);
                petal.cubicTo(size * .34f, -size * .3f, size * .27f, -size * .78f, 0, -size);
                petal.cubicTo(-size * .27f, -size * .78f, -size * .34f, -size * .3f, 0, 0);
                paint.setColor(i % 2 == 0 ? colors[ring] : mix(colors[ring], Color.WHITE, .16f));
                canvas.drawPath(petal, paint);
                canvas.restore();
            }
        }
        paint.setColor(0xFFFFD36B);
        canvas.drawCircle(0, 0, r * .17f, paint);
        return lotus;
    }

    private static int mix(int a, int b, float part) {
        return androidx.core.graphics.ColorUtils.blendARGB(a, b, part);
    }

    // ------------------------------------------------------------------ space

    private void space(Canvas canvas, float t) {
        for (int i = 0; i < 58; i++) {
            float[] b = bits[i];
            paint.setColor(alpha(look.light, .14f + .5f * wink(t, b[2], b[3])));
            canvas.drawCircle(b[0] * w, b[1] * h * 1.1f, (.6f + b[3] * .9f) * dp, paint);
        }
        for (int i = 58; i < 70; i++) {
            float[] b = bits[i];
            star(canvas, b[0] * w, (.32f + b[1] * 2) * w, (2 + b[2] * 3.4f) * dp, .2f + .7f * wink(t, b[3], b[4]));
        }
        put(canvas, pictures[1], .07f * w, (.92f + .012f * (float) Math.sin(t * .4)) * w, .045f * w * 1.04f, 1);
        put(canvas, pictures[2], .94f * w, (1.62f + .012f * (float) Math.sin(t * .33 + 2)) * w, .075f * w * 1.04f, 1);
        if (!open) {
            return;
        }
        float x = .765f * w, y = (.325f + .008f * (float) Math.sin(t * .5)) * w, r = .125f * w;
        double turn = t * .38;
        float ox = (float) Math.cos(turn) * r * 2.02f, oy = (float) Math.sin(turn) * r * .60f;
        double lean = Math.toRadians(-17);
        float mx = x + (float) (ox * Math.cos(lean) - oy * Math.sin(lean)), my = y + (float) (ox * Math.sin(lean) + oy * Math.cos(lean));
        boolean near = Math.sin(turn) > 0;
        if (!near) {
            little(canvas, mx, my, r * .115f);
        }
        put(canvas, pictures[0], x, y, r * 2.1f, 1);
        if (near) {
            little(canvas, mx, my, r * .135f);
        }
        float part = (t % 9) / 1.1f; // a comet now and then
        if (part < 1) {
            float cx = (.30f + part * .5f) * w, cy = (.13f + part * .16f) * w, fade = (float) Math.sin(part * Math.PI);
            for (int i = 0; i < 18; i++) {
                paint.setColor(alpha(look.light, fade * .8f * (1 - i / 18f)));
                canvas.drawCircle(cx - i * 4 * dp, cy - i * 1.3f * dp, (1.8f - i * .085f) * dp, paint);
            }
        }
    }

    private void little(Canvas canvas, float x, float y, float r) {
        paint.setColor(0xFFFFF1DE);
        canvas.drawCircle(x, y, r, paint);
        paint.setColor(0x33A0567E);
        canvas.drawCircle(x + r * .25f, y + r * .2f, r * .32f, paint);
    }

    private void star(Canvas canvas, float x, float y, float size, float strength) {
        path.rewind();
        path.moveTo(x, y - size);
        path.quadTo(x + size * .12f, y - size * .12f, x + size, y);
        path.quadTo(x + size * .12f, y + size * .12f, x, y + size);
        path.quadTo(x - size * .12f, y + size * .12f, x - size, y);
        path.quadTo(x - size * .12f, y - size * .12f, x, y - size);
        paint.setColor(alpha(look.light, strength));
        canvas.drawPath(path, paint);
    }

    private Bitmap planet(float size, boolean ringed, int base, int light, int dark, int shade) {
        float r = size * w;
        Bitmap ball = sheet(r * 2.08f, r * 2.08f);
        Canvas on = new Canvas(ball);
        float c = r * 1.04f;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(base);
        on.drawCircle(c, c, r, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        on.save();
        on.rotate(-17, c, c);
        float[][] bands = {{-.74f, .16f, 0}, {-.34f, .12f, 1}, {-.10f, .20f, 0}, {.30f, .10f, 1}, {.52f, .22f, 1}};
        for (float[] band : bands) { // they bend with the ball
            Path stripe = new Path();
            float top = c + band[0] * r, bottom = top + band[1] * r;
            stripe.moveTo(c - r * 1.1f, top);
            stripe.quadTo(c, top + r * .14f, c + r * 1.1f, top);
            stripe.lineTo(c + r * 1.1f, bottom);
            stripe.quadTo(c, bottom + r * .16f, c - r * 1.1f, bottom);
            stripe.close();
            paint.setColor(band[2] == 0 ? light : dark);
            on.drawPath(stripe, paint);
        }
        on.restore();
        Path night = new Path();
        night.addCircle(c, c, r * 1.1f, Path.Direction.CW);
        Path day = new Path();
        day.addCircle(c - r * .30f, c - r * .24f, r * 1.06f, Path.Direction.CW);
        night.op(day, Path.Op.DIFFERENCE);
        paint.setColor(alpha(shade, .62f));
        on.drawPath(night, paint);
        if (!ringed) {
            return ball;
        }
        Bitmap all = sheet(r * 4.2f, r * 4.2f);
        Canvas canvas = new Canvas(all);
        float m = r * 2.1f;
        Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        halo.setShader(new RadialGradient(m, m, r * 2.1f, new int[]{alpha(light, .34f), alpha(light, .10f), alpha(light, 0)}, new float[]{.35f, .62f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(m, m, r * 2.1f, halo);
        ring(canvas, m, r, 180);
        canvas.drawBitmap(ball, m - c, m - c, null);
        ring(canvas, m, r, 0);
        return all;
    }

    /** One half of the rings: the far one goes behind the ball. */
    private void ring(Canvas canvas, float m, float r, int from) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.STROKE);
        canvas.save();
        canvas.rotate(-17, m, m);
        canvas.scale(1, .29f, m, m);
        float[][] rings = {{1.38f, .13f}, {1.60f, .20f}, {1.80f, .07f}};
        int[] colors = {0xFFE9A6A8, 0xFFFFE0BE, 0xFFD88FB4};
        for (int i = 0; i < 3; i++) {
            float at = rings[i][0] * r;
            paint.setStrokeWidth(rings[i][1] * r);
            paint.setColor(from == 180 ? mix(colors[i], 0xFF4A2368, .38f) : colors[i]);
            canvas.drawArc(new RectF(m - at, m - at, m + at, m + at), from, 180, false, paint);
        }
        canvas.restore();
    }

    // ------------------------------------------------------------------ the deep sea

    private static Shader bell(int top, int middle, int edge) {
        return new RadialGradient(-.25f, -.62f, 1.35f, new int[]{alpha(top, .98f), alpha(middle, .86f), alpha(edge, .72f)}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP);
    }

    private void sea(Canvas canvas, float t) {
        paint.setColor(Color.BLACK);
        for (int i = 0; i < 3; i++) { // light falls in from above
            float x = (.14f + i * .36f) * w, wide = (.10f + .05f * (i % 2)) * w;
            canvas.save();
            canvas.translate(x, -.12f * w);
            canvas.rotate(9 + (float) Math.sin(t * .22 + i * 1.6) * 2.5f);
            place.set(-wide, 0, wide, 1.5f * w);
            canvas.drawBitmap(pictures[2], null, place, paint);
            canvas.restore();
        }
        for (int i = 0; i < 44; i++) { // specks that glow
            float[] b = bits[i];
            float x = b[0] * w + (float) Math.sin(t * .3 + b[3] * 6) * 9 * dp, y = (1 - (b[1] + t * (.004f + b[4] * .007f)) % 1f) * h * 1.12f;
            paint.setColor(alpha(i % 3 == 0 ? 0xFFFFC4E6 : 0xFFC4ECFF, .10f + .5f * wink(t, b[2], b[3])));
            canvas.drawCircle(x, y, (.8f + b[2] * 1.5f) * dp, paint);
        }
        float tall = (float) h / w;
        for (int i = 0; i < 3; i++) {
            float[] b = bits[60 + i];
            float rise = (b[1] * .2f + i * .333f + t * .0055f) % 1f, x = (i % 2 == 0 ? .14f + b[0] * .25f : .66f + b[0] * .24f) * w;
            jelly(canvas, x + (float) Math.sin(t * .2 + i) * .03f * w, (tall * 1.12f - rise * (tall * .80f)) * w, (.050f + b[2] * .022f) * w, t, i * 1.9f, i % 2, .62f * Math.min(1, Math.min(rise, 1 - rise) * 8));
        }
        if (open) {
            jelly(canvas, (.935f + .008f * (float) Math.sin(t * .3)) * w, (.215f + .014f * (float) Math.sin(t * .37 + 2)) * w, .038f * w, t, 2.2f, 1, .8f);
            jelly(canvas, (.575f + .010f * (float) Math.sin(t * .24 + 1)) * w, (.375f + .014f * (float) Math.sin(t * .31)) * w, .034f * w, t, 4.1f, 1, .8f);
            jelly(canvas, (.765f + .010f * (float) Math.sin(t * .21)) * w, (.305f + .016f * (float) Math.sin(t * .42)) * w, .098f * w, t, 0, 0, 1);
        }
    }

    private void jelly(Canvas canvas, float x, float y, float size, float t, float phase, int color, float strength) {
        float beat = (float) Math.sin(t * 1.5 + phase), wide = size * (1 - .09f * beat), tall = size * (1 + .08f * beat);
        put(canvas, pictures[color], x, y - size * .2f, size * 2.5f, strength * .8f);
        int thread = color == 0 ? 0xFFFFB9E2 : 0xFFB4CCFF;
        for (int i = 0; i < 9; i++) {
            boolean arm = i >= 6;
            float at = arm ? (i - 7) * .24f : (i - 2.5f) * .33f, length = size * (arm ? 1.55f : 2.3f + .35f * (i % 3));
            pen.setStrokeWidth(size * (arm ? .085f : .024f));
            pen.setColor(alpha(thread, strength * (arm ? .50f : .55f)));
            path.rewind();
            float lx = x + at * wide, ly = y - size * .04f;
            path.moveTo(lx, ly);
            for (int k = 1; k <= 8; k++) {
                float part = k / 8f, nx = x + at * wide * (1 - part * .25f) + (float) Math.sin(t * 1.3 - k * .75 + phase + i * .5) * size * .17f * part, ny = y + length * part * (1 - .05f * beat);
                path.quadTo(lx, ly, (lx + nx) / 2, (ly + ny) / 2);
                lx = nx;
                ly = ny;
            }
            canvas.drawPath(path, pen);
        }
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(wide, tall);
        path.rewind();
        path.moveTo(-1, 0);
        path.cubicTo(-1.02f, -1.28f, 1.02f, -1.28f, 1, 0);
        for (int i = 0; i < 6; i++) { // its frilled hem
            float from = 1 - i / 3f, to = 1 - (i + 1) / 3f;
            path.quadTo((from + to) / 2, .19f, to, .02f * (i == 5 ? 0 : 1));
        }
        path.close();
        paint.setColor(Color.BLACK);
        paint.setAlpha(Math.round(255 * strength));
        paint.setShader(tints[color]);
        canvas.drawPath(path, paint);
        paint.setShader(null);
        paint.setColor(alpha(Color.WHITE, strength * .20f));
        path.rewind();
        path.moveTo(-.62f, -.12f);
        path.cubicTo(-.62f, -.92f, .62f, -.92f, .62f, -.12f);
        path.quadTo(0, .06f, -.62f, -.12f);
        canvas.drawPath(path, paint);
        pen.setColor(alpha(Color.WHITE, strength * .62f));
        pen.setStrokeWidth(.065f);
        place.set(-.80f, -.88f, .5f, .5f);
        canvas.drawArc(place, 196, 52, false, pen);
        canvas.restore();
    }

    // ------------------------------------------------------------------ things in the sky over land

    void behind(Canvas canvas, float t) {
        prepare();
        if (look.art == Look.Art.LANTERN) {
            for (int i = 0; i < 17; i++) {
                float[] b = bits[i];
                float rise = (b[1] + t * (.006f + b[4] * .006f)) % 1f, size = (.010f + b[2] * b[2] * .022f) * w;
                float x = (.40f + b[0] * .60f) * w + (float) Math.sin(t * .25 + b[3] * 6) * .014f * w;
                lantern(canvas, x, line * (.96f - rise * 1.05f), size, Math.min(1, Math.min(rise, 1 - rise) * 7) * (.55f + b[2] * .4f), t, i);
            }
            if (open) {
                lantern(canvas, (.605f + .008f * (float) Math.sin(t * .3)) * w, line - unit * (.44f + .012f * (float) Math.sin(t * .45)), .034f * w, .95f, t, 3);
                lantern(canvas, (.925f + .008f * (float) Math.sin(t * .27 + 2)) * w, line - unit * (.70f + .012f * (float) Math.sin(t * .4 + 1)), .030f * w, .95f, t, 5);
                lantern(canvas, (.785f + .010f * (float) Math.sin(t * .22)) * w, line - unit * (.555f + .014f * (float) Math.sin(t * .5)), .066f * w, 1, t, 0);
            }
        }
    }

    /** What is over the ground, and rises with it: here the city's lights on a wet street. */
    void ground(Canvas canvas, float t) {
        if (look.art != Look.Art.NEON || line <= dp) {
            return;
        }
        prepare();
        for (int i = 0; i < 13; i++) {
            float[] b = bits[i];
            float wide = (.006f + b[2] * .020f) * w, x = b[0] * w + (float) Math.sin(t * .9 + i) * 1.5f * dp;
            paint.setColor(Color.BLACK);
            paint.setAlpha(Math.round(255 * (.35f + .45f * wink(t, b[3], b[4]))));
            place.set(x - wide * 1.8f, line, x + wide * 1.8f, line + w * (.45f + .4f * b[1]));
            canvas.drawBitmap(pictures[i % 3], null, place, paint);
        }
    }

    void inFront(Canvas canvas, float t) {
        if (look.art == Look.Art.LANTERN) {
            prepare();
            for (int i = 20; i < 31; i++) {
                float[] b = bits[i];
                float rise = (b[1] + t * (.005f + b[4] * .005f)) % 1f, low = Math.max(line, .22f * h);
                lantern(canvas, b[0] * w + (float) Math.sin(t * .22 + b[3] * 6) * .02f * w, low + (1 - rise) * (h * 1.05f - low), (.010f + b[2] * .013f) * w, .5f * Math.min(1, Math.min(rise, 1 - rise) * 7), t, i);
            }
        } else if (look.art == Look.Art.NEON) {
            pen.setStrokeWidth(1.1f * dp);
            for (int i = 0; i < 60; i++) { // rain
                float[] b = bits[i];
                float fall = (b[1] + t * (.55f + b[4] * .45f)) % 1f, y = fall * h * 1.05f - 20 * dp, long_ = (9 + b[2] * 15) * dp;
                float x = (b[0] * 1.12f - fall * .10f) * w;
                pen.setColor(alpha(0xFFD6E4FF, .07f + b[2] * .17f));
                canvas.drawLine(x, y, x - long_ * .13f, y + long_, pen);
            }
        }
    }

    private void lantern(Canvas canvas, float x, float y, float size, float strength, float t, int i) {
        float burn = .82f + .12f * (float) Math.sin(t * 2.3 + i * 2) + .06f * (float) Math.sin(t * 5.1 + i);
        put(canvas, pictures[1], x, y + size * .4f, size * 2.9f, strength * burn * .85f);
        canvas.save();
        canvas.rotate((float) Math.sin(t * .6 + i * 1.3) * 3.5f, x, y);
        put(canvas, pictures[0], x, y, size, strength);
        canvas.restore();
    }

    private static Bitmap lantern() {
        Bitmap lantern = sheet(200, 250);
        Canvas canvas = new Canvas(lantern);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path body = new Path();
        body.moveTo(20, 40);
        body.cubicTo(24, 4, 176, 4, 180, 40);
        body.cubicTo(184, 110, 172, 170, 152, 232);
        body.quadTo(100, 246, 48, 232);
        body.cubicTo(28, 170, 16, 110, 20, 40);
        body.close();
        paint.setShader(new LinearGradient(0, 0, 0, 246, new int[]{0xFFD0563A, 0xFFF08A45, 0xFFFFC46A, 0xFFFFF0BE}, new float[]{0, .42f, .76f, 1}, Shader.TileMode.CLAMP));
        canvas.drawPath(body, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        paint.setShader(new RadialGradient(100, 205, 95, 0xE6FFFBE0, 0x00FFF0BE, Shader.TileMode.CLAMP));
        canvas.drawCircle(100, 205, 95, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4);
        paint.setColor(0x40A03A28);
        for (int side = -1; side <= 1; side += 2) {
            Path fold = new Path();
            fold.moveTo(100 + side * 30, 8);
            fold.quadTo(100 + side * 46, 120, 100 + side * 22, 240);
            canvas.drawPath(fold, paint);
        }
        paint.setStrokeWidth(9);
        paint.setColor(0x80B4502C);
        Path hem = new Path();
        hem.moveTo(46, 230);
        hem.quadTo(100, 244, 154, 230);
        canvas.drawPath(hem, paint);
        return lantern;
    }

    // ------------------------------------------------------------------ land that isn't hills

    /** left, right, roof and kind of each house in a row. They stay low on the left, under the title. */
    private static List<float[]> houses(Look look, int row, float top, float unit, int width) {
        List<float[]> houses = new ArrayList<>();
        Random random = new Random(look.seed * 100L + row);
        for (float x = -unit * .03f; x < width; ) {
            float wide = unit * (.055f + random.nextFloat() * .055f) * (.85f + row * .22f);
            float tall = unit * (.05f + random.nextFloat() * .21f) * (x < width * .46f ? .42f : 1) * (row == 2 ? .72f : 1);
            houses.add(new float[]{x, x + wide, top - tall, random.nextInt(5)});
            x += wide + (random.nextFloat() < .3f ? unit * .012f : 0);
        }
        return houses;
    }

    /** The outline of a row, or null for ordinary hills. */
    static Path land(Look look, int row, float top, float unit, int width, int height, float dp) {
        Path land = new Path();
        if (look.art == Look.Art.NEON) {
            if (row == 3) {
                land.addRect(-dp, top, width + dp, height, Path.Direction.CW);
                return land;
            }
            for (float[] house : houses(look, row, top, unit, width)) {
                float middle = (house[0] + house[1]) / 2, wide = house[1] - house[0];
                land.addRect(house[0], house[2], house[1], height, Path.Direction.CW);
                if (house[3] == 0) {
                    land.addRect(middle - dp * .7f, house[2] - unit * .055f, middle + dp * .7f, house[2], Path.Direction.CW);
                } else if (house[3] == 1) {
                    land.addRect(house[0] + wide * .2f, house[2] - unit * .018f, house[1] - wide * .2f, house[2], Path.Direction.CW);
                } else if (house[3] == 2) {
                    land.moveTo(house[0], house[2]);
                    land.lineTo(house[1], house[2] - unit * .035f);
                    land.lineTo(house[1], house[2]);
                    land.close();
                }
            }
            return land;
        }
        return null;
    }

    /** Windows and signs on a row of houses. */
    static void windows(Canvas canvas, Look look, int row, float top, float unit, int width, float dp) {
        Random random = new Random(look.seed * 7L + row);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] colors = {0xFFFFD08A, 0xFFFFB36B, 0xFFFF8CC0, 0xFF7DE8F0};
        float size = unit * (.0065f + row * .0022f), step = size * 2.7f;
        for (float[] house : houses(look, row, top, unit, width)) {
            float wide = house[1] - house[0];
            boolean sign = row > 0 && house[0] > width * .44f && random.nextFloat() < .42f;
            int across = Math.max(1, (int) ((wide - size) / step));
            float left = house[0] + (wide - (across - 1) * step) / 2;
            for (float y = house[2] + step; y < top + unit * .20f; y += step * 1.15f) {
                for (int i = 0; i < across; i++) {
                    if (random.nextFloat() < .40f) {
                        paint.setColor(alpha(colors[random.nextFloat() < .75f ? random.nextInt(2) : 2 + random.nextInt(2)], (.34f + row * .20f) * (.6f + random.nextFloat() * .4f)));
                        float x = left + i * step;
                        canvas.drawRect(x - size * .55f, y - size * .75f, x + size * .55f, y + size * .75f, paint);
                    }
                }
            }
            if (sign) {
                int color = random.nextBoolean() ? 0xFFFF5FA8 : 0xFF48E0F0;
                float x = house[0] + wide * (random.nextBoolean() ? .2f : .8f), y = house[2] + unit * .025f, tall = unit * (.05f + random.nextFloat() * .04f), half = unit * .008f;
                for (int i = 5; i >= 0; i--) {
                    float grow = i * unit * .006f;
                    paint.setColor(alpha(i == 0 ? mix(color, Color.WHITE, .35f) : color, i == 0 ? 1 : .11f));
                    canvas.drawRoundRect(x - half - grow, y - grow, x + half + grow, y + tall + grow, half + grow, half + grow, paint);
                }
            }
        }
    }
}
