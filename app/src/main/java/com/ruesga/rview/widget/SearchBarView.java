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

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.android.material.card.MaterialCardView;
import com.ruesga.rview.R;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/**
 * A search bar with a list of suggestions, which are only visible while the bar is focused.
 */
public class SearchBarView extends FrameLayout {

    public interface Suggestion {
        /** The text of the search bar when the suggestion is selected */
        String getBody();
    }

    public interface OnSearchListener {
        /** Returns whether the user should continue typing */
        boolean onSuggestionClicked(Suggestion suggestion);
        void onSearchAction(String query);
    }

    public interface OnQueryChangeListener {
        void onQueryChanged(String query);
    }

    public interface OnBindSuggestionCallback {
        void onBindSuggestion(ImageView icon, TextView text, Suggestion suggestion);
    }

    /** An edit text that loses the focus when the keyboard is dismissed */
    public static class SearchEditText extends AppCompatEditText {
        public SearchEditText(Context context, AttributeSet attrs) {
            super(context, attrs);
        }

        @Override
        public boolean onKeyPreIme(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_BACK
                    && event.getAction() == KeyEvent.ACTION_UP
                    && !event.isCanceled()) {
                clearFocus();
            }
            return super.onKeyPreIme(keyCode, event);
        }
    }

    private static class SuggestionViewHolder extends RecyclerView.ViewHolder {
        private final ImageView mIcon;
        private final TextView mText;

        private SuggestionViewHolder(View v) {
            super(v);
            mIcon = v.findViewById(R.id.search_bar_suggestion_icon);
            mText = v.findViewById(R.id.search_bar_suggestion_text);
        }
    }

    private class SuggestionsAdapter extends RecyclerView.Adapter<SuggestionViewHolder> {
        @NonNull
        @Override
        public SuggestionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new SuggestionViewHolder(LayoutInflater.from(parent.getContext()).inflate(
                    R.layout.search_bar_suggestion_item, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull SuggestionViewHolder holder, int position) {
            final Suggestion suggestion = mSuggestions.get(position);
            holder.itemView.setOnClickListener(v -> performSuggestionClick(suggestion));
            if (mOnBindSuggestionCallback != null) {
                mOnBindSuggestionCallback.onBindSuggestion(holder.mIcon, holder.mText, suggestion);
            } else {
                holder.mText.setText(suggestion.getBody());
            }
        }

        @Override
        public int getItemCount() {
            return mSuggestions.size();
        }
    }

    private final MaterialCardView mCardView;
    private final ImageView mIconView;
    private final SearchEditText mTextView;
    private final ImageView mClearView;
    private final ImageView mOptionsView;
    private final View mDividerView;
    private final RecyclerView mSuggestionsView;
    private final SuggestionsAdapter mAdapter = new SuggestionsAdapter();

    private final List<Suggestion> mSuggestions = new ArrayList<>();
    private Drawable mIcon;
    private OnSearchListener mOnSearchListener;
    private OnQueryChangeListener mOnQueryChangeListener;
    private OnBindSuggestionCallback mOnBindSuggestionCallback;
    private Runnable mOnFocusListener;
    private Runnable mOnOptionsListener;
    private Runnable mOnBackListener;

    public SearchBarView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.search_bar_view, this, true);
        mCardView = findViewById(R.id.search_bar_card);
        mIconView = findViewById(R.id.search_bar_icon);
        mTextView = findViewById(R.id.search_bar_text);
        mClearView = findViewById(R.id.search_bar_clear);
        mOptionsView = findViewById(R.id.search_bar_options);
        mDividerView = findViewById(R.id.search_bar_divider);
        mSuggestionsView = findViewById(R.id.search_bar_suggestions);
        mSuggestionsView.setLayoutManager(new LinearLayoutManager(context));
        mSuggestionsView.setAdapter(mAdapter);

        mTextView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateViews();
                if (mOnQueryChangeListener != null) {
                    mOnQueryChangeListener.onQueryChanged(s != null ? s.toString() : "");
                }
            }
        });
        mTextView.setOnFocusChangeListener((v, hasFocus) -> {
            updateViews();
            if (hasFocus) {
                if (mOnFocusListener != null) {
                    mOnFocusListener.run();
                }
            } else {
                hideKeyboard();
            }
        });
        mTextView.setOnEditorActionListener((v, actionId, event) -> {
            final boolean isEnterKey = event != null && event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (actionId == EditorInfo.IME_ACTION_SEARCH || isEnterKey) {
                mTextView.clearFocus();
                if (mOnSearchListener != null) {
                    mOnSearchListener.onSearchAction(getText());
                }
                return true;
            }
            return false;
        });
        mIconView.setOnClickListener(v -> {
            if (mTextView.hasFocus()) {
                if (mOnBackListener != null) {
                    mOnBackListener.run();
                } else {
                    mTextView.clearFocus();
                }
            } else {
                requestSearchFocus();
            }
        });
        mClearView.setOnClickListener(v -> {
            setSearchText(null);
            requestSearchFocus();
        });
        mOptionsView.setOnClickListener(v -> {
            if (mOnOptionsListener != null) {
                mOnOptionsListener.run();
            }
        });
        updateViews();
    }

    public void setOnSearchListener(OnSearchListener listener) {
        mOnSearchListener = listener;
    }

    public void setOnQueryChangeListener(OnQueryChangeListener listener) {
        mOnQueryChangeListener = listener;
    }

    public void setOnBindSuggestionCallback(OnBindSuggestionCallback callback) {
        mOnBindSuggestionCallback = callback;
    }

    public void setOnFocusListener(Runnable listener) {
        mOnFocusListener = listener;
    }

    public void setOnOptionsListener(Runnable listener) {
        mOnOptionsListener = listener;
    }

    /** The back arrow, that is displayed while the user is typing */
    public void setOnBackListener(Runnable listener) {
        mOnBackListener = listener;
    }

    public View getOptionsView() {
        return mOptionsView;
    }

    public void setCustomIcon(Drawable icon) {
        mIcon = icon;
        updateViews();
    }

    public void setSearchHint(String hint) {
        mTextView.setHint(hint);
    }

    public void setSearchText(@Nullable String text) {
        mTextView.setText(text);
        mTextView.setSelection(getText().length());
    }

    public String getText() {
        Editable text = mTextView.getText();
        return text != null ? text.toString() : "";
    }

    public boolean hasSearchFocus() {
        return mTextView.hasFocus();
    }

    public void clearSearchFocus() {
        mTextView.clearFocus();
        hideKeyboard();
    }

    public int getSelectionStart() {
        return mTextView.getSelectionStart();
    }

    public int getSelectionEnd() {
        return mTextView.getSelectionEnd();
    }

    @SuppressLint("NotifyDataSetChanged")
    public void swapSuggestions(List<? extends Suggestion> suggestions) {
        mSuggestions.clear();
        mSuggestions.addAll(suggestions);
        mAdapter.notifyDataSetChanged();
        mSuggestionsView.scrollToPosition(0);
        updateViews();
    }

    private void performSuggestionClick(Suggestion suggestion) {
        final boolean continueTyping =
                mOnSearchListener != null && mOnSearchListener.onSuggestionClicked(suggestion);
        setSearchText(suggestion.getBody());
        if (!continueTyping) {
            mTextView.clearFocus();
        }
    }

    public void requestSearchFocus() {
        mTextView.requestFocus();
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) {
            imm.showSoftInput(mTextView, 0);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = getContext().getSystemService(InputMethodManager.class);
        if (imm != null) {
            imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
    }

    private void updateViews() {
        final boolean hasFocus = mTextView.hasFocus();
        if (hasFocus) {
            mIconView.setImageResource(R.drawable.ic_arrow_back);
            mIconView.setContentDescription(getContext().getString(
                    androidx.appcompat.R.string.abc_action_bar_up_description));
        } else {
            mIconView.setImageDrawable(mIcon);
            mIconView.setContentDescription(getContext().getString(R.string.menu_search));
        }

        final boolean hasText = !TextUtils.isEmpty(getText());
        mClearView.setVisibility(hasText ? View.VISIBLE : View.GONE);

        final int visibility = hasFocus && !mSuggestions.isEmpty() ? View.VISIBLE : View.GONE;
        mDividerView.setVisibility(visibility);
        mSuggestionsView.setVisibility(visibility);

        // The suggestions are displayed over the content
        mCardView.setCardElevation(visibility == View.VISIBLE
                ? getResources().getDimension(R.dimen.search_suggestions_elevation) : 0f);
    }
}
