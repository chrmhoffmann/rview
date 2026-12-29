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
package com.ruesga.rview.misc;

import android.app.Activity;
import android.app.Application;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import java.util.function.IntConsumer;

import com.google.android.material.appbar.AppBarLayout;
import com.mikepenz.aboutlibraries.ui.LibsActivity;
import com.ruesga.rview.R;
import com.ruesga.rview.SearchActivity;
import com.ruesga.rview.UrlHandlerProxyActivity;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.databinding.BindingAdapter;

/**
 * Starting with SDK 35, the windows of the applications are always laid out edge-to-edge and the
 * colors of the system bars are ignored. This class keeps the content of all the activities
 * inside the safe area, and draws the background of the system bars.
 */
public class EdgeToEdgeHelper implements Application.ActivityLifecycleCallbacks {

    private static class SystemBarsDrawable extends Drawable {
        private final Paint mPaint = new Paint();
        private Insets mInsets = Insets.NONE;

        private SystemBarsDrawable(int color) {
            mPaint.setColor(color);
        }

        private void setInsets(Insets insets) {
            mInsets = insets;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final int w = getBounds().width();
            final int h = getBounds().height();
            canvas.drawRect(0, 0, w, mInsets.top, mPaint);
            canvas.drawRect(0, h - mInsets.bottom, w, h, mPaint);
            canvas.drawRect(0, mInsets.top, mInsets.left, h - mInsets.bottom, mPaint);
            canvas.drawRect(w - mInsets.right, mInsets.top, w, h - mInsets.bottom, mPaint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        @SuppressWarnings("deprecation") // Abstract in Drawable, so it must be implemented
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    // Fades the page behind the icons of the status bar. The header has the same color.
    private static class StatusBarProtectionDrawable extends GradientDrawable {
        private final int mHeight;

        private StatusBarProtectionDrawable(int color, int height) {
            super(Orientation.TOP_BOTTOM, new int[]{
                    ColorUtils.setAlphaComponent(color, 0xf2),
                    ColorUtils.setAlphaComponent(color, 0xd9),
                    ColorUtils.setAlphaComponent(color, 0)});
            // The fade ends below the icons
            mHeight = height * 4 / 3;
        }

        @Override
        public void setBounds(int left, int top, int right, int bottom) {
            super.setBounds(left, top, right, top + mHeight);
        }
    }

    // Ignore the activities of the libraries, except the ones that use the theme of the app.
    // AboutLibraries 14.x deprecates LibsActivity in favor of Compose.
    @SuppressWarnings("deprecation")
    private static boolean isOwnActivity(Activity activity) {
        if (activity instanceof LibsActivity) {
            return true;
        }
        return activity.getClass().getName().startsWith("com.ruesga.rview.")
                && !(activity instanceof UrlHandlerProxyActivity);
    }

    @Override
    public void onActivityPostCreated(@NonNull Activity activity, @Nullable Bundle state) {
        if (!isOwnActivity(activity)) {
            return;
        }

        final Window window = activity.getWindow();
        final View content = window.findViewById(android.R.id.content);
        if (content == null || activity.isFinishing()) {
            return;
        }

        // Transparent bars. The content draws the colors behind them, so the icons are dark
        // only over the surface of the light theme
        final boolean inPlace = activity instanceof SearchActivity
                && ((SearchActivity) activity).isInPlace();
        final boolean translucent = isTranslucent(activity) && !inPlace;
        if (activity instanceof ComponentActivity) {
            final SystemBarStyle style = translucent
                    ? SystemBarStyle.dark(Color.TRANSPARENT)
                    : SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT);
            EdgeToEdge.enable((ComponentActivity) activity, style, style);
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, false);
        }

        // The pages draw their lists behind the navigation bar, so its buttons need some
        // contrast. The rest of the screens end above the bar.
        // The wizards also have a view with this id, but they aren't one of these pages.
        final View page = content.findViewById(R.id.app_bar) != null
                ? content.findViewById(R.id.page_content_layout) : null;
        window.setNavigationBarContrastEnforced(page != null);

        // The search shows the bars of the previous activity
        final int barsColor = inPlace ? Color.TRANSPARENT : ContextCompat.getColor(activity, translucent
                ? R.color.translucentStatusBarColor : R.color.md_surface);
        final SystemBarsDrawable background = new SystemBarsDrawable(barsColor);
        content.setBackground(background);
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, windowInsets) -> {
            final Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            final Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            background.setInsets(insets);
            if (page == null) {
                v.setPadding(insets.left, insets.top, insets.right,
                        Math.max(insets.bottom, ime.bottom));
                return WindowInsetsCompat.CONSUMED;
            }

            // The drawers use the whole height of the window, and the page handles its own insets
            final boolean hasIme = ime.bottom > insets.bottom;
            v.setPadding(0, 0, 0, hasIme ? ime.bottom : 0);
            return withInsets(windowInsets, Insets.of(insets.left, insets.top, insets.right,
                    hasIme ? 0 : insets.bottom));
        });
        if (page != null) {
            ViewCompat.setOnApplyWindowInsetsListener(page, (v, windowInsets) -> {
                final Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                final AppBarLayout appBar = v.findViewById(R.id.app_bar);
                v.setPadding(insets.left, 0, insets.right, 0);
                appBar.setTag(R.id.tag_top_inset, insets.top);
                updateTopInset(appBar);
                v.setForeground(new StatusBarProtectionDrawable(
                        ContextCompat.getColor(activity, R.color.md_surface), insets.top));
                return withInsets(windowInsets, Insets.of(0, 0, 0, insets.bottom));
            });
        }
        ViewCompat.requestApplyInsets(content);
    }

    private static WindowInsetsCompat withInsets(WindowInsetsCompat windowInsets, Insets insets) {
        return new WindowInsetsCompat.Builder(windowInsets)
                .setInsets(WindowInsetsCompat.Type.systemBars(), insets)
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE)
                .build();
    }

    /** Whether the header scrolls away completely, so the page is displayed behind the status bar */
    @BindingAdapter("scrollsBehindStatusBar")
    public static void setScrollsBehindStatusBar(AppBarLayout appBar, boolean scrollsBehind) {
        appBar.setTag(R.id.tag_scrolls_behind, scrollsBehind);
        updateTopInset(appBar);
    }

    // The padding is always visible, and the margin of the first view is scrolled with it
    private static void updateTopInset(AppBarLayout appBar) {
        final Object inset = appBar.getTag(R.id.tag_top_inset);
        final int top = inset != null ? (int) inset : 0;
        final boolean scrollsBehind = Boolean.TRUE.equals(appBar.getTag(R.id.tag_scrolls_behind));
        appBar.setPadding(appBar.getPaddingLeft(), scrollsBehind ? 0 : top,
                appBar.getPaddingRight(), appBar.getPaddingBottom());

        final View child = appBar.getChildAt(0);
        final ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) child.getLayoutParams();
        final int margin = scrollsBehind ? top : 0;
        if (params.topMargin != margin) {
            params.topMargin = margin;
            child.setLayoutParams(params);
        }
    }

    /** Lets a view scroll behind the navigation bar, with its last item ending above it */
    @BindingAdapter("paddingBottomInset")
    public static void setPaddingBottomInset(View view, boolean enabled) {
        if (!enabled || view.getTag(R.id.tag_bottom_inset) != null) {
            return;
        }
        final int padding = view.getPaddingBottom();
        if (view instanceof ViewGroup) {
            ((ViewGroup) view).setClipToPadding(false);
        }
        listenToBottomInset(view, bottom -> view.setPadding(view.getPaddingLeft(),
                view.getPaddingTop(), view.getPaddingRight(), padding + bottom));
    }

    /** Keeps a floating view above the navigation bar */
    @BindingAdapter("marginBottomInset")
    public static void setMarginBottomInset(View view, boolean enabled) {
        if (!enabled || view.getTag(R.id.tag_bottom_inset) != null) {
            return;
        }
        final int margin = ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).bottomMargin;
        listenToBottomInset(view, bottom -> {
            final ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            params.bottomMargin = margin + bottom;
            view.setLayoutParams(params);
        });
    }

    private static void listenToBottomInset(View view, IntConsumer cb) {
        view.setTag(R.id.tag_bottom_inset, Boolean.TRUE);
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            cb.accept(windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom);
            return windowInsets;
        });
        // The pages are added after the insets were dispatched
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
                ViewCompat.requestApplyInsets(v);
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
            }
        });
        if (view.isAttachedToWindow()) {
            ViewCompat.requestApplyInsets(view);
        }
    }

    private static boolean isTranslucent(Activity activity) {
        TypedArray a = activity.obtainStyledAttributes(
                new int[]{android.R.attr.windowIsTranslucent});
        try {
            return a.getBoolean(0, false);
        } finally {
            a.recycle();
        }
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
    }

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
    }
}
