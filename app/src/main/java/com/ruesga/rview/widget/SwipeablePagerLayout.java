/*
 * Copyright (C) 2026 Jorge Ruesga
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
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewpager2.widget.ViewPager2;

/**
 * Contains a {@link ViewPager2}, and only allows to swipe its pages with mostly horizontal
 * gestures. ViewPager2 doesn't check the direction like ViewPager did, so the pages changed by
 * accident when the user scrolled a list with a slightly diagonal movement.
 */
public class SwipeablePagerLayout extends FrameLayout {

    // The same ratio as ViewPager: the movement must be at least twice as horizontal as vertical
    private static final float MIN_HORIZONTAL_RATIO = 2f;

    private ViewPager2 mPager;
    private boolean mIsSwipeable = true;
    private float mInitialX;
    private float mInitialY;

    public SwipeablePagerLayout(@NonNull Context context) {
        super(context);
    }

    public SwipeablePagerLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mPager = (ViewPager2) getChildAt(0);
    }

    public void setSwipeable(boolean swipeable) {
        mIsSwipeable = swipeable;
        mPager.setUserInputEnabled(swipeable);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (!mIsSwipeable) {
            return super.dispatchTouchEvent(event);
        }

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mInitialX = event.getX();
                mInitialY = event.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                // Once the page is moving, the direction doesn't matter anymore
                if (mPager.getScrollState() != ViewPager2.SCROLL_STATE_DRAGGING) {
                    final float dx = Math.abs(event.getX() - mInitialX);
                    final float dy = Math.abs(event.getY() - mInitialY);
                    mPager.setUserInputEnabled(dx > dy * MIN_HORIZONTAL_RATIO);
                }
                break;
        }

        final boolean handled = super.dispatchTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            mPager.setUserInputEnabled(true);
        }
        return handled;
    }
}
