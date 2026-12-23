package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.Serializable;
import java.util.ArrayList;

/** What the person changed on one clip. The preview and the finished sticker are both drawn from here. */
final class Edit implements Serializable {
    static final int MAX_MS = 9500;
    static final int PREVIEW_SIZE = 480;

    /** Words or emoji on top of the sticker. Positions and sizes are parts of the sticker's width. */
    static final class Label implements Serializable {
        String text = "";
        int color = Color.WHITE;
        float x = 0.5f;
        float y = 0.82f;
        float size = 0.12f;
        float angle;

        private StaticLayout layout(int side, boolean outline) {
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(size * side);
            paint.setColor(outline ? (color == Color.BLACK ? Color.WHITE : Color.BLACK) : color);
            if (outline) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(size * side * 0.16f);
            }
            int widest = (int) Math.ceil(Layout.getDesiredWidth(text, paint));
            int width = Math.max(1, Math.min(widest, Math.round(side * 0.96f)));
            return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
        }

        void draw(Canvas canvas, int side) {
            StaticLayout edge = layout(side, true);
            canvas.save();
            canvas.translate(x * side, y * side);
            canvas.rotate(angle);
            canvas.translate(-edge.getWidth() / 2f, -edge.getHeight() / 2f);
            edge.draw(canvas);
            layout(side, false).draw(canvas);
            canvas.restore();
        }

        /** Whether a point, given as parts of the sticker, is on this label. */
        boolean contains(float px, float py, int side) {
            StaticLayout box = layout(side, false);
            double turn = Math.toRadians(-angle);
            double dx = (px - x) * side;
            double dy = (py - y) * side;
            double rx = dx * Math.cos(turn) - dy * Math.sin(turn);
            double ry = dx * Math.sin(turn) + dy * Math.cos(turn);
            float slack = side * 0.04f;
            return Math.abs(rx) <= box.getWidth() / 2f + slack && Math.abs(ry) <= box.getHeight() / 2f + slack;
        }
    }

    // The part to keep, as parts of the turned picture.
    float left;
    float top;
    float right = 1;
    float bottom = 1;
    int rotation;
    boolean flipped;
    int startMs;
    int endMs; // 0 means as long as allowed
    boolean muted;
    boolean leftOut;
    final ArrayList<Label> labels = new ArrayList<>();
    transient boolean raw;

    /** Reads frames small and unchanged, for the edit screen to draw on. */
    static Edit forPreview(int startMs, int endMs) {
        Edit edit = new Edit();
        edit.raw = true;
        edit.startMs = startMs;
        edit.endMs = endMs;
        return edit;
    }

    int lengthMs() {
        return endMs > startMs ? Math.min(MAX_MS, endMs - startMs) : MAX_MS;
    }

    boolean changesPicture() {
        return left > 0 || top > 0 || right < 1 || bottom < 1 || rotation != 0 || flipped || startMs > 0 || endMs > 0 || !labels.isEmpty();
    }

    boolean changesAnything() {
        return changesPicture() || muted || leftOut;
    }

    void setCrop(RectF crop) {
        left = crop.left;
        top = crop.top;
        right = crop.right;
        bottom = crop.bottom;
    }

    RectF crop() {
        return new RectF(left, top, right, bottom);
    }

    void turn() {
        rotation = (rotation + (flipped ? 270 : 90)) % 360;
        setCrop(new RectF(1 - bottom, left, 1 - top, right));
    }

    void flip() {
        flipped = !flipped;
        setCrop(new RectF(1 - right, top, 1 - left, bottom));
    }

    boolean sideways() {
        return rotation % 180 != 0;
    }

    /** Moves the picture's pixels to where they are after turning and flipping, starting at 0,0. */
    Matrix orientation(int width, int height) {
        Matrix matrix = new Matrix();
        matrix.postRotate(rotation);
        if (flipped) {
            matrix.postScale(-1, 1);
        }
        RectF box = new RectF(0, 0, width, height);
        matrix.mapRect(box);
        matrix.postTranslate(-box.left, -box.top);
        return matrix;
    }

    void draw(Canvas canvas, Bitmap source, int side) {
        float w = sideways() ? source.getHeight() : source.getWidth();
        float h = sideways() ? source.getWidth() : source.getHeight();
        float cropW = Math.max(1, (right - left) * w);
        float cropH = Math.max(1, (bottom - top) * h);
        float scale = side / Math.max(cropW, cropH);
        float x = (side - cropW * scale) / 2;
        float y = (side - cropH * scale) / 2;
        canvas.save();
        canvas.clipRect(x, y, x + cropW * scale, y + cropH * scale);
        canvas.translate(x - left * w * scale, y - top * h * scale);
        canvas.scale(scale, scale);
        canvas.concat(orientation(source.getWidth(), source.getHeight()));
        canvas.drawBitmap(source, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
        canvas.restore();
        for (Label label : labels) {
            label.draw(canvas, side);
        }
    }

    Bitmap render(Bitmap source) {
        if (raw) {
            float scale = Math.min(1, (float) PREVIEW_SIZE / Math.max(source.getWidth(), source.getHeight()));
            int w = Math.max(1, Math.round(source.getWidth() * scale));
            int h = Math.max(1, Math.round(source.getHeight() * scale));
            Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            new Canvas(small).drawBitmap(source, null, new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
            return small;
        }
        Bitmap out = Bitmap.createBitmap(WebpWriter.SIZE, WebpWriter.SIZE, Bitmap.Config.ARGB_8888);
        draw(new Canvas(out), source, WebpWriter.SIZE);
        return out;
    }

    /** Finds the picture inside plain dark bars, looking at several frames. Words in the bars are kept. */
    RectF withoutBars(java.util.List<WebpWriter.Frame> frames) {
        RectF full = new RectF(0, 0, 1, 1);
        float[] rows = null;
        float[] columns = null;
        int step = Math.max(1, frames.size() / 8);
        for (int f = 0; f < frames.size(); f += step) {
            Bitmap frame = frames.get(f).bitmap;
            Bitmap seen = Bitmap.createBitmap(frame, 0, 0, frame.getWidth(), frame.getHeight(), orientation(frame.getWidth(), frame.getHeight()), true);
            int w = seen.getWidth();
            int h = seen.getHeight();
            int[] pixels = new int[w * h];
            seen.getPixels(pixels, 0, w, 0, 0, w, h);
            rows = rows == null ? new float[h] : rows;
            columns = columns == null ? new float[w] : columns;
            int[] inRow = new int[h];
            int[] inColumn = new int[w];
            for (int i = 0; i < pixels.length; i++) {
                int c = pixels[i];
                int light = (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10;
                if (Color.alpha(c) > 40 && light > 40) {
                    inRow[i / w]++;
                    inColumn[i % w]++;
                }
            }
            for (int i = 0; i < h; i++) {
                rows[i] = Math.max(rows[i], (float) inRow[i] / w);
            }
            for (int i = 0; i < w; i++) {
                columns[i] = Math.max(columns[i], (float) inColumn[i] / h);
            }
        }
        if (rows == null) {
            return full;
        }
        float[] vertical = ends(rows);
        float[] horizontal = ends(columns);
        RectF found = new RectF(horizontal[0], vertical[0], horizontal[1], vertical[1]);
        return found.width() < 0.1f || found.height() < 0.1f ? full : found;
    }

    private static float[] ends(float[] line) {
        int first = 0;
        int last = line.length - 1;
        while (first < last && line[first] < 0.05f) {
            first++;
        }
        while (last > first && line[last] < 0.05f) {
            last--;
        }
        // A picture's edge is sharp, but words need a little room.
        float a = first == 0 ? 0 : (float) first / line.length + (solid(line, first, 1) ? 0.004f : -0.02f);
        float b = last == line.length - 1 ? 1 : (float) (last + 1) / line.length + (solid(line, last, -1) ? -0.004f : 0.02f);
        return new float[]{Math.max(0, a), Math.min(1, b)};
    }

    private static boolean solid(float[] line, int at, int direction) {
        for (int i = 0; i < 4; i++) {
            int k = at + i * direction;
            if (k < 0 || k >= line.length || line[k] > 0.6f) {
                return true;
            }
        }
        return false;
    }
}
