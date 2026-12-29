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
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;

import com.google.android.material.progressindicator.LinearProgressIndicator;

/**
 * An indeterminate progress bar that always completes its animation before it's hidden, so it
 * doesn't vanish in the middle of the screen when the data is loaded fast.
 */
public class PageProgressIndicator extends LinearProgressIndicator {

    // LinearIndeterminateDisjointAnimatorDelegate#TOTAL_DURATION_IN_MS
    private static final long ANIMATION_DURATION = 1800L;

    private final Runnable mHide = () -> setVisibility(View.INVISIBLE);
    private long mAnimationStart = -1;

    public PageProgressIndicator(Context context) {
        super(context);
    }

    public PageProgressIndicator(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public PageProgressIndicator(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @SuppressWarnings("unused") // Used by data binding
    public void setInProgress(boolean inProgress) {
        removeCallbacks(mHide);
        if (inProgress) {
            setVisibility(View.VISIBLE);
            return;
        }

        final long duration = (long) (ANIMATION_DURATION * Settings.Global.getFloat(
                getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f));
        if (mAnimationStart < 0 || duration <= 0) {
            setVisibility(View.INVISIBLE);
            return;
        }
        final long elapsed = SystemClock.uptimeMillis() - mAnimationStart;
        postDelayed(mHide, duration - elapsed % duration);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        // The animation starts again every time that the view is displayed
        if (!isVisible) {
            mAnimationStart = -1;
        } else if (mAnimationStart < 0) {
            mAnimationStart = SystemClock.uptimeMillis();
        }
    }
}
