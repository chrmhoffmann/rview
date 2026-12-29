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
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;

import com.google.android.flexbox.FlexboxLayout;
import com.ruesga.rview.R;
import com.ruesga.rview.databinding.CiItemBinding;
import com.ruesga.rview.model.ContinuousIntegrationInfo;
import com.ruesga.rview.preferences.Constants;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.Keep;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.databinding.DataBindingUtil;

public class ContinuousIntegrationView extends FlexboxLayout {

    @Keep
    @SuppressWarnings("unused")
    public static class EventHandlers {
        private final ContinuousIntegrationView mView;

        public EventHandlers(ContinuousIntegrationView view) {
            mView = view;
        }

        public void onContinuousIntegrationPressed(View v) {
            ContinuousIntegrationInfo ci = (ContinuousIntegrationInfo) v.getTag();
            mView.dispatchOnContinuousIntegrationPressed(ci);
        }
    }

    public interface OnContinuousIntegrationPressed {
        void onContinuousIntegrationPressed(ContinuousIntegrationInfo ci);
    }

    private List<CiItemBinding> mBindings = new ArrayList<>();
    private OnContinuousIntegrationPressed mOnContinuousIntegrationPressed;
    private final EventHandlers mEventHandlers;

    private final LayoutInflater mInflater;

    public ContinuousIntegrationView(Context context) {
        this(context, null);
    }

    public ContinuousIntegrationView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ContinuousIntegrationView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mEventHandlers = new EventHandlers(this);
        mInflater = LayoutInflater.from(context);
    }

    public ContinuousIntegrationView from(List<ContinuousIntegrationInfo> ci) {
        int count = ci == null ? 0 : ci.size();
        int children = getChildCount();
        if (count > children) {
            for (int i = children; i < count; i++) {
                CiItemBinding binding = DataBindingUtil.inflate(
                        mInflater, R.layout.ci_item, this, false);
                addView(binding.getRoot());
                mBindings.add(binding);
            }
        }
        for (int i = 0; i < count; i++) {
            final ContinuousIntegrationInfo info = ci.get(i);
            CiItemBinding binding = mBindings.get(i);
            binding.setModel(info);
            setStatus(binding, info);
            binding.setHandlers(mEventHandlers);
            binding.getRoot().setVisibility(View.VISIBLE);
        }
        for (int i = count; i < children; i++) {
            CiItemBinding binding = mBindings.get(i);
            binding.getRoot().setVisibility(View.GONE);
        }

        return this;
    }

    public ContinuousIntegrationView listenOn(OnContinuousIntegrationPressed cb) {
        mOnContinuousIntegrationPressed = cb;
        return this;
    }

    // The same look as the scores of the labels
    private void setStatus(CiItemBinding binding, ContinuousIntegrationInfo ci) {
        final boolean success = ci.mStatus == ContinuousIntegrationInfo.BuildStatus.SUCCESS;
        final boolean failure = ci.mStatus == ContinuousIntegrationInfo.BuildStatus.FAILURE;
        final int background = success ? R.color.score_approved_container
                : failure ? R.color.md_error_container : R.color.md_surface_container_highest;
        final ColorStateList text = ContextCompat.getColorStateList(getContext(),
                success ? R.color.score_on_approved_container
                        : failure ? R.color.md_on_error_container : R.color.md_on_surface_variant);

        binding.ciScore.setText(success ? Constants.APPROVED : failure ? Constants.REJECTED : null);
        binding.ciScore.setVisibility(success || failure ? View.VISIBLE : View.GONE);
        binding.ciIcon.setVisibility(success || failure ? View.GONE : View.VISIBLE);
        binding.ciScore.setTextColor(text);
        binding.ciIcon.setImageTintList(text);
        ViewCompat.setBackgroundTintList(binding.ciStatus,
                ContextCompat.getColorStateList(getContext(), background));
    }

    private void dispatchOnContinuousIntegrationPressed(ContinuousIntegrationInfo ci) {
        if (mOnContinuousIntegrationPressed != null) {
            mOnContinuousIntegrationPressed.onContinuousIntegrationPressed(ci);
        }
    }
}
