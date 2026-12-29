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
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ruesga.rview.R;
import com.ruesga.rview.databinding.ReviewLabelItemBinding;
import com.ruesga.rview.gerrit.model.ApprovalInfo;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.gerrit.model.ChangeStatus;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.preferences.Preferences;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import androidx.databinding.DataBindingUtil;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public class ReviewLabelsView extends LinearLayout {

    public interface OnReviewChanged {
        void onReviewChanged(String label, int score);
    }

    private final List<ReviewLabelItemBinding> mLabelBindings = new ArrayList<>();
    private final List<ScoresView> mScoresViews = new ArrayList<>();
    private final List<String> mLabels = new ArrayList<>();

    // The labels are above the scores if there is no room for them in the same line
    private boolean mIsStacked;

    private final Object mLock = new Object();

    private ScoresView.OnScoreChanged mScoreChangedListener = new ScoresView.OnScoreChanged() {
        @Override
        public void onScoreChanged(ScoresView view, int newScore) {
            if (mCallback != null) {
                String label = mLabels.get(mScoresViews.indexOf(view));
                mCallback.onReviewChanged(label, newScore);
            }
        }
    };

    private final Account mAccount;
    private OnReviewChanged mCallback;

    public ReviewLabelsView(Context context) {
        this(context, null);
    }

    public ReviewLabelsView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public ReviewLabelsView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOrientation(VERTICAL);

        mAccount = Preferences.getAccount(context);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            final int width = MeasureSpec.getSize(widthMeasureSpec)
                    - getPaddingLeft() - getPaddingRight();
            setStacked(getSingleLineWidth() > width);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /** All the rows have the same layout, so this is the size of the longest label and scores */
    private int getSingleLineWidth() {
        final int spec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int labels = 0;
        int scores = 0;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getVisibility() == View.GONE) {
                continue;
            }
            final TextView label = (TextView) mLabelBindings.get(i).getRoot();
            labels = Math.max(labels, (int) Math.ceil(
                    label.getPaint().measureText(label.getText().toString())));
            mScoresViews.get(i).measure(spec, spec);
            scores = Math.max(scores, mScoresViews.get(i).getMeasuredWidth());
        }
        return labels + getResources().getDimensionPixelSize(R.dimen.score_label_margin) + scores;
    }

    private void setStacked(boolean stacked) {
        if (mIsStacked != stacked) {
            mIsStacked = stacked;
            for (int i = 0; i < getChildCount(); i++) {
                updateRow(i);
            }
        }
    }

    private void updateRow(int position) {
        final LinearLayout row = (LinearLayout) getChildAt(position);
        row.setOrientation(mIsStacked ? VERTICAL : HORIZONTAL);
        row.setGravity(mIsStacked ? Gravity.START : Gravity.CENTER_VERTICAL);

        final View label = mLabelBindings.get(position).getRoot();
        final LayoutParams params = (LayoutParams) label.getLayoutParams();
        params.width = mIsStacked ? MATCH_PARENT : 0;
        params.weight = mIsStacked ? 0f : 1f;
        params.bottomMargin = mIsStacked
                ? getResources().getDimensionPixelSize(R.dimen.score_group_margin) : 0;
        label.setLayoutParams(params);
    }

    public ReviewLabelsView from(ChangeInfo change, Map<String, Integer> review) {
        synchronized (mLock) {
            mLabels.clear();
            mLabels.addAll(ModelHelper.sortPermittedLabels(change.permittedLabels));
            updateRows();
            updateScores(change, review);
        }
        return this;
    }

    public ReviewLabelsView listenTo(OnReviewChanged cb) {
        mCallback = cb;
        return this;
    }

    public Map<String, Integer> getReview(boolean onlyReviewed) {
        synchronized (mLock) {
            int children = Math.min(getChildCount(), mLabels.size());
            Map<String, Integer> review = new LinkedHashMap<>(children);
            for (int i = 0; i < children; i++) {
                ScoresView view = mScoresViews.get(i);
                String label = mLabels.get(i);
                int score = view.getValue();
                if (!onlyReviewed || score != 0) {
                    review.put(label, score);
                }
            }
            return review;
        }
    }

    private void updateRows() {
        LayoutInflater inflater = LayoutInflater.from(getContext());
        int margin = getResources().getDimensionPixelSize(R.dimen.score_group_margin);
        int count = mLabels.size();
        for (int i = getChildCount(); i < count; i++) {
            LinearLayout row = new LinearLayout(getContext());
            ReviewLabelItemBinding binding = DataBindingUtil.inflate(
                    inflater, R.layout.review_label_item, row, false);
            row.addView(binding.getRoot());
            mLabelBindings.add(binding);
            ScoresView scores = new ScoresView(getContext());
            row.addView(scores, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
            mScoresViews.add(scores);

            LayoutParams params = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            params.setMargins(0, margin, 0, margin);
            addView(row, params);
            updateRow(i);
        }
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setVisibility(i < count ? View.VISIBLE : View.GONE);
            if (i < count) {
                mLabelBindings.get(i).setLabel(mLabels.get(i));
                // The text is needed to measure the row
                mLabelBindings.get(i).executePendingBindings();
            }
        }
    }

    private void updateScores(ChangeInfo change, Map<String, Integer> savedReview) {
        List<Integer> allScores = computeAllScores(change);
        int count = mLabels.size();
        for (int i = 0; i < count; i++) {
            String label = mLabels.get(i);
            ScoresView view = mScoresViews.get(i);
            Integer[] scores = change.permittedLabels.get(label);
            if (scores == null) {
                scores = new Integer[0];
            }

            Integer value;
            if (savedReview != null) {
                value = savedReview.get(label);
            } else {
                value = computeValue(change, label);
            }

            view.withAllValues(allScores)
                .withPermittedValues(Arrays.asList(scores))
                .withValue(value)
                .listenTo(mScoreChangedListener)
                .update();

            if (ChangeStatus.MERGED.equals(change.status) && scores.length <= 1) {
                getChildAt(i).setVisibility(View.GONE);
            }
        }
    }

    private List<Integer> computeAllScores(ChangeInfo change) {
        List<Integer> allScores = new ArrayList<>();
        if (change.permittedLabels != null) {
            for (String label : change.permittedLabels.keySet()) {
                Integer[] scores = change.permittedLabels.get(label);
                if (scores != null) {
                    for (Integer score : scores) {
                        if (!allScores.contains(score)) {
                            allScores.add(score);
                        }
                    }
                }
            }
            Collections.sort(allScores);
        }
        return allScores;
    }

    private Integer computeValue(ChangeInfo change, String label) {
        if (mAccount == null) {
            return null;
        }

        ApprovalInfo[] approvals = change.labels.get(label).all;
        if (approvals == null || approvals.length == 0) {
            return null;
        }
        for (ApprovalInfo approval : approvals) {
            if (approval.owner.accountId == mAccount.mAccount.accountId) {
                return approval.value;
            }
        }

        return null;
    }

}
