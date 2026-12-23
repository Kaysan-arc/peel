package app.peel.stickers;

import android.animation.ArgbEvaluator;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.facebook.drawee.view.SimpleDraweeView;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/** Walk through the themes, each shown alive with your own packs in it. */
public class LookActivity extends BaseActivity {
    static final String EXTRA_PACKS = "packs";
    private static final float SMALL = .74f;
    private ArrayList<StickerPack> packs;
    private ViewPager2 pager;
    private SkyView behind;
    private TextView name;
    private LinearLayout orbs;
    private final ArrayList<View> balls = new ArrayList<>();
    private MaterialButton use;
    private Glass glass;

    @Override
    protected void onDestroy() {
        super.onDestroy();
        SkyView.forget();
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        packs = getIntent().getParcelableArrayListExtra(EXTRA_PACKS);
        setContentView(R.layout.activity_look);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("");
        }
        sky.setHorizon(1);
        behind = new SkyView(this);
        behind.setHorizon(1);
        behind.setAlpha(0);
        ((ViewGroup) getWindow().getDecorView()).addView(behind, 1, new ViewGroup.LayoutParams(-1, -1));
        sky.post(sky::prepareOthers);
        name = findViewById(R.id.look_name);
        orbs = findViewById(R.id.look_orbs);
        use = findViewById(R.id.use_look);
        glass = Glass.put(use, Glass.Kind.CLEAR, 29, 0, 0, true, sky, behind);
        pager = findViewById(R.id.looks);
        pager.setAdapter(new Pages());
        pager.setOffscreenPageLimit(1);
        pager.post(() -> pager.setOffscreenPageLimit(2));
        RecyclerView inside = (RecyclerView) pager.getChildAt(0);
        inside.setPadding(dp(62), 0, dp(62), 0);
        inside.setClipToPadding(false);
        inside.setOverScrollMode(View.OVER_SCROLL_NEVER);
        pager.setPageTransformer((page, position) -> {
            float away = Math.min(1, Math.abs(position));
            page.setScaleX(1 - .11f * away);
            page.setScaleY(1 - .11f * away);
            page.setRotation(position * 2.4f);
            page.setAlpha(1 - .35f * away);
        });
        LinearLayout row = null;
        for (Look look : Look.values()) {
            if (look.ordinal() % 7 == 0) {
                row = new LinearLayout(this);
                orbs.addView(row, -2, dp(46));
            }
            FrameLayout touch = new FrameLayout(this);
            View orb = new View(this);
            GradientDrawable ball = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{look.sky[1], look.sky[3], look.sky[4]});
            ball.setShape(GradientDrawable.OVAL);
            ball.setStroke(dp(2), 0x66FFFFFF);
            orb.setBackground(ball);
            touch.addView(orb, new FrameLayout.LayoutParams(dp(26), dp(26), android.view.Gravity.CENTER));
            touch.setContentDescription(getString(look.title));
            touch.setOnClickListener(v -> pager.setCurrentItem(look.ordinal()));
            row.addView(touch, dp(46), dp(46));
            balls.add(orb);
        }
        int now = Look.current(this).ordinal();
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            private final ArgbEvaluator blend = new ArgbEvaluator();
            private final androidx.appcompat.graphics.drawable.DrawerArrowDrawable arrow = new androidx.appcompat.graphics.drawable.DrawerArrowDrawable(LookActivity.this);

            @Override
            public void onPageScrolled(int position, float part, int pixels) {
                Look from = Look.values()[position], to = Look.values()[Math.min(position + 1, Look.values().length - 1)];
                paint(from, to, part);
                arrow.setProgress(1);
                name.setText(part < .5f ? from.title : to.title);
                name.setAlpha(Math.abs(part - .5f) * 2);
                for (int i = 0; i < balls.size(); i++) {
                    float near = Math.max(0, 1 - Math.abs(i - position - part));
                    View orb = balls.get(i);
                    orb.setScaleX(1 + .42f * near);
                    orb.setScaleY(1 + .42f * near);
                }
            }

            private void paint(Look from, Look to, float part) {
                if (sky.getTag() != from) {
                    sky.setTag(from);
                    sky.setLook(from);
                }
                if (behind.getTag() != to) {
                    behind.setTag(to);
                    behind.setLook(to);
                }
                behind.setAlpha(part);
                behind.setVisibility(part == 0 ? View.INVISIBLE : View.VISIBLE);
                ContextThemeWrapper a = themed(from), b = themed(to);
                name.setTextColor((int) blend.evaluate(part, Look.color(a, R.attr.ink), Look.color(b, R.attr.ink)));
                glass.tint(Glass.see((int) blend.evaluate(part, Look.color(a, R.attr.accent), Look.color(b, R.attr.accent)), .3f),
                        Glass.see((int) blend.evaluate(part, Look.color(a, R.attr.accentEnd), Look.color(b, R.attr.accentEnd)), .34f));
                if (getSupportActionBar() != null) {
                    arrow.setColor((int) blend.evaluate(part, Look.color(a, R.attr.accent), Look.color(b, R.attr.accent)));
                    getSupportActionBar().setHomeAsUpIndicator(arrow);
                }
                use.setIconTint(ColorStateList.valueOf((int) blend.evaluate(part, Look.color(a, R.attr.ink), Look.color(b, R.attr.ink))));
            }
        });
        pager.setCurrentItem(now, false);
        use.setOnClickListener(v -> {
            Look.values()[pager.getCurrentItem()].use(this);
            startActivity(new Intent(this, EntryActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });
    }

    private int dp(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private final ContextThemeWrapper[] dressed = new ContextThemeWrapper[Look.values().length];

    private ContextThemeWrapper themed(Look look) {
        if (dressed[look.ordinal()] == null) {
            ContextThemeWrapper context = new ContextThemeWrapper(this, R.style.AppTheme);
            context.getTheme().applyStyle(look.style, true);
            dressed[look.ordinal()] = context;
        }
        return dressed[look.ordinal()];
    }

    private final class Pages extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemCount() {
            return Look.values().length;
        }

        @Override
        public int getItemViewType(int position) {
            return position;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Look look = Look.values()[type];
            ContextThemeWrapper context = themed(look);
            FrameLayout page = new FrameLayout(context);
            page.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
            FrameLayout phone = new FrameLayout(context);
            FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-1, -1);
            place.setMargins(dp(8), dp(4), dp(8), dp(18));
            page.addView(phone, place);
            StickerPackListAdapter.round(phone, 36);
            SkyView world = new SkyView(context);
            world.setLook(look);
            world.setHorizon(.36f);
            phone.addView(world, new FrameLayout.LayoutParams(-1, -1));
            TextView title = new TextView(context, null, 0, R.style.Hero);
            title.setText(R.string.app_name);
            title.setTextSize(36);
            Look.shine(title);
            FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(-2, -2);
            corner.setMargins(dp(22), dp(26), 0, 0);
            phone.addView(title, corner);
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPivotX(0);
            list.setPivotY(0);
            list.setScaleX(SMALL);
            list.setScaleY(SMALL);
            int width = getResources().getDisplayMetrics().widthPixels - 2 * dp(62) - 2 * dp(8) - 2 * dp(14);
            FrameLayout.LayoutParams below = new FrameLayout.LayoutParams(Math.round(width / SMALL), dp(1000));
            below.leftMargin = dp(14);
            below.topMargin = dp(150);
            phone.addView(list, below);
            if (packs != null) {
                for (StickerPack pack : packs) {
                    list.addView(card(type, context, list, pack));
                }
            }
            phone.setForeground(frame(context));
            page.setOnClickListener(v -> pager.setCurrentItem(type));
            return new RecyclerView.ViewHolder(page) {
            };
        }

        private GradientDrawable frame(ContextThemeWrapper context) {
            GradientDrawable frame = new GradientDrawable();
            frame.setCornerRadius(dp(36));
            frame.setStroke(dp(2), Look.color(context, R.attr.cardLine));
            return frame;
        }

        private View card(int look, ContextThemeWrapper context, ViewGroup list, StickerPack pack) {
            LayoutInflater inflater = LayoutInflater.from(context);
            View card = inflater.inflate(R.layout.sticker_packs_list_item, list, false);
            card.setClickable(false);
            card.setBackground(Look.values()[look].card(context, list.getChildCount()));
            ((TextView) card.findViewById(R.id.sticker_pack_title)).setText(pack.name);
            ((TextView) card.findViewById(R.id.sticker_pack_filesize)).setText(pack.getStickers().size() + "/" + PackStore.MAX);
            ((ProgressBar) card.findViewById(R.id.pack_meter)).setProgress(pack.getStickers().size());
            LinearLayout row = card.findViewById(R.id.sticker_packs_list_item_image_list);
            for (int i = 0; i < Math.min(4, pack.getStickers().size()); i++) {
                View item = inflater.inflate(R.layout.sticker_packs_list_image_item, row, false);
                SimpleDraweeView picture = item.findViewById(R.id.sticker_pack_list_item_image);
                StickerPackListAdapter.round(picture, 14);
                Thumbnail.show(picture, StickerPackLoader.getStickerAssetUri(pack.identifier, pack.getStickers().get(i).imageFileName), 160);
                row.addView(item);
            }
            android.widget.ImageView add = card.findViewById(R.id.add_button_on_list);
            add.setImageResource(pack.getIsWhitelisted() ? R.drawable.ic_done : R.drawable.ic_to_whatsapp);
            add.setBackground(pack.getIsWhitelisted() ? null : Glass.orb(context));
            return card;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        }
    }
}
