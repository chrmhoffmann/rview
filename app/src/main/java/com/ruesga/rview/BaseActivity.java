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
package com.ruesga.rview;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import com.ruesga.rview.databinding.ContentBinding;
import com.ruesga.rview.drawer.DrawerNavigationView;
import com.ruesga.rview.drawer.DrawerNavigationView.OnDrawerNavigationItemSelectedListener;
import com.ruesga.rview.drawer.MiniDrawerLayout;
import com.ruesga.rview.fragments.PageableFragment.PageFragmentAdapter;
import com.ruesga.rview.fragments.SelectableFragment;
import com.ruesga.rview.misc.ActivityHelper;
import com.ruesga.rview.misc.AndroidHelper;
import com.ruesga.rview.misc.ExceptionHelper;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.model.EmptyState;
import com.ruesga.rview.preferences.Constants;
import com.ruesga.rview.preferences.Preferences;
import com.ruesga.rview.widget.PagerControllerLayout;
import com.ruesga.rview.widget.PagerControllerLayout.OnPageSelectionListener;
import com.ruesga.rview.widget.PagerControllerLayout.PagerControllerAdapter;
import com.ruesga.rview.widget.ScrollAwareFloatingActionButtonBehavior;
import com.ruesga.rview.wizards.AuthorizationAccountSetupActivity;

import java.util.HashSet;
import java.util.Set;

import javax.net.ssl.SSLException;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Keep;
import androidx.annotation.MenuRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.ActionMenuView;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.GravityCompat;
import androidx.core.view.MenuProvider;
import androidx.core.view.ViewCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;
import androidx.core.os.BundleCompat;

public abstract class BaseActivity extends AppCompatDelegateActivity implements OnRefreshListener {

    public static final String FRAGMENT_TAG_LIST = "list";
    public static final String FRAGMENT_TAG_DETAILS = "details";

    public interface OnFabPressedListener {
        void onFabPressed(FloatingActionButton fab);
    }

    @Keep
    @SuppressWarnings("unused")
    public static class EventHandlers {
        BaseActivity mActivity;

        EventHandlers(BaseActivity activity) {
            mActivity = activity;
        }

        public void onFabPressed(View view) {
            if (mActivity.mOnFabPressedListener != null) {
                mActivity.mOnFabPressedListener.onFabPressed((FloatingActionButton) view);
            }
        }

        public void onSearchPressed(View view) {
            ActivityHelper.openSearchActivity(
                    mActivity, view, mActivity.mModel.searchQuery, false);
        }

        public void onSearchOptionsPressed(View view) {
            ActivityHelper.openSearchActivity(mActivity,
                    (View) view.getParent(), mActivity.mModel.searchQuery, true);
        }
    }

    @Keep
    public static class Model implements Parcelable {
        public boolean isInProgress = false;
        public boolean hasTabs = false;
        public boolean hasPages = false;
        public boolean useTowPane = true;
        public boolean hasMiniDrawer = true;
        public boolean hasForceSinglePanel = false;
        public boolean hasFab = false;
        public boolean hasSearchBar = false;
        public boolean hasScrollingHeader = false;
        public String searchQuery;

        public Model() {
        }

        protected Model(Parcel in) {
            isInProgress = in.readByte() != 0;
            hasTabs = in.readByte() != 0;
            hasPages = in.readByte() != 0;
            useTowPane = in.readByte() != 0;
            hasMiniDrawer = in.readByte() != 0;
            hasForceSinglePanel = in.readByte() != 0;
            hasFab = in.readByte() != 0;
            hasSearchBar = in.readByte() != 0;
            hasScrollingHeader = in.readByte() != 0;
            searchQuery = in.readString();
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            dest.writeByte((byte) (isInProgress ? 1 : 0));
            dest.writeByte((byte) (hasTabs ? 1 : 0));
            dest.writeByte((byte) (hasPages ? 1 : 0));
            dest.writeByte((byte) (useTowPane ? 1 : 0));
            dest.writeByte((byte) (hasMiniDrawer ? 1 : 0));
            dest.writeByte((byte) (hasForceSinglePanel ? 1 : 0));
            dest.writeByte((byte) (hasFab ? 1 : 0));
            dest.writeByte((byte) (hasSearchBar ? 1 : 0));
            dest.writeByte((byte) (hasScrollingHeader ? 1 : 0));
            dest.writeString(searchQuery);
        }

        @Override
        public int describeContents() {
            return 0;
        }

        public static final Creator<Model> CREATOR = new Creator<Model>() {
            @Override
            public Model createFromParcel(Parcel in) {
                return new Model(in);
            }

            @Override
            public Model[] newArray(int size) {
                return new Model[size];
            }
        };
    }

    private Handler mUiHandler;

    private Model mModel = new Model();
    private final EventHandlers mHandlers = new EventHandlers(this);
    private ViewPager2 mViewPager;
    private TabLayoutMediator mTabLayoutMediator;
    private TabLayout.OnTabSelectedListener mOnTabSelectedListener;
    private boolean mHasStateSaved;
    private OnFabPressedListener mOnFabPressedListener;
    private final Set<Fragment> mRefreshingFragments = new HashSet<>();

    private MenuProvider mSectionMenuProvider;
    private View.OnClickListener mSectionPickerListener;

    private AlertDialog mDialog;

    private MiniDrawerLayout mMiniDrawerLayout;

    public abstract DrawerLayout getDrawerLayout();

    public abstract ContentBinding getContentBinding();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Handle the back navigation, or let the activity do the default one
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!performBackNavigation()) {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    setEnabled(true);
                }
            }
        });
        AndroidHelper.configureTaskDescription(this);
        mUiHandler = new Handler(Looper.getMainLooper());

        // Update the progress when the displayed fragment changes
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
            @Override
            public void onFragmentResumed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                updateInProgressStatus();
            }

            @Override
            public void onFragmentPaused(@NonNull FragmentManager fm, @NonNull Fragment f) {
                updateInProgressStatus();
            }

            @Override
            public void onFragmentViewDestroyed(@NonNull FragmentManager fm, @NonNull Fragment f) {
                mRefreshingFragments.remove(f);
                updateInProgressStatus();
            }
        }, true);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (mDialog != null) {
            mDialog.dismiss();
            mDialog = null;
        }
    }

    protected void setupActivity() {
        mMiniDrawerLayout = getContentBinding().getRoot().findViewById(R.id.mini_drawer_layout);
        if (mMiniDrawerLayout != null) {
            // Disable drawer elevation to match AppBarLayout
            View v = getContentBinding().getRoot().findViewById(R.id.drawer_navigation_view);
            ViewCompat.setElevation(v, 0);
        }

        setSupportActionBar(getContentBinding().toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeButtonEnabled(true);

            setupDrawer();
            configureOptionsDrawer();
        }

        getContentBinding().setHandlers(mHandlers);
    }

    /** Shows the search pill in the toolbar. The title could be moved below the toolbar */
    protected void setupSearchBar() {
        mModel.hasSearchBar = true;
        setupScrollingHeader();
        if (getContentBinding().sectionHeader != null) {
            getContentBinding().toolbar.setContentInsetStartWithNavigation(0);
            if (getSupportActionBar() != null) {
                getSupportActionBar().setDisplayShowTitleEnabled(false);
            }
        }
    }

    /** The query of the page, that is displayed in the search pill and can be edited there */
    protected void setSearchQuery(@Nullable String query) {
        mModel.searchQuery = query;
        getContentBinding().setModel(mModel);
    }

    /** Creates again the actions of the page */
    protected void invalidateSectionMenu() {
        if (mSectionMenuProvider == null) {
            invalidateOptionsMenu();
            return;
        }
        final ActionMenuView actions = getContentBinding().sectionActions;
        actions.getMenu().clear();
        mSectionMenuProvider.onCreateMenu(actions.getMenu(), getMenuInflater());
        updateRepositoryName();
    }

    /** Adds the actions of a page next to its title, or to the toolbar if it has the title */
    public void addSectionMenuProvider(MenuProvider provider, LifecycleOwner owner) {
        final ActionMenuView actions = getContentBinding().sectionActions;
        if (!mModel.hasSearchBar || actions == null) {
            // The search only pauses the activity, and the actions must not move meanwhile
            addMenuProvider(provider, owner, Lifecycle.State.STARTED);
            return;
        }

        actions.getMenu().clear();
        provider.onCreateMenu(actions.getMenu(), getMenuInflater());
        actions.setOnMenuItemClickListener(provider::onMenuItemSelected);
        updateRepositoryName();
        mSectionMenuProvider = provider;
        owner.getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull LifecycleOwner lifecycleOwner) {
                // Other page could already have added its actions
                if (mSectionMenuProvider == provider) {
                    actions.getMenu().clear();
                    mSectionMenuProvider = null;
                    updateRepositoryName();
                }
            }
        });
    }

    /** Only displays the logo of the server if there is no room for its name */
    protected void updateRepositoryName() {
        final View header = getContentBinding().sectionHeader;
        if (header == null) {
            return;
        }

        // The buttons don't have their icon until they are laid out, so their width isn't
        // known before
        header.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                header.getViewTreeObserver().removeOnPreDrawListener(this);
                final View name = getContentBinding().repositoryName;
                final int visibility = name.getVisibility();
                setRepositoryNameVisible(true);
                setRepositoryNameVisible(hasRoomForRepositoryName(header));
                // Don't draw the header until it has its final layout
                return name.getVisibility() == visibility;
            }
        });
        header.invalidate();
    }

    private boolean hasRoomForRepositoryName(View header) {
        final View pill = getContentBinding().repositoryPill;
        final View actions = getContentBinding().sectionActions;
        final View title = (View) getContentBinding().sectionTitle.getParent();
        final int spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        pill.measure(spec, spec);
        actions.measure(spec, spec);
        title.measure(spec, spec);
        header.requestLayout();
        return header.getPaddingStart() + title.getMeasuredWidth() + getOuterWidth(pill)
                + getOuterWidth(actions) + header.getPaddingEnd() <= header.getWidth();
    }

    private static int getOuterWidth(View view) {
        final ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        return view.getMeasuredWidth() + params.getMarginStart() + params.getMarginEnd();
    }

    private void setRepositoryNameVisible(boolean visible) {
        final View pill = getContentBinding().repositoryPill;
        getContentBinding().repositoryName.setVisibility(visible ? View.VISIBLE : View.GONE);
        pill.setPaddingRelative(pill.getPaddingStart(), pill.getPaddingTop(),
                visible ? getResources().getDimensionPixelSize(R.dimen.repository_pill_padding_end)
                        : pill.getPaddingStart(), pill.getPaddingBottom());
    }

    /**
     * Displays the subtitle as a button that lets the user choose the content of the page.
     *
     * @return false if the title is in the toolbar, that has no room for the button
     */
    public boolean setSectionPicker(View.OnClickListener listener, LifecycleOwner owner) {
        final View picker = getContentBinding().sectionPicker;
        if (!mModel.hasSearchBar || picker == null) {
            return false;
        }

        mSectionPickerListener = listener;
        picker.setOnClickListener(listener);
        updateSectionSubtitle();
        owner.getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull LifecycleOwner lifecycleOwner) {
                // Other page could already have set its own
                if (mSectionPickerListener == listener) {
                    mSectionPickerListener = null;
                    updateSectionSubtitle();
                }
            }
        });
        return true;
    }

    private void updateSectionSubtitle() {
        final TextView subtitle = getContentBinding().sectionSubtitle;
        final TextView picker = getContentBinding().sectionPicker;
        if (subtitle == null || picker == null) {
            return;
        }
        final boolean hasText = !TextUtils.isEmpty(subtitle.getText());
        final boolean hasPicker = mSectionPickerListener != null;
        picker.setText(subtitle.getText());
        picker.setVisibility(hasText && hasPicker ? View.VISIBLE : View.GONE);
        subtitle.setVisibility(hasText && !hasPicker ? View.VISIBLE : View.GONE);
        updateRepositoryName();
    }

    /** Scrolls the whole header away with the list, that is displayed behind the status bar */
    protected void setupScrollingHeader() {
        mModel.hasScrollingHeader = true;
        getContentBinding().setModel(mModel);
    }

    public boolean hasScrollingHeader() {
        return mModel.hasScrollingHeader;
    }

    public boolean hasSearchBar() {
        return mModel.hasSearchBar;
    }

    private void setupDrawer() {
        if (mMiniDrawerLayout != null && mModel.useTowPane) {
            configureMiniDrawer();
        } else {
            configureFullDrawer();
        }
    }

    public void setupFab(OnFabPressedListener cb) {
        final Account account = Preferences.getAccount(this);
        mOnFabPressedListener = cb;
        mModel.hasFab = account != null && account.hasAuthenticatedAccessMode()
                && mOnFabPressedListener != null;
        if (!mModel.hasFab) {
            getContentBinding().fab.hide();
        } else {
            getContentBinding().fab.show();
        }
        getContentBinding().setModel(mModel);
    }

    public void registerFabWithRecyclerView(RecyclerView view) {
        final Account mAccount = Preferences.getAccount(BaseActivity.this);
        if (mAccount != null && mAccount.hasAuthenticatedAccessMode()) {
            view.addOnScrollListener(new RecyclerView.OnScrollListener() {
                final ScrollAwareFloatingActionButtonBehavior mBehavior =
                        new ScrollAwareFloatingActionButtonBehavior(BaseActivity.this, null);

                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    if (mOnFabPressedListener != null) {
                        int[] consumed = new int[2];
                        mBehavior.onNestedScroll(getContentBinding().pageContentLayout,
                                getContentBinding().fab, view, dx, dy, 0, 0, -1, consumed);
                    }
                }
            });
        }
    }

    private void configureMiniDrawer() {
        if (getDrawerLayout() != null) {
            mModel.hasMiniDrawer = true;

            ActionBarDrawerToggle drawerToggle = new ActionBarDrawerToggle(
                    this, getDrawerLayout(), getContentBinding().toolbar, 0, 0);
            getDrawerLayout().addDrawerListener(drawerToggle);
            getContentBinding().drawerLayout.setDrawerLockMode(
                    DrawerLayout.LOCK_MODE_LOCKED_CLOSED,
                    GravityCompat.START);
            drawerToggle.syncState();
            getContentBinding().toolbar.setNavigationOnClickListener(view -> {
                if (mMiniDrawerLayout.isOpen()) {
                    mMiniDrawerLayout.closePane();
                } else {
                    mMiniDrawerLayout.openPane();
                }
            });
            mMiniDrawerLayout.closePane();
            getContentBinding().drawerNavigationView.configureWithMiniDrawer(mMiniDrawerLayout);

        } else {
            // Don't use mini drawer
            mModel.hasMiniDrawer = false;
        }
        getContentBinding().setModel(mModel);
    }

    MiniDrawerLayout getMiniDrawerLayout() {
        return mMiniDrawerLayout;
    }

    private void configureFullDrawer() {
        if (getDrawerLayout() != null) {
            ActionBarDrawerToggle drawerToggle = new ActionBarDrawerToggle(
                    this, getDrawerLayout(), getContentBinding().toolbar, 0, 0);
            getDrawerLayout().addDrawerListener(drawerToggle);
            getDrawerLayout().setDrawerLockMode(
                    DrawerLayout.LOCK_MODE_UNLOCKED,
                    GravityCompat.START);
            drawerToggle.syncState();
        } else {
            if (!(getContentBinding().drawerLayout.getParent() instanceof MiniDrawerLayout)) {
                getContentBinding().drawerLayout.setDrawerLockMode(
                        DrawerLayout.LOCK_MODE_LOCKED_CLOSED,
                        GravityCompat.START);
            }
            if (mModel.hasForceSinglePanel) {
                // Someones is requesting a single panel in a multipanel layout
                // Just hide the multipanel
                mModel.hasMiniDrawer = false;
            }
        }
    }

    private void configureOptionsDrawer() {
        // Options is open/closed programmatically
        getContentBinding().drawerLayout.setDrawerLockMode(
                DrawerLayout.LOCK_MODE_LOCKED_CLOSED,
                GravityCompat.END);

        // Listen for options close
        getContentBinding().drawerLayout.addDrawerListener(new DrawerLayout.DrawerListener() {
            @Override
            public void onDrawerSlide(@NonNull View drawerView, float slideOffset) {

            }

            @Override
            public void onDrawerOpened(@NonNull View drawerView) {

            }

            @Override
            public void onDrawerClosed(@NonNull View drawerView) {
                if (getContentBinding().drawerOptionsView == drawerView) {
                    getContentBinding().drawerLayout.setDrawerLockMode(
                            DrawerLayout.LOCK_MODE_LOCKED_CLOSED,
                            GravityCompat.END);
                }
            }

            @Override
            public void onDrawerStateChanged(int newState) {

            }
        });
    }

    public boolean hasStateSaved() {
        return mHasStateSaved;
    }

    public void setUseTwoPanel(boolean useTwoPanel) {
        mModel.useTowPane = useTwoPanel;
        getContentBinding().setModel(mModel);
    }

    public boolean isUsingTwoPanel() {
        return mModel.useTowPane;
    }

    public void setForceSinglePanel(boolean singlePanel) {
        mModel.hasForceSinglePanel = singlePanel;
        getContentBinding().setModel(mModel);
    }

    public void invalidateTabs() {
        mModel.hasPages = false;
        mModel.hasTabs = false;
        detachTabs();
        getContentBinding().setModel(mModel);
    }

    private void detachTabs() {
        if (mTabLayoutMediator != null) {
            mTabLayoutMediator.detach();
            mTabLayoutMediator = null;
        }
        if (mOnTabSelectedListener != null) {
            getContentBinding().tabs.removeOnTabSelectedListener(mOnTabSelectedListener);
            mOnTabSelectedListener = null;
        }
        mViewPager = null;
    }

    public void configureTabs(ViewPager2 viewPager, PageFragmentAdapter adapter,
            boolean fixedMode) {
        detachTabs();
        mViewPager = viewPager;
        mModel.hasPages = false;
        mModel.hasTabs = true;
        getContentBinding().tabs.setTabMode(
                fixedMode ? TabLayout.MODE_FIXED : TabLayout.MODE_SCROLLABLE);
        mTabLayoutMediator = new TabLayoutMediator(getContentBinding().tabs, viewPager,
                (tab, position) -> tab.setText(adapter.getPageTitle(position)));
        mTabLayoutMediator.attach();
        mOnTabSelectedListener = new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (mViewPager == null) {
                    return;
                }
                PageFragmentAdapter currentAdapter =
                        (PageFragmentAdapter) mViewPager.getAdapter();
                if (currentAdapter != null) {
                    Fragment fragment = currentAdapter.getCachedFragment(tab.getPosition());
                    if (fragment instanceof SelectableFragment) {
                        mUiHandler.post(((SelectableFragment) fragment)::onFragmentSelected);
                    }
                }

                // Show the header and the fab if necessary. The new page could be too short to
                // scroll them back.
                expandHeader();
                showFab();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        };
        getContentBinding().tabs.addOnTabSelectedListener(mOnTabSelectedListener);
        getContentBinding().setModel(mModel);
    }

    public void invalidatePages() {
        detachTabs();
        mModel.hasPages = false;
        mModel.hasTabs = false;
        getContentBinding().pagerController.listenOn(null).with(null);
        getContentBinding().setModel(mModel);
    }

    protected void expandHeader() {
        getContentBinding().appBar.setExpanded(true, true);
    }

    /** Displays again what was hidden when the list was scrolled down */
    public void onScrollToTop() {
        expandHeader();
        showFab();
    }

    private void showFab() {
        final Account account = Preferences.getAccount(this);
        if (account != null && account.hasAuthenticatedAccessMode()
                && mOnFabPressedListener != null) {
            getContentBinding().fab.show();
        }
    }

    public void configurePages(PagerControllerAdapter adapter, OnPageSelectionListener cb) {
        detachTabs();
        mModel.hasPages = true;
        mModel.hasTabs = false;
        getContentBinding().pagerController
                .listenOn((position, fromUser) -> {
                    if (getSupportActionBar() != null) {
                        setSafeActionBarSubtitle(
                                position == PagerControllerLayout.INVALID_PAGE
                                        ? null : adapter.getPageTitle(position));

                        if (cb != null) {
                            cb.onPageSelected(position, fromUser);
                        }
                    }
                })
                .with(adapter);
        getContentBinding().setModel(mModel);
    }

    public void configureOptionsMenu(@MenuRes int menu, OnDrawerNavigationItemSelectedListener cb) {
        if (menu != 0) {
            getOptionsMenu().inflateMenu(menu);
            getOptionsMenu().setDrawerNavigationItemSelectedListener(cb);
        }
    }

    public void configureOptionsTitle(String title) {
        TextView tv = getContentBinding().drawerOptionsView
                .getHeaderView(0).findViewById(R.id.options_title);
        tv.setText(title);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            switch(event.getKeyCode()) {
                case KeyEvent.KEYCODE_MENU:
                    if (getContentBinding().drawerLayout != null &&
                            getContentBinding().drawerLayout.getDrawerLockMode(
                                    GravityCompat.START) != DrawerLayout.LOCK_MODE_LOCKED_CLOSED) {
                        if (getContentBinding().drawerLayout.isDrawerOpen(GravityCompat.START)) {
                            getContentBinding().drawerLayout.closeDrawer(GravityCompat.START);
                        } else {
                            getContentBinding().drawerLayout.openDrawer(GravityCompat.START);
                        }
                        return true;
                    } else if (getOptionsMenu() != null && getOptionsMenu().getMenu() != null
                            && getOptionsMenu().getMenu().size() > 0) {
                        if (getContentBinding().drawerLayout.isDrawerOpen(GravityCompat.END)) {
                            closeOptionsDrawer();
                        } else {
                            openOptionsDrawer();
                        }
                        return true;
                    }
                    break;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch(keyCode) {
            case KeyEvent.KEYCODE_MENU:
                if (getContentBinding().drawerLayout != null &&
                        getContentBinding().drawerLayout.getDrawerLockMode(
                                GravityCompat.START) != DrawerLayout.LOCK_MODE_LOCKED_CLOSED) {
                    if (getContentBinding().drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        getContentBinding().drawerLayout.closeDrawer(GravityCompat.START);
                    } else {
                        getContentBinding().drawerLayout.openDrawer(GravityCompat.START);
                    }
                    return true;
                } else if (getOptionsMenu() != null && getOptionsMenu().getMenu() != null
                        && getOptionsMenu().getMenu().size() > 0) {
                    if (getContentBinding().drawerLayout.isDrawerOpen(GravityCompat.END)) {
                        closeOptionsDrawer();
                    } else {
                        openOptionsDrawer();
                    }
                    return true;
                }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onResume() {
        super.onResume();
        mHasStateSaved = false;
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedState) {
        if (savedState != null) {
            super.onRestoreInstanceState(savedState);
            mModel = BundleCompat.getParcelable(savedState, getClass().getSimpleName()
                    + "_base_activity_model", Model.class);
        }
        mHasStateSaved = false;

        // We need to restore drawer layout lock state
        if (getContentBinding() != null) {
            setupDrawer();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(getClass().getSimpleName()
                + "_base_activity_model", mModel);
        mHasStateSaved = true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch(item.getItemId()) {
            case android.R.id.home:
                boolean hasForceUp = getIntent().getBooleanExtra(Constants.EXTRA_HAS_FORCE_UP, false);
                return ActivityHelper.performFinishActivity(this, hasForceUp);
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    private boolean performBackNavigation() {
        if (getContentBinding() != null && getContentBinding().drawerLayout != null) {
            final DrawerLayout drawer = getContentBinding().drawerLayout;
            final DrawerNavigationView optionsView = getContentBinding().drawerOptionsView;
            final DrawerNavigationView navigationView = getContentBinding().drawerNavigationView;
            if (optionsView != null && drawer.isDrawerOpen(optionsView)) {
                closeOptionsDrawer();
                return true;
            }
            if (mMiniDrawerLayout == null && navigationView != null
                    && drawer.isDrawerOpen(navigationView)) {
                drawer.closeDrawer(navigationView);
                return true;
            } else if (mMiniDrawerLayout != null && mMiniDrawerLayout.isOpen()) {
                mMiniDrawerLayout.closePane();
                return true;
            }
        }
        return ActivityHelper.performFinishActivity(this, false);
    }

    public void showError(@StringRes int message) {
        AndroidHelper.showErrorSnackbar(this,
                getSnackBarTarget(getContentBinding().getRoot()), message);
    }

    public void showWarning(@StringRes int message) {
        AndroidHelper.showWarningSnackbar(this,
                getSnackBarTarget(getContentBinding().getRoot()), message);
    }

    private View getSnackBarTarget(View root) {
        View v = root.findViewById(R.id.page_content_layout);
        if (v instanceof CoordinatorLayout) {
            return v;
        }
        return root;
    }

    public void showToast(@StringRes int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    public void handleException(String tag, Throwable cause) {
        handleException(tag, cause, null);
    }

    public void handleException(String tag, Throwable cause,
            final EmptyState.EventHandlers emptyHandler) {
        int level = ExceptionHelper.exceptionToLevel(cause);
        int res = ExceptionHelper.exceptionToMessage(this, tag, cause);
        if (level == 0) {
            showError(res);
        } else {
            showWarning(res);
        }

        // Handle authentication denied
        if (ExceptionHelper.isAuthenticationException(cause)) {
            if (!ExceptionHelper.hasPreviousAuthenticationFailure(this)) {
                //  Handle Unauthorized exception
                ExceptionHelper.markAsAuthenticationFailure(this);
                Intent i = new Intent(BaseActivity.this, AuthorizationAccountSetupActivity.class);
                i.putExtra(ExceptionHelper.EXTRA_AUTHENTICATION_FAILURE, true);
                startActivity(i);
                return;
            }
        }

        // Handle SSL exceptions, so we can ask the user for temporary trust the server connection
        final Account account = Preferences.getAccount(this);
        if (account != null && emptyHandler != null
                && ExceptionHelper.isException(cause, SSLException.class)
                && (account.mRepository == null || !account.mRepository.mTrustAllCertificates)
                && !ModelHelper.hasTemporaryTrustAllCertificatesAccessRequested(account)) {
            // Ask the user for temporary access
            mDialog = new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.untrusted_connection_title)
                    .setMessage(R.string.untrusted_connection_message)
                    .setIcon(R.drawable.ic_warning)
                    .setPositiveButton(R.string.untrusted_connection_action_trust,
                            (dialogInterface, i) -> {
                        ModelHelper.setTemporaryTrustAllCertificatesAccessGrant(account, true);
                        emptyHandler.onRetry(null);
                    })
                    .setNegativeButton(R.string.untrusted_connection_action_no_trust,
                            (dialogInterface, i) ->
                                    ModelHelper.setTemporaryTrustAllCertificatesAccessGrant(
                                            account, false))
                    .setOnCancelListener(dialogInterface ->
                            ModelHelper.setTemporaryTrustAllCertificatesAccessGrant(
                                    account, false))
                    .setOnDismissListener(dialogInterface -> mDialog = null)
                    .create();
            mDialog.show();
        }
    }

    // Several fragments (e.g. the pages of a pager) could be loading at the same time, so only
    // show the progress of the ones that are displayed. The hidden pages aren't resumed.
    private void updateInProgressStatus() {
        boolean inProgress = false;
        for (Fragment fragment : mRefreshingFragments) {
            if (fragment.isResumed()) {
                inProgress = true;
                break;
            }
        }
        if (mModel.isInProgress != inProgress && getContentBinding() != null) {
            mModel.isInProgress = inProgress;
            getContentBinding().setModel(mModel);
        }
    }

    @Override
    public void onRefreshStart(Fragment from) {
        if (from != null) {
            mRefreshingFragments.add(from);
            updateInProgressStatus();
        }
    }

    @Override
    public <T> void onRefreshEnd(Fragment from, T result) {
        mRefreshingFragments.remove(from);
        updateInProgressStatus();
    }

    public void openOptionsDrawer() {
        if (!getContentBinding().drawerLayout.isDrawerOpen(getContentBinding().drawerOptionsView)) {
            getContentBinding().drawerLayout.setDrawerLockMode(
                    DrawerLayout.LOCK_MODE_UNLOCKED,
                    GravityCompat.END);
            getContentBinding().drawerLayout.openDrawer(getContentBinding().drawerOptionsView);
        }
    }

    public void closeOptionsDrawer() {
        if (getContentBinding().drawerLayout.isDrawerOpen(getContentBinding().drawerOptionsView)) {
            getContentBinding().drawerLayout.closeDrawer(getContentBinding().drawerOptionsView);
        }
        getContentBinding().drawerLayout.setDrawerLockMode(
                DrawerLayout.LOCK_MODE_LOCKED_CLOSED,
                GravityCompat.END);
    }

    public DrawerNavigationView getOptionsMenu() {
        return getContentBinding().drawerOptionsView;
    }

    public void setSafeActionBarTitle(CharSequence title, CharSequence subtitle) {
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        }
        if (getContentBinding().sectionTitle != null) {
            getContentBinding().sectionTitle.setText(title);
        }
        setSafeActionBarSubtitle(subtitle);
    }

    private void setSafeActionBarSubtitle(CharSequence subtitle) {
        if (getSupportActionBar() != null) {
            getSupportActionBar().setSubtitle(subtitle);
        }
        if (getContentBinding().sectionSubtitle != null) {
            getContentBinding().sectionSubtitle.setText(subtitle);
            updateSectionSubtitle();
        }
    }
}
