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
import android.os.Bundle;
import android.view.View;
import android.view.Window;

import com.mikepenz.aboutlibraries.ui.LibsActivity;
import com.ruesga.rview.R;
import com.ruesga.rview.UrlHandlerProxyActivity;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Starting with SDK 35, the windows of the applications are always laid out edge-to-edge and the
 * colors of the system bars are ignored. This class keeps the content of all the activities
 * inside the safe area, and draws the background of the system bars.
 */
public class EdgeToEdgeHelper implements Application.ActivityLifecycleCallbacks {

    private static class SystemBarsDrawable extends Drawable {
        private final Paint mPaint = new Paint();
        private final int mStatusBarColor;
        private final int mNavigationBarColor;
        private Insets mInsets = Insets.NONE;

        private SystemBarsDrawable(int statusBarColor, int navigationBarColor) {
            mStatusBarColor = statusBarColor;
            mNavigationBarColor = navigationBarColor;
        }

        private void setInsets(Insets insets) {
            mInsets = insets;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final int w = getBounds().width();
            final int h = getBounds().height();
            mPaint.setColor(mStatusBarColor);
            canvas.drawRect(0, 0, w, mInsets.top, mPaint);
            mPaint.setColor(mNavigationBarColor);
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

        // Transparent bars with light icons. The content draws the colors behind them
        if (activity instanceof ComponentActivity) {
            final SystemBarStyle style = SystemBarStyle.dark(Color.TRANSPARENT);
            EdgeToEdge.enable((ComponentActivity) activity, style, style);
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, false);
        }
        window.setNavigationBarContrastEnforced(false);

        final boolean translucent = isTranslucent(activity);
        final int statusBarColor = ContextCompat.getColor(activity, translucent
                ? R.color.translucentStatusBarColor : R.color.primaryDark);
        final int navBarColor = translucent
                ? ContextCompat.getColor(activity, R.color.translucentStatusBarColor)
                : Color.BLACK;
        final SystemBarsDrawable background = new SystemBarsDrawable(statusBarColor, navBarColor);
        content.setBackground(background);
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, windowInsets) -> {
            final Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            final Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(insets.left, insets.top, insets.right,
                    Math.max(insets.bottom, ime.bottom));
            background.setInsets(insets);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(content);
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
