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
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.ruesga.rview.BaseActivity;
import com.ruesga.rview.R;
import com.ruesga.rview.databinding.ViewPagerBinding;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.databinding.DataBindingUtil;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;

public abstract class PageableFragment extends Fragment {

    public class PageFragmentAdapter extends FragmentStateAdapter {
        PageFragmentAdapter(@NonNull Fragment fragment) {
            super(fragment);
        }

        @NonNull
        @Override
        public Fragment createFragment(int position) {
            return getFragment(position);
        }

        @Override
        public int getItemCount() {
            return getPages().length;
        }

        public CharSequence getPageTitle(int position) {
            return getPage(position);
        }

        public Fragment getCachedFragment(int position) {
            if (!isAdded() || position < 0 || position >= getItemCount()) {
                return null;
            }
            return getChildFragmentManager().findFragmentByTag("f" + getItemId(position));
        }
    }

    private ViewPagerBinding mBinding;

    private PageFragmentAdapter mAdapter;

    public abstract String[] getPages();

    public abstract Fragment getFragment(int position);

    public int getOffscreenPageLimit() {
        return 3;
    }

    public boolean isSwipeable() {
        return true;
    }

    @SuppressWarnings("WeakerAccess")
    public CharSequence getPage(int position) {
        return getPages()[position];
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        mBinding = DataBindingUtil.inflate(inflater, R.layout.view_pager, container, false);
        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mAdapter = new PageFragmentAdapter(this);
        mBinding.viewPagerContainer.setSwipeable(isSwipeable());
        int offscreenPageLimit = getOffscreenPageLimit();
        if (offscreenPageLimit > 0) {
            mBinding.viewPager.setOffscreenPageLimit(offscreenPageLimit);
        }
        mBinding.viewPager.setAdapter(mAdapter);
        boolean fixedMode = getResources().getConfiguration().orientation
                != Configuration.ORIENTATION_PORTRAIT || getPages().length <= 3;
        //noinspection ConstantConditions
        ((BaseActivity) getActivity()).configureTabs(mBinding.viewPager, mAdapter, fixedMode);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (mBinding != null) {
            mBinding.viewPager.setAdapter(null);
            mBinding.unbind();
        }
    }

    @SuppressWarnings("unused")
    @SuppressLint("NotifyDataSetChanged")
    public void invalidateAdapter() {
        if (mAdapter != null) {
            mAdapter.notifyDataSetChanged();
        }
    }

    @SuppressWarnings("unused")
    public void navigateToItem(int page, boolean smooth) {
        mBinding.viewPager.setCurrentItem(page, smooth);
    }

    public Fragment getCurrentFragment() {
        return mAdapter.getCachedFragment(mBinding.viewPager.getCurrentItem());
    }

}
