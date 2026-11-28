package com.cartuner.audio;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Guitar-tuner style meter: a needle that points left when the detected
 * frequency is below target, center when in tune, right when above.
 */
public class TunerMeterView extends View {

    private static final float IN_TUNE_CENTS = 5f;   // dead-center "in tune" zone
    private static final float MAX_CENTS = 50f;       // full needle deflection

    private float displayedCents = 0f;
    private ValueAnimator animator;

    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TunerMeterView(Context context, AttributeSet attrs) {
        super(context, attrs);
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeWidth(8f);
        arcPaint.setColor(Color.DKGRAY);

        needlePaint.setStyle(Paint.Style.STROKE);
        needlePaint.setStrokeWidth(10f);
        needlePaint.setStrokeCap(Paint.Cap.ROUND);

        tickPaint.setColor(Color.LTGRAY);
        tickPaint.setStrokeWidth(4f);

        centerPaint.setColor(Color.WHITE);
        centerPaint.setStyle(Paint.Style.FILL);
    }

    /** cents: signed deviation from target (negative = flat/low, positive = sharp/high). */
    public void setCentsOffset(float cents, boolean hasSignal) {
        float clamped = Math.max(-MAX_CENTS, Math.min(MAX_CENTS, cents));
        float target = hasSignal ? clamped : 0f;

        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(displayedCents, target);
        animator.setDuration(120);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            displayedCents = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        float cx = w / 2f;
        float cy = h * 0.85f;
        float radius = Math.min(w, h) * 0.75f;

        // Background arc from -90deg to +90deg (left to right)
        android.graphics.RectF arcRect = new android.graphics.RectF(cx - radius, cy - radius, cx + radius, cy + radius);
        canvas.drawArc(arcRect, 180, 180, false, arcPaint);

        // Tick marks every 10 cents
        for (int c = -50; c <= 50; c += 10) {
            double angleDeg = 180 + (c + 50) / 100.0 * 180.0; // map -50..50 -> 180..360
            double rad = Math.toRadians(angleDeg);
            float x1 = (float) (cx + Math.cos(rad) * radius);
            float y1 = (float) (cy + Math.sin(rad) * radius);
            float x2 = (float) (cx + Math.cos(rad) * (radius - 24));
            float y2 = (float) (cy + Math.sin(rad) * (radius - 24));
            canvas.drawLine(x1, y1, x2, y2, tickPaint);
        }

        // Needle
        boolean inTune = Math.abs(displayedCents) <= IN_TUNE_CENTS;
        needlePaint.setColor(inTune ? Color.parseColor("#4CD964") : Color.parseColor("#FF3B30"));
        double needleAngleDeg = 180 + (displayedCents + 50) / 100.0 * 180.0;
        double rad = Math.toRadians(needleAngleDeg);
        float nx = (float) (cx + Math.cos(rad) * (radius - 20));
        float ny = (float) (cy + Math.sin(rad) * (radius - 20));
        canvas.drawLine(cx, cy, nx, ny, needlePaint);

        canvas.drawCircle(cx, cy, 14f, centerPaint);
    }
}
