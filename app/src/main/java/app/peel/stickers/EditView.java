package app.peel.stickers;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.Nullable;

import java.util.List;

/** Plays the clip as it will look, and lets fingers move the labels or the crop frame. */
public class EditView extends View {
    interface OnLabelTap {
        void tapped(Edit.Label label);
    }

    private static final int LEFT = 1, TOP = 2, RIGHT = 4, BOTTOM = 8;
    private final Paint surface = new Paint();
    private final Paint shade = new Paint();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final float dp;
    private final RectF picture = new RectF();
    private Edit edit = new Edit();
    @Nullable
    private List<WebpWriter.Frame> frames;
    private int frame;
    private boolean cropping;
    private int side;
    private float originX;
    private float originY;
    private int grabbed;
    @Nullable
    private Edit.Label held;
    private boolean moved;
    private boolean pinched;
    private float downX, downY, lastX, lastY, lastSpan, lastAngle;
    OnLabelTap onLabelTap = label -> { };
    Runnable onLoop = () -> { };

    private final Runnable next = new Runnable() {
        @Override
        public void run() {
            if (frames == null || frames.size() < 2) {
                return;
            }
            frame = (frame + 1) % frames.size();
            if (frame == 0) {
                onLoop.run();
            }
            invalidate();
            postDelayed(this, frames.get(frame).durationMs);
        }
    };

    public EditView(Context context, @Nullable AttributeSet attributes) {
        super(context, attributes);
        dp = getResources().getDisplayMetrics().density;
        int sage = Look.color(context, R.attr.accent);
        surface.setColor(Look.color(context, R.attr.sheet));
        shade.setColor(Look.color(context, R.attr.ground) & 0xFFFFFF | 0xB0000000);
        line.setColor(sage);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * dp);
        corner.setColor(sage);
        filter.setAntiAlias(true);
    }

    void show(Edit edit, @Nullable List<WebpWriter.Frame> frames) {
        this.edit = edit;
        this.frames = frames;
        frame = 0;
        held = null;
        play();
        invalidate();
    }

    void play() {
        pause();
        if (frames != null && frames.size() > 1) {
            postDelayed(next, frames.get(frame).durationMs);
        }
    }

    void pause() {
        removeCallbacks(next);
    }

    void setCropping(boolean cropping) {
        this.cropping = cropping;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        pause();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        side = Math.min(getWidth(), getHeight());
        originX = (getWidth() - side) / 2f;
        originY = (getHeight() - side) / 2f;
        canvas.save();
        canvas.translate(originX, originY);
        if (!cropping) {
            canvas.drawRoundRect(0, 0, side, side, 12 * dp, 12 * dp, surface);
        }
        if (frames != null && !frames.isEmpty()) {
            Bitmap now = frames.get(frame).bitmap;
            if (cropping) {
                drawCropping(canvas, now);
            } else {
                edit.draw(canvas, now, side);
            }
            if (edit.leftOut) {
                canvas.drawRect(0, 0, side, side, shade);
            }
        }
        canvas.restore();
    }

    private void drawCropping(Canvas canvas, Bitmap now) {
        float w = edit.sideways() ? now.getHeight() : now.getWidth();
        float h = edit.sideways() ? now.getWidth() : now.getHeight();
        float margin = 12 * dp;
        float scale = (side - 2 * margin) / Math.max(w, h);
        picture.set(0, 0, w * scale, h * scale);
        picture.offset((side - picture.width()) / 2, (side - picture.height()) / 2);
        canvas.save();
        canvas.translate(picture.left, picture.top);
        canvas.scale(scale, scale);
        canvas.concat(edit.orientation(now.getWidth(), now.getHeight()));
        canvas.drawBitmap(now, 0, 0, filter);
        canvas.restore();
        RectF kept = keptArea();
        canvas.drawRect(picture.left, picture.top, picture.right, kept.top, shade);
        canvas.drawRect(picture.left, kept.bottom, picture.right, picture.bottom, shade);
        canvas.drawRect(picture.left, kept.top, kept.left, kept.bottom, shade);
        canvas.drawRect(kept.right, kept.top, picture.right, kept.bottom, shade);
        canvas.drawRect(kept, line);
        for (float x : new float[]{kept.left, kept.right}) {
            for (float y : new float[]{kept.top, kept.bottom}) {
                canvas.drawCircle(x, y, 7 * dp, corner);
            }
        }
    }

    private RectF keptArea() {
        return new RectF(picture.left + edit.left * picture.width(), picture.top + edit.top * picture.height(),
                picture.left + edit.right * picture.width(), picture.top + edit.bottom * picture.height());
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (frames == null || side == 0) {
            return true;
        }
        if (cropping) {
            crop(event);
        } else {
            moveLabel(event);
        }
        invalidate();
        return true;
    }

    private void crop(MotionEvent event) {
        float x = event.getX() - originX;
        float y = event.getY() - originY;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            RectF kept = keptArea();
            float reach = 26 * dp;
            grabbed = 0;
            if (y > kept.top - reach && y < kept.bottom + reach) {
                grabbed |= Math.abs(x - kept.left) < reach ? LEFT : Math.abs(x - kept.right) < reach ? RIGHT : 0;
            }
            if (x > kept.left - reach && x < kept.right + reach) {
                grabbed |= Math.abs(y - kept.top) < reach ? TOP : Math.abs(y - kept.bottom) < reach ? BOTTOM : 0;
            }
            if (grabbed == 0 && kept.contains(x, y)) {
                grabbed = LEFT | TOP | RIGHT | BOTTOM;
            }
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && grabbed != 0) {
            float dx = (x - lastX) / picture.width();
            float dy = (y - lastY) / picture.height();
            if (grabbed == (LEFT | TOP | RIGHT | BOTTOM)) {
                dx = Math.max(-edit.left, Math.min(1 - edit.right, dx));
                dy = Math.max(-edit.top, Math.min(1 - edit.bottom, dy));
            }
            float least = 0.1f;
            boolean whole = grabbed == (LEFT | TOP | RIGHT | BOTTOM);
            if ((grabbed & LEFT) != 0) {
                edit.left = whole ? edit.left + dx : Math.max(0, Math.min(edit.right - least, edit.left + dx));
            }
            if ((grabbed & RIGHT) != 0) {
                edit.right = whole ? edit.right + dx : Math.min(1, Math.max(edit.left + least, edit.right + dx));
            }
            if ((grabbed & TOP) != 0) {
                edit.top = whole ? edit.top + dy : Math.max(0, Math.min(edit.bottom - least, edit.top + dy));
            }
            if ((grabbed & BOTTOM) != 0) {
                edit.bottom = whole ? edit.bottom + dy : Math.min(1, Math.max(edit.top + least, edit.bottom + dy));
            }
        }
        lastX = x;
        lastY = y;
    }

    private void moveLabel(MotionEvent event) {
        float x = event.getX() - originX;
        float y = event.getY() - originY;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = null;
                for (Edit.Label label : edit.labels) {
                    if (label.contains(x / side, y / side, side)) {
                        held = label; // the last one is on top
                    }
                }
                moved = false;
                pinched = false;
                downX = x;
                downY = y;
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (held == null && edit.labels.size() == 1) {
                    held = edit.labels.get(0);
                }
                pinched = true;
                measurePinch(event);
                break;
            case MotionEvent.ACTION_MOVE:
                if (held == null) {
                    break;
                }
                if (event.getPointerCount() > 1) {
                    float span = lastSpan;
                    float angle = lastAngle;
                    measurePinch(event);
                    held.size = Math.max(0.04f, Math.min(0.9f, held.size * lastSpan / Math.max(1, span)));
                    held.angle += lastAngle - angle;
                } else if (!pinched) {
                    if (!moved && Math.hypot(x - downX, y - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        moved = true;
                    }
                    if (moved) {
                        held.x = Math.max(0, Math.min(1, held.x + (x - lastX) / side));
                        held.y = Math.max(0, Math.min(1, held.y + (y - lastY) / side));
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
                if (held != null && !moved && !pinched) {
                    performClick();
                    onLabelTap.tapped(held);
                }
                break;
            default:
                break;
        }
        lastX = x;
        lastY = y;
    }

    private void measurePinch(MotionEvent event) {
        float dx = event.getX(1) - event.getX(0);
        float dy = event.getY(1) - event.getY(0);
        lastSpan = (float) Math.hypot(dx, dy);
        lastAngle = (float) Math.toDegrees(Math.atan2(dy, dx));
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
