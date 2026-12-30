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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.google.android.flexbox.FlexboxLayout;
import com.google.android.material.divider.MaterialDividerItemDecoration;
import com.ruesga.rview.BR;
import com.ruesga.rview.BaseActivity;
import com.ruesga.rview.OnChangeItemListener;
import com.ruesga.rview.R;
import com.ruesga.rview.databinding.ChangesFragmentBinding;
import com.ruesga.rview.databinding.ChangesItemBinding;
import com.ruesga.rview.databinding.ChangesItemCompactBinding;
import com.ruesga.rview.databinding.FetchingMoreItemBinding;
import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.misc.ActivityHelper;
import com.ruesga.rview.misc.ExceptionHelper;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.misc.RviewImageHelper;
import com.ruesga.rview.misc.SerializationManager;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.model.EmptyState;
import com.ruesga.rview.preferences.Constants;
import com.ruesga.rview.preferences.Preferences;
import com.ruesga.rview.rx.RxLoader2;
import com.ruesga.rview.rx.RxLoaderManager;
import com.ruesga.rview.rx.RxLoaderObserver;
import com.ruesga.rview.widget.EndlessRecyclerViewScrollListener;
import com.ruesga.rview.widget.ScoreLabelsView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.databinding.DataBindingUtil;
import androidx.databinding.ViewDataBinding;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import io.reactivex.Observable;

public abstract class ChangeListFragment extends Fragment implements SelectableFragment {

    private static final String TAG = "ChangeListFragment";

    public static final int NO_SELECTION = -1;

    public static final int FETCHED_MORE_CHANGES_THRESHOLD = 10;

    private static final int MESSAGE_FETCH_MORE_ITEMS = 0;

    private static final String EXTRA_CHANGE_ID = "changeId";

    public static class ItemViewHolder extends RecyclerView.ViewHolder {
        private final ViewDataBinding mBinding;
        private final ImageView mAvatar;
        private final ScoreLabelsView mScores;

        ItemViewHolder(ChangesItemBinding binding) {
            super(binding.getRoot());
            mBinding = binding;
            mAvatar = binding.avatar;
            mScores = binding.scores;
            binding.executePendingBindings();
        }

        ItemViewHolder(ChangesItemCompactBinding binding, String density) {
            super(binding.getRoot());
            mBinding = binding;
            mAvatar = binding.avatar;
            mScores = binding.scores;
            final boolean isRow = isRow(density);
            binding.setDense(isRow);
            if (isRow) {
                removeCard(binding);
                if (Constants.ACCOUNT_LIST_DENSITY_COMFORTABLE.equals(density)) {
                    spaceOutLines(binding);
                }
            }
            binding.executePendingBindings();
        }

        /** Whether the changes are displayed in rows with a divider, instead of in cards */
        private static boolean isRow(String density) {
            return Constants.ACCOUNT_LIST_DENSITY_DENSE.equals(density)
                    || Constants.ACCOUNT_LIST_DENSITY_COMFORTABLE.equals(density);
        }

        private void spaceOutLines(ChangesItemCompactBinding binding) {
            final Resources res = itemView.getResources();
            final int vertical = res.getDimensionPixelSize(
                    R.dimen.change_row_comfortable_vertical_padding);
            binding.content.setPadding(binding.content.getPaddingLeft(), vertical,
                    binding.content.getPaddingRight(), vertical);
            final int spacing = res.getDimensionPixelSize(
                    R.dimen.change_row_comfortable_line_spacing);
            binding.subject.setPadding(0, spacing, 0, spacing);
        }

        private void removeCard(ChangesItemCompactBinding binding) {
            final Resources res = itemView.getResources();
            final ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) binding.item.getLayoutParams();
            params.setMargins(0, 0, 0, 0);
            params.setMarginStart(0);
            params.setMarginEnd(0);
            binding.item.setRadius(0);
            binding.item.setCardBackgroundColor(ContextCompat.getColorStateList(
                    itemView.getContext(), R.color.change_row_background));

            final int horizontal = res.getDimensionPixelSize(R.dimen.change_row_horizontal_padding);
            final int vertical = res.getDimensionPixelSize(R.dimen.change_row_vertical_padding);
            binding.content.setPadding(horizontal, vertical, horizontal, vertical);
            binding.subject.setMaxLines(1);

            final FlexboxLayout.LayoutParams scoresParams =
                    (FlexboxLayout.LayoutParams) binding.scores.getLayoutParams();
            scoresParams.topMargin = 0;
            scoresParams.setMarginStart(
                    res.getDimensionPixelSize(R.dimen.change_row_scores_margin));
            scoresParams.setFlexGrow(0f);
            scoresParams.setFlexShrink(0f);
            // Leave room for the owner
            scoresParams.setMaxWidth(
                    res.getDimensionPixelSize(R.dimen.change_row_scores_max_width));
            binding.metadata.removeView(binding.scores);
            binding.header.addView(binding.scores, scoresParams);

            // Only displays the metadata that fits in a line
            binding.metadata.getLayoutParams().height =
                    res.getDimensionPixelSize(R.dimen.change_row_metadata_height);
            // Move the other lines away, so they don't peek out
            final GradientDrawable gap = new GradientDrawable();
            gap.setSize(1, binding.metadata.getLayoutParams().height);
            binding.metadata.setDividerDrawableHorizontal(gap);
            binding.metadata.setShowDividerHorizontal(FlexboxLayout.SHOW_DIVIDER_MIDDLE);
        }

        private void bind(ChangeInfo item, ItemEventHandlers handlers) {
            itemView.setTag(item);
            mScores.setScores(item.labels);
            mBinding.setVariable(BR.model, item);
            mBinding.setVariable(BR.handlers, handlers);
        }
    }

    public static class FetchingMoreViewHolder extends RecyclerView.ViewHolder {
        FetchingMoreViewHolder(FetchingMoreItemBinding binding) {
            super(binding.getRoot());
            binding.executePendingBindings();
        }
    }

    @Keep
    @SuppressWarnings("unused")
    public static class ItemEventHandlers {
        ChangeListFragment mFragment;

        ItemEventHandlers(ChangeListFragment fragment) {
            mFragment = fragment;
        }

        public void onItemPressed(View view) {
            ChangeInfo item = (ChangeInfo) view.getTag();
            mFragment.onItemClick(item);
        }

        public void onAvatarPressed(View view) {
            AccountInfo account = (AccountInfo) view.getTag();
            mFragment.onAvatarClick(account);
        }

        public void onFilterPressed(View view) {
            mFragment.onFilterClick(view.getId(), (ChangeInfo) view.getTag());
        }
    }

    private static class ChangesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private static final int FETCHING_MODE_ITEM_VIEW = 0;
        private static final int CHANGE_ITEM_VIEW = 1;

        final List<ChangeInfo> mData = new ArrayList<>();
        private final ItemEventHandlers mHandlers;
        private final Context mContext;
        private final Account mAccount;
        private final String mDensity;

        private int mChangeId = NO_SELECTION;

        ChangesAdapter(ChangeListFragment fragment) {
            setHasStableIds(true);
            mHandlers = new ItemEventHandlers(fragment);
            mContext = fragment.getContext();
            // It's expensive, so don't obtain it for every change
            mAccount = Preferences.getAccount(mContext);
            mDensity = Preferences.getAccountListDensity(mContext, mAccount);
        }

        private void clear() {
            mData.clear();
        }

        private void add(ChangeInfo change) {
            mData.add(change);
        }

        private void addAll(List<ChangeInfo> changes) {
            mData.addAll(changes);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            switch (viewType) {
                case FETCHING_MODE_ITEM_VIEW:
                    return new FetchingMoreViewHolder(DataBindingUtil.inflate(
                            inflater, R.layout.fetching_more_item, parent, false));
                case CHANGE_ITEM_VIEW:
                    if (Constants.ACCOUNT_LIST_DENSITY_SPARSE.equals(mDensity)) {
                        return new ItemViewHolder(DataBindingUtil.inflate(
                                inflater, R.layout.changes_item, parent, false));
                    }
                    return new ItemViewHolder(DataBindingUtil.inflate(
                            inflater, R.layout.changes_item_compact, parent, false),
                            mDensity);
            }
            return null;
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof ItemViewHolder) {
                ChangeInfo item = mData.get(position);
                ItemViewHolder itemViewHolder = (ItemViewHolder) holder;
                itemViewHolder.itemView.setSelected(mChangeId == item.legacyChangeId);
                itemViewHolder.bind(item, mHandlers);
                RviewImageHelper.bindAvatar(mContext, mAccount, item.owner,
                        itemViewHolder.mAvatar,
                        RviewImageHelper.getDefaultAvatar(mContext, R.color.md_secondary));
                // Otherwise the item is measured again in the next frame
                itemViewHolder.mBinding.executePendingBindings();
            }
        }

        @Override
        public long getItemId(int position) {
            if (mData.get(position).id == null) {
                return -1;
            }
            return mData.get(position).id.hashCode();
        }

        @Override
        public int getItemCount() {
            return mData.size();
        }

        @Override
        public int getItemViewType(int position) {
            return mData.get(position).id == null ? FETCHING_MODE_ITEM_VIEW : CHANGE_ITEM_VIEW;
        }
    }

    private final RxLoaderObserver<List<ChangeInfo>> mLoaderObserver =
            new RxLoaderObserver<List<ChangeInfo>>() {
        @Override
        @SuppressLint("NotifyDataSetChanged")
        public void onNext(List<ChangeInfo> result) {
            if (result == null || result.isEmpty()) {
                createNewAdapter();
                if (getActivity() instanceof OnChangeItemListener) {
                    ((OnChangeItemListener) getActivity()).onChangeItemSelected(NO_SELECTION);
                }
            } else {
                mAdapter.clear();
                mAdapter.addAll(result);
                mAdapter.notifyDataSetChanged();
            }
            mEmptyState.state = result != null && !result.isEmpty()
                    ? EmptyState.NORMAL_STATE : getNotResultEmptyState();
            mBinding.setEmpty(mEmptyState);

            showProgress(false);
            //noinspection ConstantConditions
            ((BaseActivity) getActivity()).setupFab(getFabPressedListener());
        }

        @Override
        public void onError(Throwable error) {
            // Hide your progress indicator and show that there was an error.
            mEmptyState.state = ExceptionHelper.resolveEmptyState(error);
            mBinding.setEmpty(mEmptyState);
            if (getActivity() instanceof OnChangeItemListener) {
                ((OnChangeItemListener) getActivity()).onChangeItemSelected(NO_SELECTION);
            }

            showProgress(false);
            //noinspection ConstantConditions
            ((BaseActivity) getActivity()).setupFab(getFabPressedListener());
            mChangesLoader.clear();
            handleException(error);
        }

        @Override
        public void onStarted() {
            showProgress(true);
        }
    };

    private final Handler.Callback mUiMessenger = message -> {
        switch (message.what) {
            case MESSAGE_FETCH_MORE_ITEMS:
                showMoreView();
                fetchMoreItems();
                return true;
        }
        return false;
    };

    @Keep
    public static class EmptyEventHandlers extends EmptyState.EventHandlers {
        private ChangeListFragment mFragment;

        EmptyEventHandlers(ChangeListFragment fragment) {
            mFragment = fragment;
        }

        public void onRetry(View v) {
            mFragment.getChangesLoader().restart(mFragment.mItemsToFetch, 0);
        }
    }

    private Handler mUiHandler;
    private ChangesFragmentBinding mBinding;
    private final EmptyState mEmptyState = new EmptyState();
    private EmptyEventHandlers mEmptyHandler;
    private boolean mIsTwoPanel;
    private int mItemsToFetch;

    private ChangesAdapter mAdapter;
    private EndlessRecyclerViewScrollListener mEndlessScroller;

    private RxLoader2<Integer, Integer, List<ChangeInfo>> mChangesLoader;

    abstract Observable<List<ChangeInfo>> fetchChanges(Integer count, Integer start);

    abstract void fetchNewItems();

    abstract void fetchMoreItems();

    int getItemsToFetch() {
        return mItemsToFetch;
    }

    int getNotResultEmptyState() {
        return EmptyState.NO_RESULTS_STATE;
    }

    boolean hasEndlessScroll() {
        return true;
    }

    boolean isLastPage(int size, int expected) {
        return size < expected;
    }

    RxLoader2<Integer, Integer, List<ChangeInfo>> getChangesLoader() {
        return mChangesLoader;
    }

    List<ChangeInfo> getCurrentData(boolean forceRefresh) {
        if (forceRefresh) {
            return Collections.unmodifiableList(new ArrayList<>());
        }
        return Collections.unmodifiableList(mAdapter.mData);
    }

    void notifyNoMoreItems() {
        mBinding.list.removeOnScrollListener(mEndlessScroller);
    }

    BaseActivity.OnFabPressedListener getFabPressedListener() {
        return null;
    }

    List<ChangeInfo> combineChanges(
            List<ChangeInfo> oldChanges, List<ChangeInfo> newChanges, Integer count) {
        // Check if we end fetching changes
        if (isLastPage(newChanges.size(), count)) {
            notifyNoMoreItems();
        }

        List<ChangeInfo> combined = new ArrayList<>(oldChanges);
        if (!oldChanges.isEmpty() && oldChanges.get(oldChanges.size() - 1).id == null) {
            combined.remove(oldChanges.size() - 1);
        }
        for (ChangeInfo newChange : newChanges) {
            boolean exists = false;
            for (ChangeInfo change : combined) {
                if (newChange.id.equals(change.id)) {
                    exists = true;
                    break;
                }
            }

            if (!exists) {
                combined.add(newChange);
            }
        }

        return combined;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mUiHandler = new Handler(Looper.getMainLooper(), mUiMessenger);
        mEmptyHandler = new EmptyEventHandlers(this);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        mBinding = DataBindingUtil.inflate(
                inflater, R.layout.changes_fragment, container, false);
        mBinding.setEmpty(mEmptyState);
        mBinding.setEmptyHandlers(mEmptyHandler);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (((BaseActivity) requireActivity()).hasScrollingHeader()) {
            // The gap of the progress bar, that must scroll with the list
            mBinding.list.setPadding(mBinding.list.getPaddingLeft(),
                    getResources().getDimensionPixelSize(R.dimen.content_padding_top),
                    mBinding.list.getPaddingRight(), mBinding.list.getPaddingBottom());
        }
        mBinding.scrollToTop.setupWithList(mBinding.list,
                () -> ((BaseActivity) requireActivity()).onScrollToTop());
        startLoadersWithValidContext(savedInstanceState);
    }

    private void startLoadersWithValidContext(Bundle savedState) {
        if (getActivity() == null) {
            return;
        }

        mIsTwoPanel = getResources().getBoolean(R.bool.config_is_two_pane);
        if (mAdapter == null) {
            mItemsToFetch = Preferences.getAccountFetchedItems(
                    getContext(), Preferences.getAccount(getContext()));

            // Configure the adapter
            mAdapter = new ChangesAdapter(this);
            if (savedState != null) {
                mEmptyState.state = savedState.getInt(
                        Constants.EXTRA_EMPTY_STATE, EmptyState.NORMAL_STATE);
                mBinding.setEmpty(mEmptyState);

                mAdapter.mChangeId = savedState.getInt(EXTRA_CHANGE_ID, NO_SELECTION);
                if (mAdapter.mChangeId != NO_SELECTION) {
                    notifyItemRestored();
                }
            }

            mBinding.list.setLayoutManager(new LinearLayoutManager(
                    getActivity(), RecyclerView.VERTICAL, false));
            if (ItemViewHolder.isRow(mAdapter.mDensity)) {
                addDividers();
            }
            mBinding.list.setAdapter(mAdapter);
            mEndlessScroller = new EndlessRecyclerViewScrollListener(
                    mBinding.list.getLayoutManager()) {
                @Override
                public void onLoadMore(int page, int totalItemsCount) {
                    Message.obtain(mUiHandler, MESSAGE_FETCH_MORE_ITEMS).sendToTarget();
                }
            };
            mEndlessScroller.setVisibleThreshold(2);
            if (hasEndlessScroll()) {
                mBinding.list.addOnScrollListener(mEndlessScroller);
            }

            // Configure the refresh
            setupSwipeToRefresh();

            // Fetch or join current loader
            RxLoaderManager loaderManager = RxLoaderManager.get(this);
            setupLoaders(loaderManager);
            mChangesLoader = loaderManager.create(this::fetchChanges, mLoaderObserver);
            mChangesLoader.start(mItemsToFetch, 0);

            if (mIsTwoPanel) {
                // Hide fab until things were loaded (for dual panel layout we must register
                // an scroll listener directly, because CoordinatorLayout can't directly access
                // the floating action button)
                ((BaseActivity) getActivity()).registerFabWithRecyclerView(mBinding.list);
            }
            ((BaseActivity) getActivity()).setupFab(null);
        }
    }

    @Override
    public final void onDestroyView() {
        super.onDestroyView();
        mBinding.unbind();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(EXTRA_CHANGE_ID, mAdapter != null ? mAdapter.mChangeId : NO_SELECTION);
        outState.putInt(Constants.EXTRA_EMPTY_STATE, mEmptyState.state);
    }

    private void addDividers() {
        final MaterialDividerItemDecoration divider = new MaterialDividerItemDecoration(
                requireContext(), MaterialDividerItemDecoration.VERTICAL);
        divider.setDividerColorResource(requireContext(), R.color.md_surface_container_highest);
        divider.setDividerInsetStartResource(requireContext(), R.dimen.change_row_divider_inset);
        divider.setLastItemDecorated(false);
        mBinding.list.addItemDecoration(divider);
    }

    void setupLoaders(RxLoaderManager loaderManager) {
    }

    private void setupSwipeToRefresh() {
        //noinspection ConstantConditions
        mBinding.refresh.setProgressBackgroundColorSchemeResource(
                R.color.md_surface_container_high);
        mBinding.refresh.setColorSchemeColors(
                ContextCompat.getColor(getContext(), R.color.md_primary));
        mBinding.refresh.setOnRefreshListener(() -> {
            mBinding.refresh.setRefreshing(false);

            // Readd the endless scroll
            mEndlessScroller.loadCompleted();
            mBinding.list.removeOnScrollListener(mEndlessScroller);
            if (hasEndlessScroll()) {
                mBinding.list.addOnScrollListener(mEndlessScroller);
            }

            fetchNewItems();
        });
    }

    void showProgress(boolean show) {
        if (mEndlessScroller == null || !mEndlessScroller.isLoading()) {
            BaseActivity activity = (BaseActivity) getActivity();
            if (show) {
                //noinspection ConstantConditions
                activity.onRefreshStart(this);
            } else {
                //noinspection ConstantConditions
                activity.onRefreshEnd(this, Collections.unmodifiableList(mAdapter.mData));
            }
        } else if (!show) {
            mEndlessScroller.loadCompleted();
        }
    }

    void handleException(Throwable error) {
        //noinspection ConstantConditions
        ((BaseActivity) getActivity()).handleException(TAG, error, mEmptyHandler);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void onItemClick(ChangeInfo item) {
        if (mIsTwoPanel && mAdapter.mChangeId != item.legacyChangeId) {
            mAdapter.mChangeId = item.legacyChangeId;
            mAdapter.notifyDataSetChanged();
        }
        //noinspection ConstantConditions
        if (getActivity() instanceof OnChangeItemListener) {
            ((OnChangeItemListener) getActivity()).onChangeItemPressed(item);
        }
    }

    private void onAvatarClick(AccountInfo account) {
        ChangeQuery filter = new ChangeQuery().owner(ModelHelper.getSafeAccountOwner(account));
        String title = getString(R.string.account_details);
        String displayName = ModelHelper.getAccountDisplayName(account);
        String extra = SerializationManager.getInstance().toJson(account);
        ActivityHelper.openStatsActivity(getContext(), title, displayName,
                StatsFragment.ACCOUNT_STATS, String.valueOf(account.accountId), filter, extra);
    }

    private void onFilterClick(int id, ChangeInfo item) {
        final int title;
        final ChangeQuery filter;
        if (id == R.id.project) {
            title = R.string.change_details_project;
            filter = new ChangeQuery().project(item.project);
        } else if (id == R.id.branch) {
            title = R.string.change_details_branch;
            filter = new ChangeQuery().project(item.project).branch(item.branch);
        } else {
            title = R.string.change_details_topic;
            filter = new ChangeQuery().topic(item.topic);
        }
        ActivityHelper.openChangeListByFilterActivity(
                getActivity(), getString(title), filter, false, false);
    }

    private void notifyItemRestored() {
        //noinspection ConstantConditions
        if (getActivity() instanceof OnChangeItemListener) {
            ((OnChangeItemListener) getActivity()).onChangeItemRestored(mAdapter.mChangeId);
        }
    }

    @Override
    public void onFragmentSelected() {
        if (getActivity() != null) {
            ((BaseActivity) getActivity()).setUseTwoPanel(true);
            if (mAdapter == null || mAdapter.mData.isEmpty()) {
                if (getActivity() instanceof OnChangeItemListener) {
                    ((OnChangeItemListener) getActivity()).onChangeItemSelected(NO_SELECTION);
                }
            } else {
                int changeId = mAdapter.mData.get(0).legacyChangeId;
                if (getActivity() instanceof OnChangeItemListener) {
                    ((OnChangeItemListener) getActivity()).onChangeItemSelected(changeId);
                }
            }
        }
    }

    private void showMoreView() {
        // Add the fetching more waiting view
        mAdapter.add(new ChangeInfo());
        mAdapter.notifyItemInserted(mAdapter.mData.size() - 1);
    }

    void resetScroll() {
        mBinding.list.scrollToPosition(0);
    }

    private void createNewAdapter() {
        mAdapter = new ChangesAdapter(ChangeListFragment.this);
        mBinding.list.setAdapter(mAdapter);
    }
}
