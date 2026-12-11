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
package com.ruesga.rview.drawer;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Parcel;
import android.os.Parcelable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Container supporting a collapsible mini navigation rail (64dp) on the start edge while keeping
 * the content pane visible alongside it, sliding open to the full drawer width on demand.
 */
public class MiniDrawerLayout extends FrameLayout {

    public interface PanelSlideListener {
        void onPanelSlide(@NonNull View panel, float slideOffset);
        void onPanelOpened(@NonNull View panel);
        void onPanelClosed(@NonNull View panel);
    }

    private static final long ANIMATION_DURATION_MS = 220L;

    private final int mMinDrawerWidth;
    private final int mFallbackDrawerWidth;
    private int mDrawerWidth;
    private float mSlideOffset;
    private boolean mIsOpen;
    private ValueAnimator mAnimator;
    private PanelSlideListener mListener;

    public MiniDrawerLayout(@NonNull Context context) {
        this(context, null);
    }

    public MiniDrawerLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public MiniDrawerLayout(
            @NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mMinDrawerWidth = getResources().getDimensionPixelSize(
                R.dimen.drawer_mini_drawer_min_width);
        mFallbackDrawerWidth = getResources().getDimensionPixelSize(
                R.dimen.drawer_navigation_max_width);
    }

    public void setPanelSlideListener(@Nullable PanelSlideListener listener) {
        mListener = listener;
    }

    public boolean isOpen() {
        return mIsOpen;
    }

    public void openPane() {
        animateTo(true);
    }

    public void closePane() {
        animateTo(false);
    }

    private void animateTo(boolean open) {
        final float target = open ? 1f : 0f;
        mIsOpen = open;

        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }

        if (!isLaidOut() || mSlideOffset == target) {
            mSlideOffset = target;
            applyTranslation();
            dispatchSlide(mSlideOffset);
            dispatchStateChanged(open);
            return;
        }

        mAnimator = ValueAnimator.ofFloat(mSlideOffset, target);
        mAnimator.setDuration(ANIMATION_DURATION_MS);
        mAnimator.setInterpolator(new DecelerateInterpolator());
        mAnimator.addUpdateListener(animation -> {
            mSlideOffset = (float) animation.getAnimatedValue();
            applyTranslation();
            dispatchSlide(mSlideOffset);
        });
        mAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean mCanceled;

            @Override
            public void onAnimationCancel(Animator animation) {
                mCanceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                mAnimator = null;
                if (!mCanceled) {
                    mSlideOffset = target;
                    applyTranslation();
                    dispatchStateChanged(open);
                }
            }
        });
        mAnimator.start();
    }

    private void dispatchSlide(float slideOffset) {
        if (mListener != null) {
            mListener.onPanelSlide(this, slideOffset);
        }
    }

    private void dispatchStateChanged(boolean open) {
        if (mListener != null) {
            if (open) {
                mListener.onPanelOpened(this);
            } else {
                mListener.onPanelClosed(this);
            }
        }
    }

    private void applyTranslation() {
        if (getChildCount() < 2) {
            return;
        }
        final View content = getChildAt(1);
        final boolean drawerVisible = getChildAt(0).getVisibility() != GONE;
        if (!drawerVisible) {
            content.setTranslationX(0f);
            return;
        }
        final boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        final float distance = Math.max(0, mDrawerWidth - mMinDrawerWidth);
        content.setTranslationX((isRtl ? -1f : 1f) * distance * mSlideOffset);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int parentWidth = MeasureSpec.getSize(widthMeasureSpec);
        final int parentHeight = MeasureSpec.getSize(heightMeasureSpec);

        boolean drawerVisible = false;
        if (getChildCount() >= 1) {
            final View drawer = getChildAt(0);
            if (drawer.getVisibility() != GONE) {
                drawerVisible = true;
                final ViewGroup.LayoutParams lp = drawer.getLayoutParams();
                final int requestedWidth = lp.width > 0 ? lp.width : mFallbackDrawerWidth;
                mDrawerWidth = Math.min(requestedWidth, parentWidth);
                drawer.measure(
                        MeasureSpec.makeMeasureSpec(mDrawerWidth, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(parentHeight, MeasureSpec.EXACTLY));
            } else {
                mDrawerWidth = 0;
            }
        }

        if (getChildCount() >= 2) {
            final View content = getChildAt(1);
            final int contentWidth = drawerVisible
                    ? Math.max(0, parentWidth - mMinDrawerWidth) : parentWidth;
            content.measure(
                    MeasureSpec.makeMeasureSpec(contentWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(parentHeight, MeasureSpec.EXACTLY));
        }

        for (int i = 2; i < getChildCount(); i++) {
            measureChildWithMargins(getChildAt(i), widthMeasureSpec, 0, heightMeasureSpec, 0);
        }

        setMeasuredDimension(
                resolveSize(parentWidth, widthMeasureSpec),
                resolveSize(parentHeight, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        final int width = right - left;
        final int height = bottom - top;
        final boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;

        final boolean drawerVisible = getChildCount() >= 1 && getChildAt(0).getVisibility() != GONE;
        if (drawerVisible) {
            final View drawer = getChildAt(0);
            final int dw = drawer.getMeasuredWidth();
            if (isRtl) {
                drawer.layout(width - dw, 0, width, height);
            } else {
                drawer.layout(0, 0, dw, height);
            }
        }

        if (getChildCount() >= 2) {
            final View content = getChildAt(1);
            final int cw = content.getMeasuredWidth();
            if (!drawerVisible) {
                content.layout(0, 0, cw, height);
            } else if (isRtl) {
                content.layout(0, 0, cw, height);
            } else {
                content.layout(mMinDrawerWidth, 0, mMinDrawerWidth + cw, height);
            }
        }

        applyTranslation();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (mIsOpen && ev.getActionMasked() == MotionEvent.ACTION_DOWN
                && getChildCount() >= 2 && getChildAt(0).getVisibility() != GONE) {
            final View content = getChildAt(1);
            final float tx = content.getTranslationX();
            final float x = ev.getX();
            final float y = ev.getY();
            if (x >= content.getLeft() + tx && x <= content.getRight() + tx
                    && y >= content.getTop() && y <= content.getBottom()) {
                closePane();
                return true;
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent event) {
        return mIsOpen || super.onTouchEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mAnimator != null) {
            mAnimator.cancel();
            mAnimator = null;
        }
    }

    @Override
    protected Parcelable onSaveInstanceState() {
        SavedState state = new SavedState(super.onSaveInstanceState());
        state.isOpen = mIsOpen;
        return state;
    }

    @Override
    protected void onRestoreInstanceState(Parcelable state) {
        if (!(state instanceof SavedState)) {
            super.onRestoreInstanceState(state);
            return;
        }
        SavedState savedState = (SavedState) state;
        super.onRestoreInstanceState(savedState.getSuperState());
        mIsOpen = savedState.isOpen;
        mSlideOffset = mIsOpen ? 1f : 0f;
        applyTranslation();
        dispatchSlide(mSlideOffset);
    }

    private static class SavedState extends BaseSavedState {
        boolean isOpen;

        SavedState(Parcelable superState) {
            super(superState);
        }

        private SavedState(Parcel in) {
            super(in);
            isOpen = in.readInt() != 0;
        }

        @Override
        public void writeToParcel(Parcel out, int flags) {
            super.writeToParcel(out, flags);
            out.writeInt(isOpen ? 1 : 0);
        }

        public static final Creator<SavedState> CREATOR = new Creator<SavedState>() {
            @Override
            public SavedState createFromParcel(Parcel in) {
                return new SavedState(in);
            }

            @Override
            public SavedState[] newArray(int size) {
                return new SavedState[size];
            }
        };
    }
}
