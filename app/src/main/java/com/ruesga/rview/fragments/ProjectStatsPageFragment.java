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

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.ruesga.rview.R;
import com.ruesga.rview.databinding.ProjectDetailsViewBinding;
import com.ruesga.rview.gerrit.GerritApi;
import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.filter.TimeUnit;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.gerrit.model.DashboardInfo;
import com.ruesga.rview.gerrit.model.ProjectInfo;
import com.ruesga.rview.gerrit.model.WebLinkInfo;
import com.ruesga.rview.misc.ActivityHelper;
import com.ruesga.rview.misc.AndroidHelper;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.misc.SerializationManager;
import com.ruesga.rview.preferences.Constants;
import com.ruesga.rview.rx.SafeObservable;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.Nullable;
import androidx.core.widget.TextViewCompat;
import androidx.databinding.DataBindingUtil;
import io.reactivex.Observable;

public class ProjectStatsPageFragment
        extends StatsPageFragment<ProjectStatsPageFragment.ProjectStatsInfo> {

    private static final String TAG = "ProjectStatsPageFrgm";

    private ProjectDetailsViewBinding mBinding;
    private String mProjectName;

    static class ProjectStatsInfo {
        private ProjectInfo mProjectInfo;
        private List<DashboardInfo> mDashboards;
    }

    public static ProjectStatsPageFragment newFragment(String projectName) {
        ProjectStatsPageFragment fragment = new ProjectStatsPageFragment();
        Bundle arguments = new Bundle();
        arguments.putString(Constants.EXTRA_ID, projectName);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        //noinspection ConstantConditions
        mProjectName = getArguments().getString(Constants.EXTRA_ID);
    }

    @Override
    public View inflateDetails(LayoutInflater inflater, @Nullable ViewGroup container) {
        mBinding = DataBindingUtil.inflate(
                inflater, R.layout.project_details_view, container, false);
        mBinding.copyName.setOnClickListener(
                v -> AndroidHelper.copyToClipboard(v.getContext(), mProjectName));
        mBinding.parent.setOnClickListener(v -> openParentProject());
        return mBinding.getRoot();
    }

    @Override
    @SuppressWarnings("ConstantConditions")
    public Observable<ProjectStatsInfo> fetchDetails() {
        final GerritApi api = ModelHelper.getGerritApi(getContext());
        return SafeObservable.fromNullCallable(() -> {
            ProjectStatsInfo stats = new ProjectStatsInfo();
            stats.mProjectInfo = api.getProject(mProjectName).blockingFirst();
            stats.mDashboards = fetchDashboards(api, stats.mProjectInfo);
            return stats;
        });
    }

    private List<DashboardInfo> fetchDashboards(GerritApi api, ProjectInfo project) {
        List<DashboardInfo> dashboards = new ArrayList<>(
                api.getProjectDashboards(project.name).blockingFirst());
        if (!TextUtils.isEmpty(project.parent)) {
            try {
                dashboards.addAll(fetchDashboards(
                        api, api.getProject(project.parent).blockingFirst()));
            } catch (Exception e) {
                Log.w(TAG, "Cannot fetch '" + project.parent + "'project dashboards", e);
                // Stop fetching here
            }
        }
        return dashboards;

    }

    @Override
    public ChangeQuery getStatsQuery() {
        return new ChangeQuery().project(mProjectName).and(
                new ChangeQuery().negate(new ChangeQuery().age(TimeUnit.DAYS, getMaxDays())));
    }

    @Override
    public void bindDetails(ProjectStatsInfo result) {
        mBinding.setModel(result.mProjectInfo);
        mBinding.description.setTypeface(Typeface.defaultFromStyle(
                TextUtils.isEmpty(result.mProjectInfo.description)
                        ? Typeface.ITALIC : Typeface.NORMAL));
        mBinding.dashboardsRow.setVisibility(
                result.mDashboards.isEmpty() ? View.GONE : View.VISIBLE);
        mBinding.dashboards
                .listenOn(dashboard -> ActivityHelper.openDashboardActivity(
                        getContext(), dashboard, false))
                .from(result.mProjectInfo, result.mDashboards);
        bindWebLinks(result.mProjectInfo.webLinks);
        mBinding.executePendingBindings();

        // The dot has the color of the text
        TextViewCompat.setCompoundDrawableTintList(
                mBinding.status, mBinding.status.getTextColors());
    }

    private void openParentProject() {
        final ProjectInfo project = mBinding.getModel();
        if (project != null && !TextUtils.isEmpty(project.parent)) {
            ActivityHelper.openStatsActivity(getContext(),
                    getString(R.string.change_details_project), project.parent,
                    StatsFragment.PROJECT_STATS, project.parent,
                    new ChangeQuery().project(project.parent), null);
        }
    }

    // The places where the server says that the code can be browsed (GitHub, Gitiles, ...)
    private void bindWebLinks(WebLinkInfo[] links) {
        mBinding.webLinks.removeAllViews();
        if (links != null) {
            for (WebLinkInfo link : links) {
                if (link == null || TextUtils.isEmpty(link.url)) {
                    continue;
                }
                TextView view = (TextView) getLayoutInflater().inflate(
                        R.layout.project_web_link_item, mBinding.webLinks, false);
                view.setText(TextUtils.isEmpty(link.name) ? link.url : link.name);
                view.setOnClickListener(v -> {
                    if (getActivity() != null) {
                        ActivityHelper.openUriInCustomTabs(getActivity(),
                                ActivityHelper.resolveRepositoryUri(v.getContext(), link.url), true);
                    }
                });
                mBinding.webLinks.addView(view);
            }
        }
        mBinding.webLinksRow.setVisibility(
                mBinding.webLinks.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    @Override
    public String getStatsFragmentTag() {
        return TAG;
    }

    @Override
    public String getDescription(ChangeInfo change) {
        return change.project;
    }

    @Override
    public String getCrossDescription(ChangeInfo change) {
        return ModelHelper.formatAccountWithEmail(change.owner);
    }

    @Override
    public String getSerializedCrossItem(ChangeInfo change) {
        return SerializationManager.getInstance().toJson(change.owner);
    }

    @Override
    public int getTopTitle() {
        return R.string.stats_page_stats_top_contributors;
    }

    @Override
    protected AccountInfo getCrossAccount(String item) {
        return SerializationManager.getInstance().fromJson(item, AccountInfo.class);
    }

    @Override
    public void openCrossItem(String item) {
        AccountInfo account = SerializationManager.getInstance().fromJson(item, AccountInfo.class);
        String title = getString(R.string.account_details);
        String id = String.valueOf(account.accountId);
        String displayName = ModelHelper.getAccountDisplayName(account);
        ChangeQuery filter = new ChangeQuery().owner(id);
        ActivityHelper.openStatsActivity(
                getContext(), title, displayName, StatsFragment.ACCOUNT_STATS, id, filter, item);
    }
}
