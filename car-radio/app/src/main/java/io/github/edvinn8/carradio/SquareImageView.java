package io.github.edvinn8.carradio;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/**
 * An ImageView that is as wide as it is tall (up to a maximum), so the station logo grows and
 * shrinks with the space the screen has, whatever the head unit's resolution.
 */
public class SquareImageView extends ImageView {
    private final int maxSize;

    public SquareImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        maxSize = (int) (220 * context.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int size = Math.min(getMeasuredHeight(), maxSize);
        setMeasuredDimension(size, size);
    }
}
