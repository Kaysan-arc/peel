package app.peel.stickers;

import android.content.Context;
import android.util.TypedValue;

import androidx.annotation.AttrRes;
import androidx.annotation.StringRes;
import androidx.annotation.StyleRes;

/** The themes. Each one is a small world: a sky, a horizon, and something that moves in it. */
enum Look {
    BLOOM(R.style.Look_Bloom, R.string.look_bloom, Art.SAKURA, 9,
            new int[]{0xFF160D22, 0xFF2C1A3A, 0xFF5A3158, 0xFFA9658C, 0xFFE8B6CC}, new float[]{0, .32f, .62f, .86f, 1},
            new int[]{0xFF8E5478, 0xFF63375F, 0xFF40254A, 0xFF26152F}, 0xFF0D0714, 0xFFF0DCEB),
    DUNE(R.style.Look_Dune, R.string.look_dune, Art.DAWN, 1,
            new int[]{0xFFA08D7A, 0xFFB9A48D, 0xFFD6BEA6, 0xFFEBD5C0, 0xFFF6E9DA}, new float[]{0, .3f, .6f, .84f, 1},
            new int[]{0xFFD9B49C, 0xFFC49A8A, 0xFFCDA68C, 0xFFDDBE9F}, 0xFFC4A07F, 0xFFFFF8EA),
    LAGOON(R.style.Look_Lagoon, R.string.look_lagoon, Art.TIDE, 4,
            new int[]{0xFF0A2230, 0xFF14464F, 0xFF2A7F7F, 0xFF7CC4B8, 0xFFE9DAEA}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF4F9E9E, 0xFF2B757A, 0xFF18535C, 0xFF0E333F}, 0xFF071C24, 0xFFEFE2F2),
    CRIMSON(R.style.Look_Crimson, R.string.look_crimson, Art.TWINKLE, 0,
            new int[]{0xFF16060B, 0xFF3A0E1A, 0xFF74202F, 0xFFBC5463, 0xFFF0B0A0}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFFA04A58, 0xFF6E2234, 0xFF45131F, 0xFF260A12}, 0xFF100307, 0xFFF3D9D6),
    JADE(R.style.Look_Jade, R.string.look_jade, Art.FIREFLY, 2,
            new int[]{0xFF0C1F19, 0xFF1B3F34, 0xFF336B5C, 0xFF7DB59C, 0xFFD8EBC8}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF5C967F, 0xFF356A59, 0xFF1F4338, 0xFF13291F}, 0xFF0A1712, 0xFFF0F6E0),
    VELVET(R.style.Look_Velvet, R.string.look_velvet, Art.AURORA, 5,
            new int[]{0xFF0D0925, 0xFF1E1545, 0xFF3A2257, 0xFF744A8C, 0xFFBE98CC}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF6E4A8C, 0xFF45306C, 0xFF2A1E4C, 0xFF180F30}, 0xFF0C081C, 0xFFE9DDF5),
    AMBER(R.style.Look_Amber, R.string.look_amber, Art.DAWN, 8,
            new int[]{0xFF2A160B, 0xFF5A3216, 0xFF9C5A22, 0xFFDB9A4C, 0xFFFFE0A6}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFFB87A38, 0xFF7E4A1E, 0xFF4E2C10, 0xFF2C180A}, 0xFF1B0E06, 0xFFFFF0C8),
    MIDNIGHT(R.style.Look_Midnight, R.string.look_midnight, Art.SAKURA, 3,
            new int[]{0xFF070A18, 0xFF14152C, 0xFF38294E, 0xFF86587F, 0xFFE3A9BF}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF7E5076, 0xFF503558, 0xFF2F2140, 0xFF191426}, 0xFF080911, 0xFFF8E9EC),
    KOI(R.style.Look_Koi, R.string.look_koi, Art.KOI, 11,
            new int[]{0xFF1F6E66, 0xFF1A605B, 0xFF15504F, 0xFF114244, 0xFF0E373C}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF2A7F70, 0xFF1D6459, 0xFF154C4B, 0xFF0E373C}, 0xFF08242A, 0xFFFFF1DC),
    LANTERN(R.style.Look_Lantern, R.string.look_lantern, Art.LANTERN, 12,
            new int[]{0xFF0B0D2A, 0xFF1B1644, 0xFF3D2460, 0xFF8A3F62, 0xFFE8935A}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF74406A, 0xFF4A2C5A, 0xFF2C1E48, 0xFF191434}, 0xFF0D0B22, 0xFFFFD58A),
    PLANET(R.style.Look_Planet, R.string.look_planet, Art.PLANET, 13,
            new int[]{0xFF170D38, 0xFF25134C, 0xFF38195C, 0xFF43205F, 0xFF331A52}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF6E3A7E, 0xFF4C2868, 0xFF341C54, 0xFF24143F}, 0xFF120A28, 0xFFFFE9D6),
    NEON(R.style.Look_Neon, R.string.look_neon, Art.NEON, 14,
            new int[]{0xFF0A0A24, 0xFF17133F, 0xFF3A1A62, 0xFF82307C, 0xFFE0608F}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF5A3380, 0xFF382363, 0xFF211846, 0xFF110E2C}, 0xFF080718, 0xFFFFD0E6),
    JELLY(R.style.Look_Jelly, R.string.look_jelly, Art.JELLY, 15,
            new int[]{0xFF1F66A4, 0xFF17508C, 0xFF113E74, 0xFF0C2D5A, 0xFF092147}, new float[]{0, .34f, .64f, .87f, 1},
            new int[]{0xFF2E66A8, 0xFF1E4A88, 0xFF143566, 0xFF0A2349}, 0xFF050F28, 0xFFFFD9F0);

    /** What a theme shows. Those from the pond on are drawn in World. */
    enum Art {TWINKLE, DAWN, FIREFLY, SAKURA, TIDE, AURORA, KOI, LANTERN, PLANET, NEON, JELLY}

    @StyleRes
    final int style;
    @StringRes
    final int title;
    /** What is drawn, and the number its hills and stars follow from. */
    final Art art;
    final int seed;
    final int[] sky;
    final float[] stops;
    /** The hills, from far to near. The nearest one is the ground the packs lie on. */
    final int[] hills;
    final int deep;
    final int light;

    Look(int style, int title, Art art, int seed, int[] sky, float[] stops, int[] hills, int deep, int light) {
        this.style = style;
        this.title = title;
        this.art = art;
        this.seed = seed;
        this.sky = sky;
        this.stops = stops;
        this.hills = hills;
        this.deep = deep;
        this.light = light;
    }

    /** Apart from the choice among the older themes, which is still there for the versions that have those. */
    private static final String CHOICE = "look_eight";

    boolean bright() {
        return this == DUNE;
    }

    static Look current(Context context) {
        String name = context.getSharedPreferences("app", Context.MODE_PRIVATE).getString(CHOICE, JADE.name());
        for (Look look : values()) {
            if (look.name().equals(name)) {
                return look;
            }
        }
        return JADE;
    }

    void use(Context context) {
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString(CHOICE, name()).apply();
    }

    /** A card's own gradient. Each goes on where the one above it stopped, so the colour runs down the list. */
    android.graphics.drawable.Drawable card(Context context, int position) {
        int[] flow = {sky[3], hills[0], sky[2], hills[1], hills[2], hills[1], sky[2], hills[0]};
        int row = Math.max(0, position);
        boolean bright = bright();
        int from = tone(flow[row % flow.length], bright ? 0xFFFFF4E2 : deep, bright ? .5f : .3f);
        int to = tone(flow[(row + 1) % flow.length], bright ? 0xFFFFF4E2 : deep, bright ? .34f : .4f);
        float dp = context.getResources().getDisplayMetrics().density;
        return new Glass.Rim(Glass.thin(from), Glass.thin(to), 26 * dp, dp, bright);
    }

    private static int tone(int color, int with, float part) {
        return androidx.core.graphics.ColorUtils.blendARGB(color, with, part) & 0xFFFFFF | 0xD8000000;
    }

    /** Fills big letters with the theme's own light. */
    static void shine(android.widget.TextView text) {
        float size = text.getTextSize();
        text.getPaint().setShader(new android.graphics.LinearGradient(0, size * .25f, size * .7f, size * 1.15f,
                color(text.getContext(), R.attr.ink), color(text.getContext(), R.attr.accent), android.graphics.Shader.TileMode.CLAMP));
    }

    static int color(Context context, @AttrRes int attribute) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attribute, value, true);
        return value.data;
    }
}
