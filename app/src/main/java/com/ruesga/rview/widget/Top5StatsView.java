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
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ruesga.rview.R;
import com.ruesga.rview.tasks.BackgroundTask;
import com.ruesga.rview.databinding.Top5ItemBinding;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.misc.RviewImageHelper;
import com.ruesga.rview.misc.ValueComparator;
import com.ruesga.rview.model.Stats;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.databinding.DataBindingUtil;

public class Top5StatsView extends LinearLayout {

    private static final int TOP  = 5;
    private static final int[] RANK_COLORS = {
            R.color.stats_rank_1, R.color.stats_rank_2, R.color.stats_rank_3};

    public interface OnTopStatsItemPressedListener {
        void onTopStatsItemPressed(String item);
    }

    private static class Value implements Comparable<Value> {
        Integer count;
        String item;

        Value(Integer count, String item) {
            this.count = count;
            this.item = item;
        }

        @Override
        public int compareTo(@NonNull Value o) {
            int ret = count.compareTo(o.count);
            if (ret != 0) {
                return ret;
            }
            return item.compareTo(o.item);
        }
    }

    @Keep
    public static class Model {
        public String rank;
        public String title;
        public String subtitle;
        public int percent;
        public String tag;
    }

    @Keep
    public static class EventHandlers {
        private Top5StatsView mView;

        public EventHandlers(Top5StatsView view) {
            mView = view;
        }

        public void onItemPressed(View v) {
            String item = (String) v.getTag();
            mView.onItemPressed(item);
        }
    }

    private static class AggregateStatsTask extends BackgroundTask<Map<String, Value>> {
        private final List<Stats> mStats;
        private final WeakReference<Top5StatsView> mView;

        AggregateStatsTask(Top5StatsView view, List<Stats> stats) {
            mView = new WeakReference<>(view);
            mStats = stats;
        }

        @Override
        protected Map<String, Value> doInBackground() {
            return aggregateStats(mStats);
        }

        @Override
        protected void onPostExecute(Map<String, Value> aggregateStats) {
            final Top5StatsView view = mView.get();
            if (view != null) {
                view.updateView(aggregateStats);
            }
        }

        private Map<String, Value> aggregateStats(List<Stats> stats) {
            Map<String, Value> aggregatedStats = new HashMap<>();
            for (Stats s : stats) {
                if (!aggregatedStats.containsKey(s.mCrossDescription)) {
                    aggregatedStats.put(s.mCrossDescription, new Value(1, s.mCrossItem));
                } else {
                    Value v = aggregatedStats.get(s.mCrossDescription);
                    v.count = v.count + 1;
                    aggregatedStats.put(s.mCrossDescription, v);
                }
            }

            ValueComparator<String, Value> bvc = new ValueComparator<>(aggregatedStats);
            TreeMap<String, Value> map = new TreeMap<>(bvc);
            map.putAll(aggregatedStats);
            return map;
        }
    }


    private Top5ItemBinding[] mBindings = new Top5ItemBinding[TOP];
    private AggregateStatsTask mTask;
    private OnTopStatsItemPressedListener mCallback;
    private Function<String, AccountInfo> mAccountResolver;

    public Top5StatsView(Context context) {
        this(context, null);
    }

    public Top5StatsView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public Top5StatsView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setOrientation(VERTICAL);
        EventHandlers handlers = new EventHandlers(this);

        LayoutInflater inflater = LayoutInflater.from(context);
        int count = mBindings.length;
        for (int i = 0; i < count; i++) {
            mBindings[i] = DataBindingUtil.inflate(inflater, R.layout.top5_item, this, false);
            mBindings[i].setHandlers(handlers);
            addView(mBindings[i].getRoot());
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();

        if (mTask != null) {
            mTask.cancel(true);
        }
    }

    public Top5StatsView listenTo(OnTopStatsItemPressedListener cb) {
        mCallback = cb;
        return this;
    }

    /** Obtains the account of an item, or null if the items aren't accounts */
    public Top5StatsView resolveAccountsWith(Function<String, AccountInfo> resolver) {
        mAccountResolver = resolver;
        return this;
    }

    public void update(List<Stats> stats) {
        if (mTask != null) {
            mTask.cancel(true);
        }

        mTask = new AggregateStatsTask(this, stats);
        mTask.execute();
    }

    private void updateView(Map<String, Value> aggregatedStats) {
        int i = 0;
        int max = 0;
        for (Map.Entry<String, Value> entry : aggregatedStats.entrySet()) {
            final int count = entry.getValue().count;
            max = Math.max(max, count);

            final Model model = new Model();
            model.rank = getResources().getString(R.string.stats_page_stats_rank, i + 1);
            model.title = entry.getKey();
            model.subtitle = getResources().getQuantityString(
                    R.plurals.stats_changes, count, count);
            model.percent = count * 100 / max;
            model.tag = entry.getValue().item;

            final AccountInfo account = mAccountResolver != null
                    ? mAccountResolver.apply(model.tag) : null;
            final Top5ItemBinding binding = mBindings[i];
            if (account != null) {
                model.title = ModelHelper.getAccountDisplayName(account);
                if (!TextUtils.isEmpty(account.email)) {
                    model.subtitle += " \u2022 " + account.email;
                }
                RviewImageHelper.bindAvatar(getContext(), account, binding.avatar,
                        RviewImageHelper.getDefaultAvatar(getContext(), R.color.md_secondary));
            } else {
                final int padding = getResources().getDimensionPixelSize(
                        R.dimen.stats_item_icon_padding);
                binding.avatar.setPadding(padding, padding, padding, padding);
                binding.avatar.setBackgroundResource(R.drawable.bg_circle);
                binding.avatar.setBackgroundTintList(ContextCompat.getColorStateList(
                        getContext(), R.color.md_secondary_container));
                binding.avatar.setImageResource(R.drawable.ic_folder);
                binding.avatar.setImageTintList(ContextCompat.getColorStateList(
                        getContext(), R.color.md_on_secondary_container));
            }
            bindRank(binding.rank, i);
            binding.setModel(model);
            binding.getRoot().setVisibility(View.VISIBLE);

            i++;
            if (i >= TOP) {
                break;
            }
        }

        for (; i < TOP; i++) {
            mBindings[i].getRoot().setVisibility(View.GONE);
        }
    }

    // Gold, silver and bronze for the first ones
    private void bindRank(TextView view, int pos) {
        final boolean hasMedal = pos < RANK_COLORS.length;
        view.setBackgroundTintList(ContextCompat.getColorStateList(getContext(),
                hasMedal ? RANK_COLORS[pos] : R.color.md_surface_container_highest));
        view.setTextColor(ContextCompat.getColor(getContext(),
                hasMedal ? R.color.stats_on_rank : R.color.md_on_surface_variant));
    }

    private void onItemPressed(String item) {
        if (mCallback != null) {
            mCallback.onTopStatsItemPressed(item);
        }
    }
}
