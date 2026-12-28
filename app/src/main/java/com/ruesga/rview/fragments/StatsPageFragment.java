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
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.ruesga.rview.BaseActivity;
import com.ruesga.rview.R;
import com.ruesga.rview.databinding.StatsPageFragmentBinding;
import com.ruesga.rview.gerrit.GerritApi;
import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.gerrit.model.ChangeOptions;
import com.ruesga.rview.gerrit.model.ChangeStatus;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.model.Stats;
import com.ruesga.rview.rx.RxLoader;
import com.ruesga.rview.rx.RxLoaderManager;
import com.ruesga.rview.rx.RxLoaderObserver;
import com.ruesga.rview.rx.SafeObservable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.PopupMenu;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.Fragment;
import io.reactivex.Observable;
import io.reactivex.ObservableSource;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.functions.Function;
import io.reactivex.schedulers.Schedulers;

public abstract class StatsPageFragment<T> extends Fragment implements SelectableFragment {

    private static final int MAX_CHANGES = 500;
    private static final int[] PERIODS = {7, 30, 90};
    private static final int DEFAULT_PERIOD = 30;

    private static final String EXTRA_DAYS = "days";

    private static final List<ChangeOptions> OPTIONS = new ArrayList<ChangeOptions>() {{
        add(ChangeOptions.DETAILED_ACCOUNTS);
    }};

    private final RxLoaderObserver<T> mDetailsObserver = new RxLoaderObserver<T>() {
        @Override
        public void onNext(T result) {
            bindDetails(result);
            showProgress(false, result);
            performRequestStats();
        }

        @Override
        public void onError(Throwable e) {
            //noinspection ConstantConditions
            ((BaseActivity) getActivity()).handleException(getStatsFragmentTag(), e);
            showProgress(false, null);
        }

        @Override
        public void onStarted() {
            showProgress(true, null);
        }
    };

    private final RxLoaderObserver<List<Stats>> mStatsObserver = new RxLoaderObserver<List<Stats>>() {
        @Override
        public void onNext(List<Stats> stats) {
            mBinding.charts.mergedStatusChart.update(stats);
            mBinding.charts.activityChart.update(stats, mDays);
            mBinding.charts.top5List
                    .listenTo(item -> openCrossItem(item))
                    .resolveAccountsWith(item -> getCrossAccount(item))
                    .update(stats);
            mBinding.setLoading(false);
            mBinding.setEmpty(stats == null || stats.isEmpty());
        }

        @Override
        public void onError(Throwable e) {
            //noinspection ConstantConditions
            ((BaseActivity) getActivity()).handleException(getStatsFragmentTag(), e);
            mBinding.setLoading(false);
        }
    };


    private StatsPageFragmentBinding mBinding;
    private RxLoader<List<Stats>> mStatsLoader;
    private int mDays = DEFAULT_PERIOD;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        mBinding = DataBindingUtil.inflate(inflater, R.layout.stats_page_fragment, container, false);
        mBinding.detailsStub.addView(inflateDetails(inflater, mBinding.detailsStub));
        if (savedInstanceState != null) {
            mDays = savedInstanceState.getInt(EXTRA_DAYS, DEFAULT_PERIOD);
        }
        mBinding.setPeriod(getString(R.string.stats_page_stats_last_days, mDays));
        mBinding.setTopTitle(getString(getTopTitle()));
        mBinding.charts.periodButton.setOnClickListener(this::showPeriodChooser);
        mBinding.setLoading(true);
        mBinding.setEmpty(true);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        startLoadersWithValidContext();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(EXTRA_DAYS, mDays);
    }

    private void showPeriodChooser(View anchor) {
        final PopupMenu popup = new PopupMenu(anchor.getContext(), anchor, Gravity.END);
        for (int days : PERIODS) {
            popup.getMenu().add(0, days, 0,
                    getString(R.string.stats_page_stats_last_days, days));
        }
        popup.setOnMenuItemClickListener(item -> {
            if (item.getItemId() != mDays) {
                mDays = item.getItemId();
                mBinding.setPeriod(item.getTitle().toString());
                mBinding.setLoading(true);
                performRequestStats();
            }
            return true;
        });
        popup.show();
    }

    private void startLoadersWithValidContext() {
        if (getActivity() == null) {
            return;
        }

        if (mStatsLoader == null) {
            RxLoaderManager loaderManager = RxLoaderManager.get(this);
            mStatsLoader = loaderManager.create("stats", internalFetchStats(), mStatsObserver);
            RxLoader<T> loader = loaderManager.create(
                    "details", internalFetchDetails(), mDetailsObserver);
            loader.start();
        }
    }

    public abstract View inflateDetails(LayoutInflater inflater, @Nullable ViewGroup container);

    public abstract Observable<T> fetchDetails();

    public abstract void bindDetails(T result);

    public abstract String getStatsFragmentTag();

    public abstract ChangeQuery getStatsQuery();

    public abstract String getDescription(ChangeInfo change);

    public abstract String getCrossDescription(ChangeInfo change);

    public abstract String getSerializedCrossItem(ChangeInfo change);

    public abstract void openCrossItem(String item);

    /** The title of the list of the top items */
    public abstract @StringRes int getTopTitle();

    /** The account of an item of the top list, if they are accounts */
    @Nullable
    protected AccountInfo getCrossAccount(String item) {
        return null;
    }

    protected int getMaxDays() {
        return mDays;
    }

    private void showProgress(boolean show, T result) {
        BaseActivity activity = (BaseActivity) getActivity();
        if (show) {
            //noinspection ConstantConditions
            activity.onRefreshStart(this);
        } else {
            //noinspection ConstantConditions
            activity.onRefreshEnd(this, result);
        }
    }

    private Observable<T> internalFetchDetails() {
        return fetchDetails()
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread());
    }

    @SuppressWarnings("ConstantConditions")
    private Observable<List<Stats>> internalFetchStats() {
        final Context ctx = getActivity();
        final GerritApi api = ModelHelper.getGerritApi(ctx);
        return SafeObservable.fromNullCallable(() -> {
                ChangeQuery query = getStatsQuery();
                List<ChangeInfo> changes = new ArrayList<>();
                List<ChangeInfo> tmp;
                int start = 0;
                do {
                    tmp = api.getChanges(query, MAX_CHANGES, start, OPTIONS)
                            .blockingFirst();
                    changes.addAll(tmp);
                    start += MAX_CHANGES;
                } while (tmp.size() == MAX_CHANGES);
                return changes;
            })
            .flatMap((Function<List<ChangeInfo>, ObservableSource<List<Stats>>>) changes -> {
                ArrayList<Stats> stats = new ArrayList<>(changes.size());
                for (ChangeInfo change : changes) {
                    final Stats s = new Stats();
                    if (change.status.equals(ChangeStatus.NEW)
                            || change.status.equals(ChangeStatus.DRAFT)
                            || change.status.equals(ChangeStatus.SUBMITTED)) {
                        s.mStatus = ChangeStatus.NEW;
                    } else {
                        s.mStatus = change.status;
                    }
                    if (s.mStatus.equals(ChangeStatus.NEW)) {
                        s.mDate = change.created;
                    } else {
                        s.mDate = change.updated;
                    }
                    s.mDescription = getDescription(change);
                    s.mCrossDescription = getCrossDescription(change);
                    s.mCrossItem = getSerializedCrossItem(change);
                    stats.add(s);
                }

                Collections.sort(stats, (o1, o2) -> o1.mDate.compareTo(o2.mDate));
                return Observable.just(stats);
            })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread());
    }

    private void performRequestStats() {
        mStatsLoader.clear();
        mStatsLoader.restart();
    }

    @Override
    public void onFragmentSelected() {
        //noinspection ConstantConditions
        ((BaseActivity) getActivity()).setUseTwoPanel(false);
    }
}
