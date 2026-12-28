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
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.google.android.material.color.MaterialColors;
import com.ruesga.rview.R;
import com.ruesga.rview.model.Stats;
import com.ruesga.rview.tasks.BackgroundTask;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.TreeMap;

import androidx.core.graphics.ColorUtils;


public class ActivityStatsChart extends View {

    private static class AggregateStatsTask extends BackgroundTask<Map<Long, Integer>> {
        private final List<Stats> mStats;
        private final WeakReference<ActivityStatsChart> mView;

        private final int mDays;

        AggregateStatsTask(ActivityStatsChart view, List<Stats> stats, int days) {
            mView = new WeakReference<>(view);
            mStats = stats;
            mDays = days;
        }

        @Override
        protected Map<Long, Integer> doInBackground() {
            return aggregateStats(mStats);
        }

        @Override
        protected void onPostExecute(Map<Long, Integer> aggregatedStats) {
            if (aggregatedStats != null) {
                updateView(aggregatedStats);
            }
            // Refresh the view
            final ActivityStatsChart view = mView.get();
            if (view != null) {
                view.animateChart();
            }
        }

        @SuppressLint("UseSparseArrays")
        private Map<Long, Integer> aggregateStats(List<Stats> stats) {
            Map<Long, Integer> aggregatedStats = new TreeMap<>();
            Calendar e = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            truncateCalendar(e);
            Calendar s = (Calendar) e.clone();
            s.add(Calendar.DAY_OF_YEAR, (mDays - 1) * -1);

            while (s.compareTo(e) <= 0) {
                aggregatedStats.put(s.getTimeInMillis(), 0);
                s.add(Calendar.DAY_OF_YEAR, 1);
            }

            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            for (Stats stat : stats) {
                c.setTimeInMillis(stat.mDate.getTime());
                truncateCalendar(c);

                // If the event is not in our map just ignore it
                long timestamp = c.getTimeInMillis();
                if (aggregatedStats.containsKey(timestamp)) {
                    aggregatedStats.put(timestamp, aggregatedStats.get(timestamp) + 1);
                }
            }

            return aggregatedStats;
        }

        private void truncateCalendar(Calendar c) {
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
        }

        private void updateView(Map<Long, Integer> aggregatedStats) {
            int[] data = new int[aggregatedStats.size()];
            long[] dates = new long[data.length];
            int peak = 0;
            int i = 0;
            for (Map.Entry<Long, Integer> entry : aggregatedStats.entrySet()) {
                dates[i] = entry.getKey();
                data[i] = entry.getValue();
                if (data[i] > data[peak]) {
                    peak = i;
                }
                i++;
            }

            // Swap the data
            final ActivityStatsChart view = mView.get();
            if (view != null) {
                view.mData = data;
                view.mDates = dates;
                view.mPeak = peak;
                view.computeDrawObjects();
            }
        }
    }


    private static final int Y_INTERVALS = 4;
    private static final int X_LABELS = 4;

    private int[] mData = new int[0];
    private long[] mDates = new long[0];
    private int mPeak;
    // The changes between two grid lines. It's an integer because the changes can't be divided
    private int mYStep = 1;

    // The area of the lines, without the labels
    private final RectF mViewArea = new RectF();
    private final RectF mPeakRect = new RectF();

    private final Path mLinePath = new Path();
    private final Path mAreaPath = new Path();

    private final Paint mLinePaint;
    private final Paint mAreaPaint;
    private final Paint mGridLinesPaint;
    private final Paint mPeakPaint;
    private final TextPaint mTicksPaint;
    private final TextPaint mPeakTextPaint;

    private final SimpleDateFormat mDateFormatter;

    private ValueAnimator mAnimator;
    private float mAnimationDelta = 0f;

    private AggregateStatsTask mTask;

    public ActivityStatsChart(Context context) {
        this(context, null);
    }

    public ActivityStatsChart(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ActivityStatsChart(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        int color = Color.DKGRAY;
        int textColor = Color.WHITE;

        Resources.Theme theme = context.getTheme();
        TypedArray a = theme.obtainStyledAttributes(
                attrs, R.styleable.ActivityStatsChart, defStyleAttr, 0);
        int n = a.getIndexCount();
        for (int i = 0; i < n; i++) {
            int attr = a.getIndex(i);
            if (attr == R.styleable.ActivityStatsChart_charLineColor) {
                color = a.getColor(attr, color);
            } else if (attr == R.styleable.ActivityStatsChart_charLineTextColor) {
                textColor = a.getColor(attr, textColor);
            }
        }
        a.recycle();

        mLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        mLinePaint.setStyle(Paint.Style.STROKE);
        mLinePaint.setStrokeCap(Paint.Cap.ROUND);
        mLinePaint.setStrokeJoin(Paint.Join.ROUND);
        mLinePaint.setColor(color);
        mLinePaint.setStrokeWidth(dp(2.5f));

        mAreaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        mAreaPaint.setStyle(Paint.Style.FILL);

        mGridLinesPaint = new Paint();
        mGridLinesPaint.setStyle(Paint.Style.STROKE);
        mGridLinesPaint.setColor(MaterialColors.getColor(
                this, com.google.android.material.R.attr.colorOutlineVariant));
        mGridLinesPaint.setStrokeWidth(dp(1f));

        mPeakPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        mPeakPaint.setColor(MaterialColors.getColor(
                this, com.google.android.material.R.attr.colorSecondaryContainer));

        mTicksPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        mTicksPaint.setColor(textColor);
        mTicksPaint.setTextSize(sp(11f));

        mPeakTextPaint = new TextPaint(mTicksPaint);
        mPeakTextPaint.setColor(MaterialColors.getColor(
                this, com.google.android.material.R.attr.colorOnSecondaryContainer));
        mPeakTextPaint.setTextAlign(Paint.Align.CENTER);
        mPeakTextPaint.setTextSize(sp(12f));

        // The days are computed in UTC
        final Locale locale = getResources().getConfiguration().getLocales().get(0);
        mDateFormatter = new SimpleDateFormat(
                DateFormat.getBestDateTimePattern(locale, "MMMd"), locale);
        mDateFormatter.setTimeZone(TimeZone.getTimeZone("UTC"));
    }

    private float dp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private float sp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, value, getResources().getDisplayMetrics());
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        if (mTask != null) {
            mTask.cancel(true);
        }

        if (mAnimator != null && mAnimator.isRunning()) {
            mAnimator.cancel();
        }
    }

    public void update(List<Stats> stats, int days) {
        if (mTask != null) {
            mTask.cancel(true);
        }

        mTask = new AggregateStatsTask(this, stats, days);
        mTask.execute();
    }

    private void computeDrawObjects() {
        mLinePath.reset();
        mAreaPath.reset();
        if (mData.length < 2 || getWidth() == 0) {
            return;
        }

        mYStep = Math.max(1, (int) Math.ceil(mData[mPeak] / (float) Y_INTERVALS));
        final float labelsWidth = mTicksPaint.measureText(
                String.valueOf(mYStep * Y_INTERVALS)) + dp(8f);
        mViewArea.set(
                getPaddingLeft(),
                getPaddingTop() + dp(36f),
                getWidth() - getPaddingRight() - labelsWidth,
                getHeight() - getPaddingBottom() - dp(24f));

        // The tangents are horizontal in every day, so the curve never goes below zero
        // or over the real values
        float lastX = getPointX(0);
        float lastY = getPointY(0);
        mLinePath.moveTo(lastX, lastY);
        for (int i = 1; i < mData.length; i++) {
            final float x = getPointX(i);
            final float y = getPointY(i);
            final float middle = (lastX + x) / 2f;
            mLinePath.cubicTo(middle, lastY, middle, y, x, y);
            lastX = x;
            lastY = y;
        }
        mAreaPath.addPath(mLinePath);
        mAreaPath.lineTo(mViewArea.right, mViewArea.bottom);
        mAreaPath.lineTo(mViewArea.left, mViewArea.bottom);
        mAreaPath.close();

        final int color = mLinePaint.getColor();
        mAreaPaint.setShader(new LinearGradient(0, mViewArea.top, 0, mViewArea.bottom,
                ColorUtils.setAlphaComponent(color, 140),
                ColorUtils.setAlphaComponent(color, 10), Shader.TileMode.CLAMP));
    }

    private float getPointX(int pos) {
        return mViewArea.left + (mViewArea.width() * pos) / (mData.length - 1);
    }

    private float getPointY(int pos) {
        return mViewArea.bottom - (mViewArea.height() * mData[pos] * mAnimationDelta)
                / (mYStep * Y_INTERVALS);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mLinePath.isEmpty()) {
            return;
        }

        // Draw the grid lines and its labels
        final float textCenter = (mTicksPaint.ascent() + mTicksPaint.descent()) / 2f;
        mTicksPaint.setTextAlign(Paint.Align.RIGHT);
        for (int i = 0; i <= Y_INTERVALS; i++) {
            final float y = mViewArea.bottom - (mViewArea.height() * i) / Y_INTERVALS;
            canvas.drawLine(mViewArea.left, y, mViewArea.right, y, mGridLinesPaint);
            canvas.drawText(String.valueOf(mYStep * i),
                    getWidth() - getPaddingRight(), y - textCenter, mTicksPaint);
        }

        // Draw the dates
        for (int i = 0; i < X_LABELS; i++) {
            final int pos = Math.round((mData.length - 1) * i / (float) (X_LABELS - 1));
            mTicksPaint.setTextAlign(i == 0 ? Paint.Align.LEFT
                    : i == X_LABELS - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
            canvas.drawText(mDateFormatter.format(new Date(mDates[pos])), getPointX(pos),
                    getHeight() - getPaddingBottom() - mTicksPaint.descent(), mTicksPaint);
        }

        // Draw the points data
        canvas.drawPath(mAreaPath, mAreaPaint);
        canvas.drawPath(mLinePath, mLinePaint);

        // Draw the peak
        if (mData[mPeak] > 0 && mAnimationDelta == 1f) {
            final String text = getResources().getString(
                    R.string.stats_page_stats_peak, mData[mPeak]);
            final float width = mPeakTextPaint.measureText(text) + dp(20f);
            final float height = dp(24f);
            final float left = Math.max(getPaddingLeft(), Math.min(
                    getPointX(mPeak) - width / 2f, getWidth() - getPaddingRight() - width));
            final float bottom = getPointY(mPeak) - dp(6f);
            mPeakRect.set(left, bottom - height, left + width, bottom);
            canvas.drawRoundRect(mPeakRect, height / 2f, height / 2f, mPeakPaint);
            canvas.drawText(text, mPeakRect.centerX(), mPeakRect.centerY()
                    - (mPeakTextPaint.ascent() + mPeakTextPaint.descent()) / 2f, mPeakTextPaint);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeDrawObjects();
    }

    private void animateChart() {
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
            computeDrawObjects();
            postInvalidateOnAnimation();
        });
        mAnimator.start();
    }
}
