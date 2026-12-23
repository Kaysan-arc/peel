package app.peel.stickers;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.lang.reflect.Method;

/**
 * A piece of glass: what is behind it shows through softly, is bent at the rim and catches the light.
 * The things behind are drawn again by reference, so nothing is copied and the graphics chip does the work.
 * Phones before Android 13 get the same shape and light without the bending.
 */
final class Glass extends Drawable {
    /** Clear like a thick lens, or a little softer where words have to be read on it. */
    enum Kind {
        CLEAR(0, 34), SOFT(6, 26);
        final float blur, bend;

        Kind(float blur, float bend) {
            this.blur = blur;
            this.bend = bend;
        }
    }

    private static final String LENS =
            "uniform shader content; uniform float2 size; uniform float room; uniform float radius; uniform float dp;"
            + "uniform float4 from; uniform float4 to; uniform float shine; uniform float strength; uniform float calm; uniform float light;"
            + "half4 main(float2 p) {"
            + "  float2 c = p - room - size * .5;"
            + "  float2 q = abs(c) - size * .5 + radius;"
            + "  float d = min(max(q.x, q.y), 0.) + length(max(q, 0.)) - radius;"
            + "  if (d > 1.) return half4(0.);"
            + "  float2 side = float2(c.x < 0. ? -1. : 1., c.y < 0. ? -1. : 1.);"
            + "  float2 n = q.x > 0. && q.y > 0. ? normalize(q) * side : (q.x > q.y ? float2(side.x, 0.) : float2(0., side.y));"
            + "  float inside = max(-d, 0.);"
            // flat in the middle, so it is plainly seen through there, and round at the rim
            + "  float t = clamp(1. - inside / (19. * dp), 0., 1.);"
            + "  float bend = (1. - sqrt(max(0., 1. - t * t))) * strength * dp;"
            + "  half4 mid = content.eval(p - n * bend);"
            + "  half3 col = half3(content.eval(p - n * bend * .97).r, mid.g, content.eval(p - n * bend * 1.03).b);"
            + "  float4 tint = mix(from, to, clamp(((p.x - room) / size.x + (p.y - room) / size.y) * .5, 0., 1.));"
            + "  col = mix(col, half3(tint.rgb), half(tint.a));"
            // calmer right behind the icon, so it can be made out over any sticker
            + "  float near = length(c) / (30. * dp);"
            + "  col = mix(col, half3(light), half(calm * exp(-near * near)));"
            + "  float facing = dot(n, normalize(float2(-.6, -.8)));"
            + "  col *= half(1. - .16 * t * t * (1. - abs(facing)));"
            + "  float rim = smoothstep(1.15 * dp, .25 * dp, inside);"
            + "  col += half(rim * (.14 + .6 * pow(abs(facing), 2.)) * shine);"
            + "  return half4(clamp(col, 0., 1.), 1.) * half(clamp(.5 - d, 0., 1.));"
            + "}";
    private static Boolean works;

    private final View view;
    private final View[] behind;
    private final float dp;
    private final float radius;
    private final boolean bright;
    private final Kind kind;
    private int from;
    private int to;
    private boolean usable = true;
    private final Rim plain;
    private Object node; // a RenderNode, which older phones don't know
    private Lender lender;
    private int madeWidth, madeHeight;
    private boolean remake = true;
    private final int[] at = new int[2];
    private final int[] theirs = new int[2];

    private Glass(View view, Kind kind, float radius, int from, int to, View... behind) {
        this.kind = kind;
        this.view = view;
        this.behind = behind;
        this.from = from;
        this.to = to;
        dp = view.getResources().getDisplayMetrics().density;
        this.radius = radius * dp;
        bright = Look.current(view.getContext()).bright();
        plain = new Rim(solid(from), solid(to), this.radius, dp, bright);
    }

    /** Without the picture behind it the colour has to do the work. */
    private static int solid(int color) {
        return (color & 0xFFFFFF) | Math.max(color >>> 24, 0xCC) << 24;
    }

    /** Makes the view's background glass that shows the given views, the furthest one first. */
    static Glass put(View view, Kind kind, float radius, int from, int to, boolean ripples, View... behind) {
        Glass glass = new Glass(view, kind, radius, from, to, behind);
        if (ripples) {
            android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
            mask.setColor(-1);
            mask.setCornerRadius(glass.radius);
            view.setForeground(new RippleDrawable(ColorStateList.valueOf(glass.bright ? 0x303A4060 : 0x40FFFFFF), null, mask));
        }
        view.setBackground(glass);
        if (Build.VERSION.SDK_INT >= 33) {
            ViewTreeObserver.OnPreDrawListener look = () -> {
                glass.look();
                return true;
            };
            view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    v.getViewTreeObserver().addOnPreDrawListener(look);
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    v.getViewTreeObserver().removeOnPreDrawListener(look);
                }
            });
            if (view.isAttachedToWindow()) {
                view.getViewTreeObserver().addOnPreDrawListener(look);
            }
        }
        return glass;
    }

    void tint(int from, int to) {
        this.from = from;
        this.to = to;
        remake = true;
        plain.colors(solid(from), solid(to));
        invalidateSelf();
    }

    /** Looks at what is behind just before every frame. */
    @RequiresApi(33)
    private void look() {
        int width = getBounds().width(), height = getBounds().height();
        if (Boolean.FALSE.equals(works) || width <= 0 || height <= 0 || !view.isShown() || !view.isHardwareAccelerated()) {
            return;
        }
        int room = Math.round(22 * dp);
        if (node == null) {
            node = new RenderNode("glass");
            lender = new Lender(view.getContext());
        }
        RenderNode glass = (RenderNode) node;
        if (remake || width != madeWidth || height != madeHeight) {
            glass.setPosition(-room, -room, width + room, height + room);
            boolean first = works == null;
            works = Effects.set(glass, LENS, width, height, room, radius, dp, usable ? from : (from & 0xFFFFFF) | 0x33000000, usable ? to : (to & 0xFFFFFF) | 0x33000000, usable ? bright ? .8f : 1 : .3f, kind, kind == Kind.CLEAR && behind[behind.length - 1] instanceof androidx.recyclerview.widget.RecyclerView, bright);
            if (first || remake) {
                invalidateSelf();
            }
            remake = false;
            madeWidth = width;
            madeHeight = height;
            if (!works) {
                return;
            }
        }
        view.getLocationInWindow(at);
        RecordingCanvas canvas = glass.beginRecording();
        try {
            canvas.translate(room - at[0], room - at[1]);
            for (View one : behind) {
                if (one.getVisibility() != View.VISIBLE || one.getWidth() == 0) {
                    continue;
                }
                one.getLocationInWindow(theirs);
                canvas.save();
                if (one instanceof androidx.recyclerview.widget.RecyclerView) {
                    // only the rows that are really behind it, without the list's costly fading
                    ViewGroup list = (ViewGroup) one;
                    canvas.translate(theirs[0], theirs[1]);
                    float top = at[1] - room - theirs[1], bottom = top + height + 2 * room;
                    for (int i = 0; i < list.getChildCount(); i++) {
                        View row = list.getChildAt(i);
                        if (row.getBottom() > top && row.getTop() < bottom && row.getAnimation() == null) {
                            lender.lend(canvas, row);
                        }
                    }
                } else {
                    canvas.translate(theirs[0] - one.getLeft(), theirs[1] - one.getTop());
                    lender.lend(canvas, one);
                }
                canvas.restore();
            }
        } finally {
            glass.endRecording();
        }
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated() && Boolean.TRUE.equals(works) && node != null && ((RenderNode) node).hasDisplayList()) {
            canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            canvas.drawRenderNode((RenderNode) node);
            canvas.restore();
        } else {
            plain.setBounds(getBounds());
            plain.draw(canvas);
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean now = false;
        for (int one : state) {
            now |= one == android.R.attr.state_enabled;
        }
        if (now == usable) {
            return false;
        }
        usable = now;
        plain.setAlpha(usable ? 255 : 110);
        remake = true;
        invalidateSelf();
        return true;
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        outline.setRoundRect(getBounds(), Math.min(radius, getBounds().height() / 2f));
        outline.setAlpha(0); // a shadow would show through
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /** Only a parent may draw a view by reference, so this stands in for one. */
    private static final class Lender extends ViewGroup {
        Lender(android.content.Context context) {
            super(context);
        }

        void lend(Canvas canvas, View view) {
            drawChild(canvas, view, android.os.SystemClock.uptimeMillis());
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
        }
    }

    /** Android 13's effects, called by name because the app is built with older parts. */
    @RequiresApi(33)
    private static final class Effects {
        private static Class<?> effect, runtime;
        private static Method one, many, setEffect;

        static boolean set(RenderNode node, String code, float width, float height, float room, float radius, float dp, int from, int to, float shine, Kind kind, boolean busy, boolean bright) {
            try {
                if (effect == null) {
                    runtime = Class.forName("android.graphics.RuntimeShader");
                    one = runtime.getMethod("setFloatUniform", String.class, float.class);
                    many = runtime.getMethod("setFloatUniform", String.class, float[].class);
                    effect = Class.forName("android.graphics.RenderEffect");
                    setEffect = RenderNode.class.getMethod("setRenderEffect", effect);
                }
                Object lens = runtime.getConstructor(String.class).newInstance(code);
                many.invoke(lens, "size", new float[]{width, height});
                one.invoke(lens, "room", room);
                one.invoke(lens, "radius", Math.min(radius, height / 2));
                one.invoke(lens, "dp", dp);
                one.invoke(lens, "shine", shine);
                one.invoke(lens, "strength", kind.bend);
                one.invoke(lens, "calm", busy ? .5f : 0);
                one.invoke(lens, "light", bright ? .96f : .04f);
                many.invoke(lens, "from", parts(from));
                many.invoke(lens, "to", parts(to));
                Object bent = effect.getMethod("createRuntimeShaderEffect", runtime, String.class).invoke(null, lens, "content");
                if (kind.blur > 0) {
                    Object soft = effect.getMethod("createBlurEffect", float.class, float.class, Shader.TileMode.class).invoke(null, kind.blur * dp, kind.blur * dp, Shader.TileMode.CLAMP);
                    bent = effect.getMethod("createChainEffect", effect, effect).invoke(null, bent, soft);
                }
                setEffect.invoke(node, bent);
                return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                android.util.Log.w("Glass", "plain glass instead", e);
                return false;
            }
        }

        private static float[] parts(int color) {
            return new float[]{(color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f};
        }
    }

    /** Clear colour with light along its edge, for things that are too many for the real thing. */
    static final class Rim extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final float radius;
        private final float dp;
        private final boolean bright;
        private int from;
        private int to;
        private boolean faint;

        Rim(int from, int to, float radius, float dp, boolean bright) {
            this.from = from;
            this.to = to;
            this.radius = radius;
            this.dp = dp;
            this.bright = bright;
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(dp);
        }

        void colors(int from, int to) {
            this.from = from;
            this.to = to;
            onBoundsChange(getBounds());
        }

        @Override
        protected void onBoundsChange(Rect b) {
            box.set(b);
            box.inset(.6f * dp, .6f * dp);
            if (box.isEmpty()) {
                return;
            }
            fill.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, from, to, Shader.TileMode.CLAMP));
            // bright where the light comes from, a little where it leaves again
            float across = Math.min(b.width(), b.height() * 2.2f);
            edge.setShader(new LinearGradient(b.left, b.top, b.left + across, b.bottom,
                    bright ? new int[]{0xD9FFFFFF, 0x59FFFFFF, 0x33FFFFFF, 0x99FFFFFF} : new int[]{0x99FFFFFF, 0x38FFFFFF, 0x1FFFFFFF, 0x61FFFFFF},
                    new float[]{0, .35f, .7f, 1}, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            float r = Math.min(radius, box.height() / 2);
            canvas.drawRoundRect(box, r, r, fill);
            edge.setAlpha(faint ? 60 : 255);
            canvas.drawRoundRect(box, r, r, edge);
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            outline.setRoundRect(getBounds(), Math.min(radius, getBounds().height() / 2f));
            outline.setAlpha(0);
        }

        @Override
        public void setAlpha(int alpha) {
            fill.setAlpha(alpha);
            faint = alpha < 200;
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The small round buttons in the list. */
    static Drawable orb(android.content.Context context) {
        float dp = context.getResources().getDisplayMetrics().density;
        boolean bright = androidx.core.graphics.ColorUtils.calculateLuminance(Look.color(context, R.attr.ink)) < .3;
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), new Rim(bright ? 0x73FFFFFF : 0x38FFFFFF, bright ? 0x26FFFFFF : 0x0DFFFFFF, 99 * dp, dp, bright), null);
    }

    /** Less colour, so more of the sky is seen. */
    static int thin(int color) {
        return Build.VERSION.SDK_INT < 33 ? color : (color & 0xFFFFFF) | Math.round((color >>> 24) * .5f) << 24;
    }

    static int see(int color, float strength) {
        return (color & 0xFFFFFF) | Math.round(255 * strength) << 24;
    }

    /** Turns the buttons and bars of a screen into glass. */
    static void dress(android.app.Activity screen, View sky) {
        View list = screen.findViewById(R.id.sticker_pack_list);
        View[] behind = list == null ? new View[]{sky} : new View[]{sky, list};
        boolean bright = Look.current(screen).bright();
        int accent = Look.color(screen, R.attr.accent), end = Look.color(screen, R.attr.accentEnd);
        for (int id : new int[]{R.id.new_pack_button, R.id.main_button, R.id.make_button}) {
            View button = screen.findViewById(id);
            if (button != null) {
                put(button, Kind.CLEAR, 29, see(accent, bright ? .18f : .3f), see(end, bright ? .22f : .34f), true, behind);
                if (button instanceof com.google.android.material.button.MaterialButton) {
                    ((com.google.android.material.button.MaterialButton) button).setIconTint(ColorStateList.valueOf(Look.color(screen, R.attr.ink)));
                    ((com.google.android.material.button.MaterialButton) button).setTextColor(Look.color(screen, R.attr.ink));
                }
            }
        }
        int clear = bright ? 0x47FFF4E2 : see(Look.color(screen, R.attr.ground), .3f);
        int deep = bright ? 0x2EFFE6CC : see(Look.color(screen, R.attr.chosenEnd), .16f);
        for (int id : new int[]{R.id.telegram_button, R.id.open_whatsapp_button, R.id.add_button, R.id.edit_button,
                R.id.pick_button, R.id.review_button, R.id.sound_button, R.id.key_button}) {
            View button = screen.findViewById(id);
            if (button != null) {
                put(button, Kind.CLEAR, 29, clear, deep, true, behind);
                if (button instanceof com.google.android.material.button.MaterialButton) { // anything can be behind clear glass
                    ((com.google.android.material.button.MaterialButton) button).setIconTint(ColorStateList.valueOf(Look.color(screen, R.attr.ink)));
                }
            }
        }
        View bar = screen.findViewById(R.id.pick_bar);
        if (bar != null) {
            put(bar, Kind.SOFT, 32, see(Look.color(screen, R.attr.sheet), .5f), see(Look.color(screen, R.attr.ground), .46f), false, behind);
            }
        View field = screen.findViewById(R.id.pack_name_field);
        if (field != null) {
            float dp = field.getResources().getDisplayMetrics().density;
            int[] room = {field.getPaddingLeft(), field.getPaddingTop(), field.getPaddingRight(), field.getPaddingBottom()};
            field.setBackground(new Rim(see(Look.color(screen, R.attr.cardStart), .28f), see(Look.color(screen, R.attr.cardEnd), .2f), 20 * dp, dp, bright));
            field.setPadding(room[0], room[1], room[2], room[3]);
        }
    }
}
