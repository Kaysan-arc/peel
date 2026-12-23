package app.peel.stickers;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/** A list that melts into the background at its edges, padding included, instead of being cut off. */
public class BottomFadingRecyclerView extends RecyclerView {
    public BottomFadingRecyclerView(Context context) {
        this(context, null);
    }

    public BottomFadingRecyclerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        // Android only sets the edges themselves apart for this, not the whole list
        setVerticalFadingEdgeEnabled(true);
        setWillNotDraw(false); // without a glow at the ends, lists skip the step that fades them
        setFadingEdgeLength(Math.round(44 * getResources().getDisplayMetrics().density));
    }

    @Override
    protected float getTopFadingEdgeStrength() {
        return .28f * Math.min(1, computeVerticalScrollOffset() / (float) getVerticalFadingEdgeLength());
    }

    @Override
    protected boolean isPaddingOffsetRequired() {
        return true;
    }

    @Override
    protected int getTopPaddingOffset() {
        return -getPaddingTop();
    }

    @Override
    protected int getBottomPaddingOffset() {
        return getPaddingBottom();
    }
}
