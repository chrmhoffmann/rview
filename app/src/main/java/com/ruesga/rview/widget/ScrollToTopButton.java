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
import android.util.AttributeSet;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import com.google.android.material.floatingactionbutton.FloatingActionButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/** A button to go back to the start of a list, displayed once some of its rows are scrolled out */
public class ScrollToTopButton extends FloatingActionButton {

    private static final int MIN_SCROLLED_ROWS = 3;
    // Farther rows are skipped, so the way to the top always takes a short time
    private static final int MAX_ANIMATED_ROWS = 10;

    private final ViewTreeObserver.OnPreDrawListener mPreDrawListener = () -> {
        update();
        return true;
    };

    private final int[] mLocation = new int[2];
    private RecyclerView mList;

    public ScrollToTopButton(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** The list must use a {@link LinearLayoutManager} */
    public void setupWithList(RecyclerView list, @Nullable Runnable onScrollToTop) {
        mList = list;
        setOnClickListener(v -> {
            scrollToTop();
            if (onScrollToTop != null) {
                onScrollToTop.run();
            }
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(mPreDrawListener);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(mPreDrawListener);
        super.onDetachedFromWindow();
    }

    private void update() {
        if (mList != null && mList.isShown()
                && getFirstVisibleRow() >= MIN_SCROLLED_ROWS) {
            show();
        } else {
            hide();
        }
        if (getVisibility() == VISIBLE) {
            updatePosition();
        }
    }

    // The list goes behind the status bar when the header is scrolled out, but not the button
    private void updatePosition() {
        final WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        if (insets == null) {
            return;
        }
        final Insets bars = insets.getInsets(WindowInsetsCompat.Type.statusBars()
                | WindowInsetsCompat.Type.displayCutout());
        ((ViewGroup) getParent()).getLocationInWindow(mLocation);
        setTranslationY(Math.max(0, bars.top - mLocation[1]));
    }

    private int getFirstVisibleRow() {
        final LinearLayoutManager manager = (LinearLayoutManager) mList.getLayoutManager();
        return manager != null
                ? manager.findFirstVisibleItemPosition() : RecyclerView.NO_POSITION;
    }

    private void scrollToTop() {
        mList.stopScroll();
        if (getFirstVisibleRow() > MAX_ANIMATED_ROWS) {
            mList.scrollToPosition(MAX_ANIMATED_ROWS);
        }
        mList.smoothScrollToPosition(0);
    }
}
