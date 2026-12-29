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
package com.ruesga.rview.fragments;

import android.content.Context;
import android.animation.Animator;
import android.app.Dialog;
import android.graphics.Rect;
import android.graphics.drawable.ShapeDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.shape.MaterialShapes;
import com.ruesga.rview.R;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.core.os.BundleCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

// https://github.com/codepath/android_guides/wiki/Circular-Reveal-Animation
public abstract class RevealDialogFragment extends DialogFragment {

    public static final String EXTRA_ANCHOR = "anchor";

    private static final String EXTRA_DO_REVEAL = "do_reveal";

    private static final int MIN_HERO_SCREEN_HEIGHT_DP = 480;

    private Rect mAnchorRect;

    private boolean mDoReveal;

    private View mHeroShape;

    public RevealDialogFragment() {
    }

    public abstract void buildDialog(AlertDialog.Builder builder, Bundle savedInstanceState);

    public void onDialogReveled() {
    }

    /** Shows the title below a big icon, or only the title if there is no icon */
    protected void setDialogTitle(
            AlertDialog.Builder builder, CharSequence title, @DrawableRes int icon) {
        if (icon == 0) {
            builder.setTitle(title);
            return;
        }

        final View header = createHeroTitle(builder.getContext(), title, icon);
        mHeroShape = header.findViewById(R.id.hero_shape);
        builder.setCustomTitle(header);
    }

    static View createHeroTitle(Context context, CharSequence title, @DrawableRes int icon) {
        final View header = LayoutInflater.from(context).inflate(R.layout.dialog_hero_title, null);
        ((TextView) header.findViewById(R.id.hero_title)).setText(title);
        ((ImageView) header.findViewById(R.id.hero_icon)).setImageResource(icon);
        setHeroShape(header.findViewById(R.id.hero_shape));
        // The keyboard needs the room in the small screens
        header.findViewById(R.id.hero).setVisibility(
                context.getResources().getConfiguration().screenHeightDp < MIN_HERO_SCREEN_HEIGHT_DP
                        ? View.GONE : View.VISIBLE);
        return header;
    }

    static void setHeroShape(View view) {
        final ShapeDrawable shape = MaterialShapes.createShapeDrawable(MaterialShapes.COOKIE_9);
        shape.getPaint().setColor(MaterialColors.getColor(
                view, com.google.android.material.R.attr.colorPrimaryContainer));
        view.setBackground(shape);
    }

    // The shape looks the same every 40 degrees, so it ends as it started
    static void animateHeroShape(View view) {
        view.animate()
                .rotation(120f)
                .setInterpolator(new OvershootInterpolator())
                .setDuration(700L);
    }

    @Override
    @SuppressWarnings("deprecation") // The dialogs don't handle the insets of the keyboard
    public void onStart() {
        super.onStart();

        // Keep the buttons above the keyboard
        if (mHeroShape != null && getDialog() != null && getDialog().getWindow() != null) {
            getDialog().getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
    }

    protected void onDialogCreated(@Nullable Bundle savedInstanceState) {
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            mAnchorRect = BundleCompat.getParcelable(getArguments(), EXTRA_ANCHOR, Rect.class);
        }

        mDoReveal = true;
        if (savedInstanceState != null) {
            mDoReveal = savedInstanceState.getBoolean(EXTRA_DO_REVEAL, true);
        }
    }

    @NonNull
    @Override
    public final Dialog onCreateDialog(Bundle savedInstanceState) {
        //noinspection ConstantConditions
        AlertDialog.Builder builder = new MaterialAlertDialogBuilder(getContext());
        buildDialog(builder, savedInstanceState);
        onDialogCreated(savedInstanceState);
        Dialog dialog = builder.create();
        dialog.setOnShowListener(dialogInterface -> performEnterRevealTransition());
        return dialog;
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        // Dialog was revealed previously? Don't do it again
        outState.putBoolean(EXTRA_DO_REVEAL, mDoReveal);
    }

    private void performEnterRevealTransition() {
        if (!mDoReveal || getDialog() == null || getDialog().getWindow() == null) {
            mDoReveal = false;
            return;
        }

        final View v = getDialog().getWindow().getDecorView();
        if (!v.isAttachedToWindow()) {
            mDoReveal = false;
            return;
        }
        v.setVisibility(View.VISIBLE);
        Rect dialogRect = computeViewOnScreen(v);

        int cx = v.getMeasuredWidth() / 2;
        int cy = v.getMeasuredHeight() / 2;
        if (mAnchorRect != null) {
            cx = Math.min(Math.max(mAnchorRect.centerX(), dialogRect.left), dialogRect.right) - dialogRect.left;
            cy = Math.min(Math.max(mAnchorRect.centerY(), dialogRect.top), dialogRect.bottom) - dialogRect.top;
        }

        int finalRadius = Math.max(v.getWidth(), v.getHeight());
        Animator anim = ViewAnimationUtils.createCircularReveal(v, cx, cy, 0, finalRadius);
        anim.setDuration(350);
        anim.setInterpolator(new AccelerateInterpolator());
        anim.addListener(new Animator.AnimatorListener() {
            @Override
            public void onAnimationStart(Animator animation) {
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mHeroShape != null) {
                    animateHeroShape(mHeroShape);
                }
                onDialogReveled();
                mDoReveal = false;
            }

            @Override
            public void onAnimationCancel(Animator animation) {
            }

            @Override
            public void onAnimationRepeat(Animator animation) {
            }
        });
        anim.start();
    }

    public static Rect computeViewOnScreen(View v) {
        int[] pos = new int[2];
        v.getLocationOnScreen(pos);
        Rect rect = new Rect();
        rect.set(pos[0], pos[1], pos[0] + v.getWidth(), pos[1] + v.getHeight());
        return rect;
    }
}
