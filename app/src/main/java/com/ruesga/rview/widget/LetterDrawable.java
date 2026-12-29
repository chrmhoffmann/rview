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

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import com.ruesga.rview.R;

import java.util.Locale;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/** A circle with the first letter of a name. The color depends on the name. */
public class LetterDrawable extends Drawable {

    private static final int[][] COLORS = {
            {R.color.md_primary, R.color.md_on_primary},
            {R.color.md_secondary, R.color.md_on_secondary},
            {R.color.md_tertiary, R.color.md_on_tertiary}};

    private final Paint mBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String mLetter;
    private final int mSize;

    /** @param size the intrinsic size, or -1 if it depends on the view */
    public LetterDrawable(Context context, String name, int size) {
        mSize = size;
        final String text = name.trim();
        mLetter = text.isEmpty() ? "?"
                : text.substring(0, text.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
        final int[] colors = COLORS[Math.floorMod(text.hashCode(), COLORS.length)];
        mBackgroundPaint.setColor(ContextCompat.getColor(context, colors[0]));
        mTextPaint.setColor(ContextCompat.getColor(context, colors[1]));
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        mTextPaint.setTypeface(Typeface.DEFAULT_BOLD);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect bounds = getBounds();
        final float size = Math.min(bounds.width(), bounds.height());
        canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), size / 2, mBackgroundPaint);
        mTextPaint.setTextSize(size * 0.58f);
        canvas.drawText(mLetter, bounds.exactCenterX(),
                bounds.exactCenterY() - (mTextPaint.ascent() + mTextPaint.descent()) / 2,
                mTextPaint);
    }

    @Override
    public int getIntrinsicWidth() {
        return mSize;
    }

    @Override
    public int getIntrinsicHeight() {
        return mSize;
    }

    @Override
    public void setAlpha(int alpha) {
        mBackgroundPaint.setAlpha(alpha);
        mTextPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        mBackgroundPaint.setColorFilter(colorFilter);
        mTextPaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
