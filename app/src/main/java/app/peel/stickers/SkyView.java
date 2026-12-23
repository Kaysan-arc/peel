package app.peel.stickers;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.LruCache;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.Random;

/**
 * Paints a theme's world. Everything follows from the clock and fixed seeds, so the sky just goes on
 * when one screen makes place for the next. What stands still is painted once and kept as pictures;
 * only what moves is drawn anew.
 */
public class SkyView extends View {
    private static final long FRAME = 33; // calm movement doesn't need more, and it saves battery
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); // for shaders that glow
    private final Path path = new Path();
    private final Path star = new Path();
    private final Path petal = new Path();
    private final float dp;
    private Look look = Look.JADE;
    private float horizon = .3f;
    private float scroll;
    private boolean still;
    private boolean moving = true;
    private boolean moon = true;
    private int width;
    private int height;
    private float line; // where the sky ends
    private Shader ground;
    private Shader glow;
    private Shader halo;
    private Scene scene;
    private final Path sickle = new Path();
    private float crescentAt;
    private final RectF place = new RectF();
    private final Shader[] shades = new Shader[4];
    /** x, y, size, phase, speed of each thing that moves. */
    private float[][] bits = new float[0][];
    private float[][] stars = new float[0][];
    private final World world;

    public SkyView(Context context) {
        this(context, null);
    }

    public SkyView(Context context, @Nullable AttributeSet attributes) {
        super(context, attributes);
        dp = getResources().getDisplayMetrics().density;
        world = new World(dp);
        look = Look.current(context);
        readSettings();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // a star with four points, one across
        star.moveTo(0, -1);
        star.quadTo(.12f, -.12f, 1, 0);
        star.quadTo(.12f, .12f, 0, 1);
        star.quadTo(-.12f, .12f, -1, 0);
        star.quadTo(-.12f, -.12f, 0, -1);
        star.close();
        // a petal with a notch, one long
        petal.moveTo(0, 1);
        petal.cubicTo(-.95f, .25f, -.65f, -.85f, -.16f, -1);
        petal.lineTo(0, -.72f);
        petal.lineTo(.16f, -1);
        petal.cubicTo(.65f, -.85f, .95f, .25f, 0, 1);
        petal.close();
    }

    void setLook(Look look) {
        this.look = look;
        build();
        invalidate();
    }

    /** How much of the height is sky. With 1 the whole view is a landscape, with 0 there is only ground. */
    void setHorizon(float horizon) {
        this.horizon = horizon;
        build();
        invalidate();
    }

    /** The land comes up while the packs scroll over it. */
    void setScroll(float pixels) {
        scroll = pixels;
        if (still || !moving) {
            invalidate();
        }
    }

    /** Without the moon and the big stars, for screens that have something else up there. */
    void setQuiet() {
        moon = false;
    }

    void readSettings() {
        moving = getContext().getSharedPreferences("app", Context.MODE_PRIVATE).getBoolean(SettingsActivity.MOVING, true);
        invalidate();
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        readSettings();
    }

    void setStill(boolean still) {
        this.still = still;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        width = w;
        height = h;
        build();
    }

    private static int alpha(int color, float alpha) {
        return color & 0xFFFFFF | Math.round(Color.alpha(color) * Math.max(0, Math.min(1, alpha))) << 24;
    }

    private void build() {
        if (width == 0 || height == 0) {
            return;
        }
        line = horizon >= 1 ? height * .84f : height * horizon;
        world.set(look, width, height, line, moon);
        if (World.whole(look)) {
            return;
        }
        float below = Math.max(1, height - line);
        ground = new LinearGradient(0, line, 0, line + Math.min(below, 420 * dp), look.hills[3], look.deep, Shader.TileMode.CLAMP);
        glow = new RadialGradient(0, 0, 1, new int[]{alpha(look.light, .55f), alpha(look.light, .16f), alpha(look.light, 0)}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP);
        halo = new RadialGradient(0, 0, 1, new int[]{alpha(look.light, .42f), alpha(look.light, .1f), alpha(look.light, 0)}, new float[]{.2f, .5f, 1}, Shader.TileMode.CLAMP);
        float unit = Math.min(line, width * .75f);
        float[] tops = {line - unit * .30f, line - unit * .19f, line - unit * .09f, line};
        for (int i = 0; i < 4; i++) {
            int mist = i == 3 ? look.hills[3] : mix(look.hills[i], look.sky[4], .28f - i * .06f);
            shades[i] = new LinearGradient(0, tops[i] - unit * .2f, 0, tops[i] + unit * .26f, look.hills[i], mist, Shader.TileMode.CLAMP);
        }
        Random random = new Random(look.seed * 31L + 7);
        int count = look.art == Look.Art.TWINKLE ? 34 : look.art == Look.Art.AURORA ? 60 : look.art == Look.Art.DAWN ? 5 : look.art == Look.Art.TIDE ? 24 : look.art == Look.Art.SAKURA ? 26 : 30;
        bits = new float[count][];
        for (int i = 0; i < count; i++) {
            bits[i] = new float[]{random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat()};
        }
        stars = new float[look.art == Look.Art.DAWN ? 0 : 46][];
        for (int i = 0; i < stars.length; i++) {
            stars[i] = new float[]{random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat()};
        }
        String name = look + " " + width + " " + height + " " + horizon + " " + moon;
        scene = SCENES.get(name);
        if (scene == null) {
            scene = new Scene(unit, tops);
            SCENES.put(name, scene);
        }
    }

    /** Paints the other themes in this size before they are asked for. */
    void prepareOthers() {
        int w = width, h = height;
        float to = horizon;
        Context context = getContext();
        new Thread(() -> {
            for (Look other : Look.values()) {
                SkyView painter = new SkyView(context);
                painter.look = other;
                painter.horizon = to;
                painter.width = w;
                painter.height = h;
                painter.build();
            }
        }).start();
    }

    /** Lets go of the pictures of themes that were only looked at. */
    static void forget() {
        SCENES.trimToSize(4);
    }

    private static final LruCache<String, Scene> SCENES = new LruCache<>(30);

    /** The pictures a sky is put together from. Those that take a colour when drawn are only masks. */
    private final class Scene {
        static final int SPRITE = 96;
        final Bitmap back; // half the size, as it is all soft colour
        final Bitmap[] land = new Bitmap[4];
        final Bitmap[] windows = new Bitmap[4];
        final int[] landTop = new int[4];
        final Bitmap star = mask(SkyView.this.star);
        final Bitmap petal = mask(SkyView.this.petal);
        final Bitmap spark = Bitmap.createBitmap(SPRITE, SPRITE, Bitmap.Config.ARGB_8888);
        final Bitmap[] rays = new Bitmap[3];
        final Bitmap branch;

        Scene(float unit, float[] tops) {
            int tall = Math.max(2, Math.round(Math.min(height, line + unit * .2f) / 2));
            back = Bitmap.createBitmap(Math.max(1, width / 2), tall, Bitmap.Config.ARGB_8888);
            if (line > dp) {
                Canvas canvas = new Canvas(back);
                canvas.scale(.5f, .5f);
                Paint fill = new Paint();
                fill.setDither(true);
                fill.setShader(new LinearGradient(0, 0, 0, Math.max(1, line), look.sky, look.stops, Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, width + 2, tall * 2, fill);
                light(canvas, unit);
                for (int i = 0; i < 4; i++) {
                    boolean water = look.art == Look.Art.TIDE && i > 0;
                    landTop[i] = Math.round(tops[i] - unit * .32f);
                    land[i] = Bitmap.createBitmap(width, Math.max(1, Math.round(unit * .72f)), Bitmap.Config.ALPHA_8);
                    Canvas on = new Canvas(land[i]);
                    on.translate(0, -landTop[i]);
                    Path own = World.land(look, i, tops[i], unit, width, height, dp);
                    on.drawPath(own != null ? own : water ? water(i, tops[i], unit) : hill(i, tops[i], unit), new Paint(Paint.ANTI_ALIAS_FLAG));
                    if (look.art == Look.Art.NEON && i < 3) {
                        windows[i] = Bitmap.createBitmap(width, land[i].getHeight(), Bitmap.Config.ARGB_8888);
                        Canvas lit = new Canvas(windows[i]);
                        lit.translate(0, -landTop[i]);
                        World.windows(lit, look, i, tops[i], unit, width, dp);
                    }
                }
            }
            back.setHasAlpha(false);
            Canvas on = new Canvas(spark);
            on.translate(SPRITE / 2f, SPRITE / 2f);
            on.scale(SPRITE / 2f, SPRITE / 2f);
            Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
            light.setShader(new RadialGradient(0, 0, 1, new int[]{look.light, alpha(look.light, .45f), alpha(look.light, 0)}, new float[]{0, .25f, 1}, Shader.TileMode.CLAMP));
            on.drawCircle(0, 0, 1, light);
            int[] bands = {0xFFC58CF0, 0xFF8E7BF0, 0xFFF0A8E0};
            for (int i = 0; look.art == Look.Art.AURORA && i < 3; i++) {
                rays[i] = Bitmap.createBitmap(1, 256, Bitmap.Config.ARGB_8888);
                Paint ray = new Paint();
                ray.setShader(new LinearGradient(0, 0, 0, 256, new int[]{alpha(bands[i], 0), alpha(bands[i], .16f), alpha(bands[i], .62f), alpha(bands[i], 0)}, new float[]{0, .5f, .86f, 1}, Shader.TileMode.CLAMP));
                new Canvas(rays[i]).drawRect(0, 0, 1, 256, ray);
            }
            if (look.art == Look.Art.SAKURA && moon && line > dp) {
                branch = Bitmap.createBitmap(Math.max(1, Math.round(width * .62f)), Math.max(1, Math.round(unit * .62f)), Bitmap.Config.ARGB_8888);
                Canvas tree = new Canvas(branch);
                tree.translate(-width * .5f, 0);
                branch(tree, unit);
            } else {
                branch = null;
            }
        }

        private Bitmap mask(Path shape) {
            Bitmap mask = Bitmap.createBitmap(SPRITE, SPRITE, Bitmap.Config.ALPHA_8);
            Canvas canvas = new Canvas(mask);
            canvas.translate(SPRITE / 2f, SPRITE / 2f);
            canvas.scale(SPRITE / 2f, SPRITE / 2f);
            canvas.drawPath(shape, new Paint(Paint.ANTI_ALIAS_FLAG));
            return mask;
        }
    }

    /** Draws a picture around a point. The colour is that of the paint if the picture is a mask. */
    private void sprite(Canvas canvas, Bitmap picture, float x, float y, float halfWidth, float halfHeight, Paint paint) {
        place.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
        canvas.drawBitmap(picture, null, place, paint);
    }

    /** One stretch of waves that fits on to itself. */
    private Path water(int row, float top, float unit) {
        Path water = new Path();
        water.moveTo(-dp, height + dp);
        for (float x = 0; x <= width + dp; x += dp) {
            double u = x / width * 6.283185;
            water.lineTo(x, top + (float) (Math.sin(u * (row == 1 ? 1 : 2) + row) * .6 + Math.sin(u * 3 + row * 2) * .28) * unit * .035f);
        }
        water.lineTo(width + dp, height + dp);
        water.close();
        return water;
    }

    /** The glow over the land, and the sun or the moon. */
    private void light(Canvas canvas, float unit) {
        shine(canvas, glow, width * .5f, line, width * .8f, look.art == Look.Art.AURORA ? .25f : .6f);
        float x = width * .77f;
        float up = look.art == Look.Art.DAWN ? .34f : look.art == Look.Art.TIDE ? .36f : .55f;
        float radius = unit * moonSize();
        if (radius > 0) {
            shine(canvas, halo, x, line - unit * up, look.art == Look.Art.DAWN ? unit * .62f : radius * 4.6f, .9f);
            if (look.art == Look.Art.DAWN) {
                shine(canvas, halo, x, line - unit * up, unit * .34f, 1);
            }
        }
    }

    private float moonSize() {
        if (!moon) {
            return 0;
        }
        switch (look.art) {
            case TWINKLE:
                return .10f;
            case DAWN:
                return .115f;
            case SAKURA:
                return .17f;
            case TIDE:
                return .12f;
            case FIREFLY:
                return .085f;
            case NEON:
                return .15f;
            default:
                return 0;
        }
    }

    private static int mix(int a, int b, float part) {
        part = Math.max(0, Math.min(1, part));
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * part), Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * part), Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * part));
    }

    /** The outline of one row of hills: peaks, rolling land or a wood. */
    private Path hill(int row, float top, float unit) {
        Path hill = new Path();
        float over = 30 * dp;
        Random random = new Random(look.seed * 100L + row);
        float a = random.nextFloat() * 6, b = random.nextFloat() * 6, c = random.nextFloat() * 6;
        boolean peaks = (look.art == Look.Art.TWINKLE || look.art == Look.Art.AURORA) && row < 3;
        float tall = unit * (row == 3 ? .045f : .13f - row * .02f);
        hill.moveTo(-over, height + over);
        float step = 3 * dp;
        for (float x = -over; x <= width + over; x += step) {
            hill.lineTo(x, top - rise(x / width, a, b, c, peaks, row) * tall);
        }
        hill.lineTo(width + over, height + over);
        hill.close();
        if (look.art == Look.Art.FIREFLY && row > 0) { // a wood of firs, taller in front
            for (float x = -over; x < width + over; ) {
                float size = unit * (.055f + row * .022f) * (.6f + random.nextFloat() * .8f);
                float foot = top - rise(x / width, a, b, c, false, row) * tall + 3 * dp;
                fir(hill, x, foot, size);
                x += size * (.32f + random.nextFloat() * (row == 3 ? 1.5f : .55f));
            }
        }
        return hill;
    }

    private static float rise(float x, float a, float b, float c, boolean peaks, int row) {
        if (!peaks) {
            return (float) (Math.sin(x * (4.2 + row) + a) * .62 + Math.sin(x * (8.5 + row * 2) + b) * .27);
        }
        float big = tooth(x * (1.55f + row * .6f) + a), middle = tooth(x * (4.1f + row) + b), small = tooth(x * 13 + c);
        return big * 1.5f + middle * .55f + small * .13f - .7f;
    }

    private static float tooth(float x) {
        float part = x - (float) Math.floor(x);
        return 1 - Math.abs(part * 2 - 1);
    }

    private static void fir(Path path, float x, float foot, float size) {
        path.moveTo(x, foot - size);
        for (int side = 1; side >= -1; side -= 2) {
            float[] outs = side == 1 ? new float[]{.12f, .19f, .27f} : new float[]{.27f, .19f, .12f};
            float[] downs = side == 1 ? new float[]{.38f, .68f, 1} : new float[]{1, .68f, .38f};
            for (int i = 0; i < 3; i++) {
                if (side == 1) {
                    path.lineTo(x + outs[i] * size, foot - size + downs[i] * size);
                    path.lineTo(x + outs[i] * size * .45f, foot - size + downs[i] * size * .97f);
                } else {
                    path.lineTo(x - outs[i] * size * .45f, foot - size + downs[i] * size * .97f);
                    path.lineTo(x - outs[i] * size, foot - size + downs[i] * size);
                }
            }
        }
        path.close();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (width == 0) {
            return;
        }
        float t = still || !moving ? 20 : SystemClock.uptimeMillis() / 1000f;
        if (World.whole(look)) {
            world.draw(canvas, t, scroll);
            next();
            return;
        }
        float up = Math.min(scroll * .45f, Math.max(0, line - 40 * dp)); // the land rises over the sky
        if (line > dp) {
            canvas.save();
            canvas.translate(0, -up * .35f);
            place.set(0, 0, width, scene.back.getHeight() * 2);
            soft.setShader(null);
            soft.setAlpha(255);
            canvas.drawBitmap(scene.back, null, place, soft);
            behind(canvas, t);
            canvas.restore();
            for (int i = 0; i < 4; i++) {
                canvas.save();
                canvas.translate(0, -up * (.5f + i * .1667f));
                if (look.art == Look.Art.TIDE && i > 0) {
                    wave(canvas, i, t);
                } else {
                    land(canvas, i, 0, 0);
                    if (scene.windows[i] != null) {
                        paint.setColor(0xFF000000);
                        canvas.drawBitmap(scene.windows[i], 0, scene.landTop[i], paint);
                    }
                }
                canvas.restore();
            }
        }
        canvas.save();
        canvas.translate(0, -up);
        paint.setAlpha(255);
        paint.setShader(ground);
        canvas.drawRect(0, line + (line > dp ? 12 * dp : 0), width, height + up, paint);
        paint.setShader(null);
        world.ground(canvas, t);
        canvas.restore();
        inFront(canvas, t);
        next();
    }

    private void next() {
        if (!still && moving && isShown()) {
            postInvalidateDelayed(FRAME);
        }
    }

    private void land(Canvas canvas, int row, int x, float y) {
        paint.setColor(0xFF000000);
        paint.setShader(shades[row]);
        canvas.drawBitmap(scene.land[row], x, scene.landTop[row] + y, paint);
        paint.setShader(null);
    }

    private void shine(Canvas canvas, Shader shader, float x, float y, float radius, float strength) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(radius, radius);
        soft.setShader(shader);
        soft.setAlpha(Math.round(255 * Math.max(0, Math.min(1, strength))));
        canvas.drawCircle(0, 0, 1, soft);
        canvas.restore();
    }

    private void star(Canvas canvas, float x, float y, float size, float strength) {
        paint.setColor(alpha(look.light, strength));
        sprite(canvas, scene.star, x, y, size, size, paint);
    }

    private static float wink(float t, float phase, float speed) {
        return .5f + .5f * (float) Math.sin(t * (.5 + speed * 1.4) + phase * 6.283);
    }

    private void behind(Canvas canvas, float t) {
        float unit = Math.min(line, width * .75f);
        float mx = width * .77f;
        float my = line - unit * .55f;
        for (float[] s : stars) {
            float y = s[1] * s[1] * line * .8f;
            paint.setColor(alpha(look.light, (.12f + .5f * wink(t, s[2], s[3])) * (1 - y / line)));
            canvas.drawCircle(s[0] * width, y, (.5f + s[3] * .7f) * dp, paint);
        }
        switch (look.art) {
            case TWINKLE:
                moon(canvas, mx, my, unit * .10f, true);
                for (int i = 0; i < 20; i++) {
                    float[] b = bits[i];
                    float x = (.42f + b[0] * .57f) * width, y = (.33f + b[1] * .42f) * line;
                    if (moon && Math.hypot(x - mx, y - my) > unit * .17f) {
                        float w = wink(t, b[3], b[4]);
                        star(canvas, x, y, (2.2f + b[2] * 4.2f) * dp * (.65f + .35f * w), .25f + .75f * w);
                    }
                }
                shooting(canvas, t);
                break;
            case AURORA:
                for (int i = 0; i < 3; i++) {
                    curtain(canvas, i, t);
                }
                for (int i = 0; i < 10; i++) {
                    float w = wink(t, bits[i][3], bits[i][4]);
                    star(canvas, (.42f + bits[i][0] * .57f) * width, (.33f + bits[i][1] * .3f) * line, (1.6f + bits[i][2] * 2.4f) * dp, .2f + .7f * w);
                }
                shooting(canvas, t + 4);
                break;
            case DAWN:
                if (!moon) {
                    break;
                }
                paint.setColor(0xFFFFF3D8);
                canvas.drawCircle(mx, line - unit * .34f, unit * .115f, paint);
                birds(canvas, t);
                break;
            case SAKURA:
                moon(canvas, mx, my, unit * .17f, false);
                break;
            case TIDE:
                moon(canvas, mx, line - unit * .36f, unit * .12f, false);
                break;
            case NEON:
                moon(canvas, mx, my, unit * .15f, false);
                break;
            case LANTERN:
                world.behind(canvas, t);
                break;
            default:
                moon(canvas, mx, my, unit * .085f, false);
        }
    }

    private void moon(Canvas canvas, float x, float y, float radius, boolean crescent) {
        if (!moon) {
            return;
        }
        paint.setColor(look.light);
        if (crescent) {
            if (crescentAt != x + y + radius) {
                crescentAt = x + y + radius;
                sickle.rewind();
                sickle.addCircle(x, y, radius, Path.Direction.CW);
                Path bite = new Path();
                bite.addCircle(x + radius * .46f, y - radius * .24f, radius * .86f, Path.Direction.CW);
                sickle.op(bite, Path.Op.DIFFERENCE);
            }
            canvas.drawPath(sickle, paint);
        } else {
            canvas.drawCircle(x, y, radius, paint);
            paint.setColor(alpha(look.sky[3], .22f));
            canvas.drawCircle(x - radius * .32f, y - radius * .2f, radius * .24f, paint);
            canvas.drawCircle(x + radius * .3f, y + radius * .28f, radius * .17f, paint);
            canvas.drawCircle(x + radius * .22f, y - radius * .46f, radius * .1f, paint);
        }
    }

    private void shooting(Canvas canvas, float t) {
        float turn = 11;
        float part = (t % turn) / .9f;
        if (part > 1) {
            return;
        }
        Random random = new Random((long) (t / turn));
        float x = width * (.15f + random.nextFloat() * .5f) + part * width * .34f;
        float y = line * (.06f + random.nextFloat() * .22f) + part * line * .22f;
        float fade = (float) Math.sin(part * Math.PI);
        for (int i = 0; i < 16; i++) {
            paint.setColor(alpha(look.light, fade * (1 - i / 16f) * .8f));
            canvas.drawCircle(x - i * 4 * dp, y - i * 2.6f * dp * line / width, (1.7f - i * .09f) * dp, paint);
        }
        star(canvas, x, y, 5 * dp, fade);
    }

    /** One band of northern light: thin rays standing on a line that slowly folds. */
    private void curtain(Canvas canvas, int i, float t) {
        soft.setShader(null);
        float wide = 4 * dp, unit = Math.min(line, width * .75f);
        float foot = line - unit * (.62f - i * .13f);
        for (float x = -wide; x < width + wide; x += wide) {
            double u = x / width * 6.283;
            float fold = (float) (Math.sin(u * .7 + t * .17 + i * 2.1) * .11 + Math.sin(u * 1.7 - t * .23 + i) * .045);
            float ray = (float) (.62 + .2 * Math.sin(u * 7.3 + t * .55 + i * 3) + .18 * Math.sin(u * 17 - t * .8 + i));
            float drift = (float) (.55 + .45 * Math.sin(u * .55 - t * .21 + i * 1.9));
            soft.setAlpha(Math.round(235 * Math.max(0, Math.min(1, ray * drift))));
            float top = foot + fold * unit - unit * .72f * (.75f + .25f * ray);
            place.set(x, top, x + wide, top + unit * .95f * (.75f + .25f * ray));
            canvas.drawBitmap(scene.rays[i], null, place, soft);
        }
    }

    private void wave(Canvas canvas, int row, float t) {
        float unit = Math.min(line, width * .75f);
        float top = line - unit * (row == 1 ? .16f : row == 2 ? .08f : 0);
        int x0 = Math.floorMod(Math.round(t * width * (.028f + row * .009f)) * (row == 2 ? -1 : 1), width);
        float bob = (float) Math.sin(t * .7 + row * 2) * unit * .008f;
        land(canvas, row, x0, bob);
        land(canvas, row, x0 - width, bob);
        if (row < 3) { // the sun lies on the water
            for (int i = 0; i < 5; i++) {
                float wide = unit * (.05f + .05f * wink(t, i * .23f + row * .4f, .7f));
                float x = width * .77f + (float) Math.sin(t * .6 + i * 2.2 + row) * unit * .03f, y = top + unit * (.035f + i * .017f);
                paint.setColor(alpha(look.light, .5f - i * .08f));
                canvas.drawRoundRect(x - wide, y, x + wide, y + 1.6f * dp, dp, dp, paint);
            }
        }
    }

    private void birds(Canvas canvas, float t) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xB03A4060);
        for (float[] b : bits) {
            float size = (4 + b[2] * 5) * dp;
            paint.setStrokeWidth(size * .17f);
            float x = (.46f + (b[0] + t * (.012f + .005f * b[4])) % 1f * .64f) * width;
            float y = (.3f + b[1] * .26f) * line + (float) Math.sin(t * .6 + b[3] * 6) * 5 * dp;
            float flap = (float) Math.sin(t * 5 + b[3] * 6.283) * .35f + .25f;
            path.rewind();
            path.moveTo(x - size, y - size * flap);
            path.quadTo(x - size * .45f, y - size * (.3f + flap * .5f), x, y);
            path.quadTo(x + size * .45f, y - size * (.3f + flap * .5f), x + size, y - size * flap);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void branch(Canvas canvas, float unit) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path path = new Path();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFF3A2038);
        float[][] twigs = {{1.03f, .20f, .84f, .27f, .60f, .22f, 5}, {.86f, .255f, .78f, .36f, .68f, .40f, 3}, {.74f, .25f, .66f, .17f, .55f, .13f, 2.6f}};
        for (float[] twig : twigs) {
            paint.setStrokeWidth(twig[6] * dp * .8f);
            path.rewind();
            path.moveTo(twig[0] * width, twig[1] * unit * 1.2f);
            path.quadTo(twig[2] * width, twig[3] * unit * 1.2f, twig[4] * width, twig[5] * unit * 1.2f);
            canvas.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        Random random = new Random(5);
        for (float[] twig : twigs) {
            for (int i = 0; i < 6; i++) {
                float s = .22f + i * .155f, r = 1 - s;
                float x = (r * r * twig[0] + 2 * r * s * twig[2] + s * s * twig[4]) * width + (random.nextFloat() - .5f) * 14 * dp;
                float y = (r * r * twig[1] + 2 * r * s * twig[3] + s * s * twig[5]) * unit * 1.2f + (random.nextFloat() - .5f) * 16 * dp;
                blossom(canvas, x, y, (4.2f + random.nextFloat() * 3.4f) * dp, random.nextFloat() * 72);
            }
        }
    }

    private void blossom(Canvas canvas, float x, float y, float size, float turn) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(turn);
        for (int i = 0; i < 5; i++) {
            canvas.rotate(72);
            paint.setColor(i % 2 == 0 ? 0xFFFFD3DA : 0xFFF9BCC9);
            canvas.save();
            canvas.translate(0, -size * .62f);
            canvas.scale(size * .56f, size * .56f);
            canvas.drawPath(petal, paint);
            canvas.restore();
        }
        paint.setColor(0xFFD9688A);
        canvas.drawCircle(0, 0, size * .17f, paint);
        canvas.restore();
    }

    /** What floats in front of the land, all the way down between the packs. */
    private void inFront(Canvas canvas, float t) {
        switch (look.art) {
            case TWINKLE:
                for (int i = 20; i < bits.length; i++) {
                    float[] b = bits[i];
                    float w = wink(t, b[3], b[4]);
                    star(canvas, b[0] * width, line + (height - line) * (.06f + b[1] * .9f), (2 + b[2] * 3) * dp, .06f + .26f * w);
                }
                break;
            case FIREFLY:
                for (float[] b : bits) {
                    float x = b[0] * width + (float) (Math.sin(t * (.2 + b[4] * .3) + b[3] * 6) * 26 + Math.sin(t * .7 + b[2] * 6) * 8) * dp;
                    float y = line * .62f + b[1] * (height - line * .62f) + (float) Math.cos(t * (.25 + b[2] * .3) + b[4] * 6) * 22 * dp;
                    float w = wink(t * 1.3f, b[3], b[4]);
                    w *= w * (y < line * 1.25f ? 1 : .55f);
                    soft.setShader(null);
                    soft.setAlpha(Math.round(255 * Math.min(1, w)));
                    sprite(canvas, scene.spark, x, y, (7 + b[2] * 9) * dp, (7 + b[2] * 9) * dp, soft);
                }
                break;
            case SAKURA:
                if (scene.branch != null) {
                    canvas.save();
                    canvas.translate(0, 34 * dp - scroll * .6f);
                    canvas.rotate((float) Math.sin(t * .5) * 1.2f, width, 0);
                    soft.setShader(null);
                    soft.setAlpha(255);
                    canvas.drawBitmap(scene.branch, width * .5f, 0, soft);
                    canvas.restore();
                }
                for (float[] b : bits) {
                    float fall = (b[1] + t * (.018f + b[4] * .02f)) % 1.1f - .05f;
                    float x = ((b[0] + t * .008f + (float) Math.sin(t * .6 + b[3] * 6) * .03f) % 1.1f - .05f) * width;
                    float size = (3.2f + b[2] * 3.6f) * dp;
                    canvas.save();
                    canvas.translate(x, fall * height);
                    canvas.rotate((t * (18 + b[4] * 30) + b[3] * 360) % 360);
                    paint.setColor(alpha(0xFFFFC4D0, fall * height < line ? .85f : .32f));
                    sprite(canvas, scene.petal, 0, 0, size * (.45f + .55f * Math.abs((float) Math.sin(t * .9 + b[2] * 6))), size, paint);
                    canvas.restore();
                }
                break;
            case TIDE:
                for (float[] b : bits) {
                    float rise = 1 - (b[1] + t * (.012f + b[4] * .02f)) % 1f;
                    float y = line + rise * (height - line) * 1.02f;
                    float x = b[0] * width + (float) Math.sin(t * .8 + b[3] * 6) * 7 * dp;
                    float size = (1.6f + b[2] * b[2] * 6) * dp;
                    float strength = Math.min(1, rise * 6) * .34f;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(dp);
                    paint.setColor(alpha(0xFFC8FFF4, strength));
                    canvas.drawCircle(x, y, size, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(alpha(0xFFC8FFF4, strength * .3f));
                    canvas.drawCircle(x, y, size, paint);
                    paint.setColor(alpha(Color.WHITE, strength * 1.3f));
                    canvas.drawCircle(x - size * .35f, y - size * .35f, size * .18f, paint);
                }
                break;
            case AURORA:
                for (int i = 10; i < bits.length; i++) { // snow
                    float[] b = bits[i];
                    float fall = (b[1] + t * (.010f + b[4] * .016f)) % 1f;
                    float x = (b[0] + (float) Math.sin(t * .35 + b[3] * 6) * .025f) * width;
                    paint.setColor(alpha(Color.WHITE, (.12f + b[2] * .3f) * (fall * height < line ? 1.3f : .7f)));
                    canvas.drawCircle(x, fall * height, (.7f + b[2] * 1.4f) * dp, paint);
                }
                break;
            default:
                world.inFront(canvas, t);
        }
    }
}
