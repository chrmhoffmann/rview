/*
 * Copyright (C) 2016 Jorge Ruesga
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.ruesga.rview.widget;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.ruesga.rview.R;
import com.ruesga.rview.gerrit.model.ChangeStatus;
import com.ruesga.rview.model.Stats;

import java.util.List;

/** A bar for the open, merged and abandoned changes. The biggest one takes the whole width */
public class MergedStatusChart extends View {

    private static final int BARS = 3;

    private final RectF mRect = new RectF();
    private final Paint mTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint mLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final int[] mColors = {Color.DKGRAY, Color.DKGRAY, Color.DKGRAY};
    private final String[] mLabels = new String[BARS];
    private final int[] mValues = new int[BARS];

    private float mHeightBarPadding;
    private final float mLabelPadding;
    private int mLabelColor = Color.WHITE;
    private int mOutsideLabelColor = Color.WHITE;

    private ValueAnimator mAnimator;
    private float mAnimationDelta = 0f;

    public MergedStatusChart(Context context) {
        this(context, null);
    }

    public MergedStatusChart(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MergedStatusChart(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        final Resources res = getResources();
        mHeightBarPadding = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 5, res.getDisplayMetrics());
        mTrackPaint.setColor(Color.TRANSPARENT);

        Resources.Theme theme = context.getTheme();
        TypedArray a = theme.obtainStyledAttributes(
                attrs, R.styleable.MergedStatusChart, defStyleAttr, 0);
        int n = a.getIndexCount();
        for (int i = 0; i < n; i++) {
            int attr = a.getIndex(i);
            if (attr == R.styleable.MergedStatusChart_heightBarPadding) {
                mHeightBarPadding = a.getDimension(attr, mHeightBarPadding);
            } else if (attr == R.styleable.MergedStatusChart_openColor) {
                mColors[0] = a.getColor(attr, mColors[0]);
            } else if (attr == R.styleable.MergedStatusChart_mergedColor) {
                mColors[1] = a.getColor(attr, mColors[1]);
            } else if (attr == R.styleable.MergedStatusChart_abandonedColor) {
                mColors[2] = a.getColor(attr, mColors[2]);
            } else if (attr == R.styleable.MergedStatusChart_trackColor) {
                mTrackPaint.setColor(a.getColor(attr, Color.TRANSPARENT));
            } else if (attr == R.styleable.MergedStatusChart_statusLabelTextColor) {
                mLabelColor = a.getColor(attr, mLabelColor);
            } else if (attr == R.styleable.MergedStatusChart_statusOutsideLabelTextColor) {
                mOutsideLabelColor = a.getColor(attr, mOutsideLabelColor);
            }
        }
        a.recycle();

        mLabelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        mLabelPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 14f, res.getDisplayMetrics()));
        mLabelPadding = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 14f, res.getDisplayMetrics());
        updateLabels();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        if (mAnimator != null && mAnimator.isRunning()) {
            mAnimator.cancel();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        final float left = getPaddingLeft();
        final float width = getWidth() - left - getPaddingRight();
        final float height = (getHeight() - getPaddingTop() - getPaddingBottom()
                - mHeightBarPadding * (BARS - 1)) / BARS;
        final float textCenter = (mLabelPaint.ascent() + mLabelPaint.descent()) / 2f;
        final int max = Math.max(1, Math.max(mValues[0], Math.max(mValues[1], mValues[2])));
        for (int i = 0; i < BARS; i++) {
            final float top = getPaddingTop() + (height + mHeightBarPadding) * i;
            mRect.set(left, top, left + width, top + height);
            canvas.drawRoundRect(mRect, height / 2f, height / 2f, mTrackPaint);

            // A bar is at least a circle, except if it doesn't have changes
            float barWidth = 0f;
            if (mValues[i] > 0) {
                barWidth = Math.max(height, width * mValues[i] / max * mAnimationDelta);
                mRect.right = left + barWidth;
                mBarPaint.setColor(mColors[i]);
                canvas.drawRoundRect(mRect, height / 2f, height / 2f, mBarPaint);
            }

            // The label goes after the bar if it doesn't fit inside
            final boolean fits = mLabelPaint.measureText(mLabels[i])
                    + mLabelPadding * 2 <= width * mValues[i] / max;
            mLabelPaint.setColor(fits ? mLabelColor : mOutsideLabelColor);
            canvas.drawText(mLabels[i], left + mLabelPadding + (fits ? 0 : barWidth),
                    top + height / 2f - textCenter, mLabelPaint);
        }
    }

    public void update(List<Stats> stats) {
        mValues[0] = mValues[1] = mValues[2] = 0;
        for (Stats s : stats) {
            if (s.mStatus.equals(ChangeStatus.NEW)) {
                mValues[0]++;
            } else if (s.mStatus.equals(ChangeStatus.MERGED)) {
                mValues[1]++;
            } else if (s.mStatus.equals(ChangeStatus.ABANDONED)) {
                mValues[2]++;
            }
        }
        updateLabels();

        // Animate the chart
        if (mAnimator != null && mAnimator.isRunning()) {
            mAnimator.cancel();
        }
        mAnimationDelta = 0f;
        mAnimator = ValueAnimator.ofFloat(0f, 1f);
        mAnimator.setInterpolator(new DecelerateInterpolator());
        mAnimator.setDuration(500L);
        mAnimator.addUpdateListener(animation -> {
            mAnimationDelta = (float) animation.getAnimatedValue();
            postInvalidateOnAnimation();
        });
        mAnimator.start();
    }

    private void updateLabels() {
        final int[] names = {R.string.menu_open, R.string.menu_merged, R.string.menu_abandoned};
        for (int i = 0; i < BARS; i++) {
            mLabels[i] = getResources().getString(R.string.stats_page_stats_status,
                    getResources().getString(names[i]), mValues[i]);
        }
        setContentDescription(TextUtils.join(", ", mLabels));
    }
}
