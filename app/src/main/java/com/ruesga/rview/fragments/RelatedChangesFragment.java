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

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import com.ruesga.rview.R;
import com.ruesga.rview.gerrit.model.ServerInfo;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.preferences.Constants;
import com.ruesga.rview.preferences.Preferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

public class RelatedChangesFragment extends PageableFragment {

    private static final String NULL_TOPIC = "|null|";

    private static final String MERGEABILITY_INDEXED = "API_REF_UPDATED_AND_CHANGE_REINDEX";

    // Positions in related_changes_labels and related_changes_filters
    private static final int TAB_RELATED_CHANGES = 0;
    private static final int TAB_CONFLICTS = 1;
    private static final int TAB_SAME_TOPIC = 2;
    private static final int TAB_SUBMITTED_TOGETHER = 3;
    private static final int TAB_CHERRY_PICKS = 4;

    private final List<Integer> mPages = new ArrayList<>();
    private String[] mDashboardTabs;
    private String[] mDashboardFilters;

    private int mLegacyChangeId;
    private String mRevisionId;

    @SuppressWarnings("unused")
    public static RelatedChangesFragment newFragment(ArrayList<String> args) {
        RelatedChangesFragment fragment = new RelatedChangesFragment();
        Bundle arguments = new Bundle();
        arguments.putInt(Constants.EXTRA_LEGACY_CHANGE_ID, Integer.valueOf(args.get(0)));
        arguments.putString(Constants.EXTRA_CHANGE_ID, args.get(1));
        arguments.putString(Constants.EXTRA_PROJECT_ID, args.get(2));
        arguments.putString(Constants.EXTRA_REVISION_ID, args.get(3));
        final String topic = args.get(4);
        arguments.putString(Constants.EXTRA_TOPIC, TextUtils.isEmpty(topic) ? NULL_TOPIC : topic);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String[] tabs = getResources().getStringArray(R.array.related_changes_labels);
        mDashboardFilters = getResources().getStringArray(R.array.related_changes_filters);

        //noinspection ConstantConditions
        mLegacyChangeId = getArguments().getInt(Constants.EXTRA_LEGACY_CHANGE_ID);
        String changeId = getArguments().getString(Constants.EXTRA_CHANGE_ID);
        String projectId = getArguments().getString(Constants.EXTRA_PROJECT_ID);
        mRevisionId = getArguments().getString(Constants.EXTRA_REVISION_ID);
        String topic = getArguments().getString(Constants.EXTRA_TOPIC);

        // Setup filters
        final Account account = Preferences.getAccount(getActivity());
        if (!supportsMergeablePredicate(account)) {
            mDashboardFilters[TAB_CONFLICTS] = mDashboardFilters[TAB_CONFLICTS]
                    .replace("is:mergeable AND ", "");
        }
        mDashboardFilters[TAB_CONFLICTS] = String.format(Locale.US,
                mDashboardFilters[TAB_CONFLICTS], mLegacyChangeId);
        mDashboardFilters[TAB_SAME_TOPIC] = String.format(Locale.US,
                mDashboardFilters[TAB_SAME_TOPIC], quote(topic), mLegacyChangeId);
        mDashboardFilters[TAB_CHERRY_PICKS] = String.format(Locale.US,
                mDashboardFilters[TAB_CHERRY_PICKS], quote(projectId), changeId, mLegacyChangeId);

        // Remove the tabs not supported by the server
        mPages.clear();
        List<String> pageTitles = new ArrayList<>();
        for (int i = 0; i < tabs.length; i++) {
            if (i == TAB_CONFLICTS && !supportsConflictsPredicate(account)) {
                continue;
            }
            mPages.add(i);
            pageTitles.add(tabs[i]);
        }
        mDashboardTabs = pageTitles.toArray(new String[0]);

        super.onViewCreated(view, savedInstanceState);
    }

    // Since 3.2, servers could reject "is:mergeable" depending on its configuration
    private static boolean supportsMergeablePredicate(Account account) {
        if (!ModelHelper.isEqualsOrGreaterVersionThan(account, 3.02d)) {
            return true;
        }
        final ServerInfo info = account.getServerInfo();
        return info != null && info.change != null && MERGEABILITY_INDEXED.equals(
                info.change.mergeabilityComputationBehavior);
    }

    // Servers report whether the "conflicts" operator is enabled. Some versions of 3.6 and 3.7
    // don't do it, so a missing value is only reliable since 3.8
    private static boolean supportsConflictsPredicate(Account account) {
        if (!ModelHelper.isEqualsOrGreaterVersionThan(account, 3.08d)) {
            return true;
        }
        final ServerInfo info = account.getServerInfo();
        return info == null || info.change == null || info.change.conflictsPredicateEnabled;
    }

    private static String quote(String value) {
        if (value == null) {
            return "\"\"";
        }
        if (value.contains("\"")) {
            if (!value.contains("{") && !value.contains("}")) {
                return "{" + value + "}";
            }
            return "\"" + value.replace("\"", "") + "\"";
        }
        return "\"" + value + "\"";
    }

    @Override
    public String[] getPages() {
        return mDashboardTabs;
    }

    @Override
    public Fragment getFragment(int position) {
        final int page = mPages.get(position);
        if (page == TAB_RELATED_CHANGES) {
            return RevisionRelatedChangesFragment.newInstance(mLegacyChangeId, mRevisionId);
        }
        if (page == TAB_SUBMITTED_TOGETHER) {
            return SubmittedTogetherFragment.newInstance(mLegacyChangeId);
        }
        return ChangeListByFilterFragment.newInstance(mDashboardFilters[page]);
    }

    @Override
    public boolean isSwipeable() {
        final boolean isTwoPane = getResources().getBoolean(R.bool.config_is_two_pane);
        return !isTwoPane;
    }

    @Override
    public int getOffscreenPageLimit() {
        return mDashboardTabs.length + 1;
    }
}
