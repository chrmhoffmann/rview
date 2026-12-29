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

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.SubMenu;
import android.view.View;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.GravityCompat;
import androidx.core.view.MenuProvider;
import androidx.databinding.DataBindingUtil;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.core.os.BundleCompat;
import androidx.core.content.IntentCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.mikepenz.aboutlibraries.LibsBuilder;
import com.ruesga.rview.analytics.AnalyticsManagerImpl;
import com.ruesga.rview.databinding.ContentBinding;
import com.ruesga.rview.databinding.NavigationHeaderBinding;
import com.ruesga.rview.drawer.DrawerNavigationMenu;
import com.ruesga.rview.drawer.DrawerNavigationSubMenu;
import com.ruesga.rview.drawer.DrawerNavigationView;
import com.ruesga.rview.fragments.AccountMenuDialogFragment;
import com.ruesga.rview.fragments.ChangeListByFilterFragment;
import com.ruesga.rview.fragments.DashboardFragment;
import com.ruesga.rview.fragments.FollowingChangeListFragment;
import com.ruesga.rview.fragments.PageableFragment;
import com.ruesga.rview.fragments.ServerInfoDialogFragment;
import com.ruesga.rview.fragments.SetAccountStatusDialogFragment;
import com.ruesga.rview.fragments.StatsFragment;
import com.ruesga.rview.fragments.TrendingChangeListFragment;
import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.misc.ActivityHelper;
import com.ruesga.rview.misc.AndroidHelper;
import com.ruesga.rview.misc.CacheHelper;
import com.ruesga.rview.misc.Formatter;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.misc.NotificationsHelper;
import com.ruesga.rview.misc.RepositoryLogoHelper;
import com.ruesga.rview.misc.RviewImageHelper;
import com.ruesga.rview.misc.SerializationManager;
import com.ruesga.rview.misc.UriHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.model.CustomFilter;
import com.ruesga.rview.preferences.Constants;
import com.ruesga.rview.preferences.Preferences;
import com.ruesga.rview.providers.NotificationEntity;
import com.ruesga.rview.services.AccountStatusFetcherService;
import com.ruesga.rview.tasks.BackgroundTask;
import com.ruesga.rview.wizards.AuthorizationAccountSetupActivity;
import com.ruesga.rview.wizards.SetupAccountActivity;

import java.util.List;

import static com.ruesga.rview.preferences.Constants.MY_FILTERS_GROUP_BASE_ID;
import static com.ruesga.rview.preferences.Constants.OTHER_ACCOUNTS_GROUP_BASE_ID;

public class MainActivity extends ChangeListBaseActivity
        implements Reloadable, AccountMenuDialogFragment.OnAccountMenuListener {


    // Just ask once per process
    private static boolean sNotificationsPermissionRequested = false;

    private final ActivityResultLauncher<Intent> mWizardLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), this::onWizardResult);
    private final ActivityResultLauncher<Intent> mAccountSettingsLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    this::onAccountSettingsResult);
    // The notifications are just not shown if the user doesn't grant the permission
    private final ActivityResultLauncher<String> mNotificationsPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            });

    private static final String TAG = "MainActivity";


    private static final int MESSAGE_NAVIGATE_TO = 0;
    private static final int MESSAGE_DELETE_ACCOUNT = 1;

    @Keep
    public static class Model implements Parcelable {
        public String accountRepository;

        int currentNavigationItemId = INVALID_ITEM;
        String filterName;
        String filterQuery;
        int selectedChangeId = INVALID_ITEM;

        public Model() {
        }

        protected Model(Parcel in) {
            if (in.readInt() == 1) {
                accountRepository = in.readString();
            }
            currentNavigationItemId = in.readInt();
            if (in.readInt() == 1) {
                filterName = in.readString();
            }
            if (in.readInt() == 1) {
                filterQuery = in.readString();
            }
            selectedChangeId = in.readInt();
        }

        @Override
        public void writeToParcel(Parcel dest, int flags) {
            dest.writeInt(!TextUtils.isEmpty(accountRepository) ? 1 : 0);
            if (!TextUtils.isEmpty(accountRepository)) {
                dest.writeString(accountRepository);
            }
            dest.writeInt(currentNavigationItemId);
            dest.writeInt(!TextUtils.isEmpty(filterName) ? 1 : 0);
            if (!TextUtils.isEmpty(filterName)) {
                dest.writeString(filterName);
            }
            dest.writeInt(!TextUtils.isEmpty(filterQuery) ? 1 : 0);
            if (!TextUtils.isEmpty(filterQuery)) {
                dest.writeString(filterQuery);
            }
            dest.writeInt(selectedChangeId);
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

    private final Handler.Callback mMessenger = message -> {
        // Has the activity saved its state? Ignore any operation from here then.
        if (hasStateSaved()) {
            return true;
        }

        if (message.what == MESSAGE_NAVIGATE_TO) {
            performNavigateTo();
            return true;
        }
        if (message.what == MESSAGE_DELETE_ACCOUNT) {
            performDeleteAccount((String) message.obj);
        }
        return false;
    };

    private final BroadcastReceiver mAccountStatusChangedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mAccount != null && intent != null) {
                String account = intent.getStringExtra(AccountStatusFetcherService.EXTRA_ACCOUNT);
                if (mAccount.getAccountHash().equals(account)) {
                    mAccount = Preferences.getAccount(context);
                    setAnalyticsAccount(mAccount);
                    performUpdateNavigationDrawer();
                }
            }
        }
    };

    private ContentBinding mBinding;
    private NavigationHeaderBinding mHeaderDrawerBinding;

    private Model mModel;

    private Account mAccount;
    private List<Account> mAccounts;
    private List<CustomFilter> mCustomFilters;

    private Handler mUiHandler;

    private boolean mIsTwoPane;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        mUiHandler = new Handler(Looper.getMainLooper(), mMessenger);
        mIsTwoPane = getResources().getBoolean(R.bool.config_is_two_pane);

        super.onCreate(savedInstanceState);

        if (getIntent() != null) {
            // Set the account if requested and dismiss notifications for this account
            String accountId = getIntent().getStringExtra(Constants.EXTRA_ACCOUNT_HASH);
            if (!TextUtils.isEmpty(accountId)) {
                Preferences.setAccount(this, ModelHelper.getAccountFromHash(this, accountId));
                NotificationEntity.markAccountNotificationsAsRead(this, accountId);
                NotificationEntity.dismissAccountNotifications(this, accountId);
            }
        }

        mBinding = DataBindingUtil.setContentView(this, R.layout.content);

        if (savedInstanceState != null) {
            mModel = BundleCompat.getParcelable(savedInstanceState,
                    getClass().getSimpleName() + "_model", Model.class);
        }
        if (mModel == null) {
            mModel = new Model();
        }

        setupActivity();
        mBinding.toolbar.setTitleTextAppearance(
                this, R.style.TextAppearance_Rview_Toolbar_Title_Headline);
        setupSearchBar();
        loadAccounts();
        if (savedInstanceState == null) {
            launchAddAccountIfNeeded();
        }
        setupNavigationDrawer();
        setupAccountAction();
        updateAccountCustomFilters();

        IntentFilter filter = new IntentFilter();
        filter.addAction(AccountStatusFetcherService.ACCOUNT_STATUS_FETCHER_ACTION);
        AndroidHelper.registerLocalReceiver(this, mAccountStatusChangedReceiver, filter);
        if (mAccount != null) {
            fetchAccountStatus(mAccount);
            AnalyticsManagerImpl.instance().accountSelected(this, mAccount);
        }

        mHeaderDrawerBinding.setModel(mModel);

        if (mModel.filterName != null) {
            setSafeActionBarTitle(mModel.filterName, null);
            setSearchQuery(mModel.filterQuery);
        }

        int defaultMenu = Preferences.getAccountHomePageId(this, mAccount);
        if (savedInstanceState != null) {
            Fragment detailsFragment = getSupportFragmentManager().getFragment(
                    savedInstanceState, FRAGMENT_TAG_DETAILS);
            Fragment listFragment = getSupportFragmentManager().getFragment(
                    savedInstanceState, FRAGMENT_TAG_LIST);
            if (listFragment != null) {
                FragmentTransaction tx = getSupportFragmentManager().beginTransaction()
                        .setReorderingAllowed(false);
                tx.replace(R.id.content, listFragment, FRAGMENT_TAG_LIST);
                if (detailsFragment != null) {
                    tx.replace(R.id.details, detailsFragment, FRAGMENT_TAG_DETAILS);
                }
                tx.commit();

            } else {
                // Navigate to current item
                requestNavigateTo(mModel.currentNavigationItemId == INVALID_ITEM
                        ? defaultMenu : mModel.currentNavigationItemId, true, false);
            }
        } else {
            // Navigate to current item
            requestNavigateTo(mModel.currentNavigationItemId == INVALID_ITEM
                    ? defaultMenu : mModel.currentNavigationItemId, true, false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        // Unregister services
        AndroidHelper.unregisterLocalReceiver(this, mAccountStatusChangedReceiver);
    }

    @Override
    public void onResume() {
        super.onResume();

        updateAccountCustomFilters();
    }

    @Override
    public int getSelectedChangeId() {
        return mModel.selectedChangeId;
    }

    @Override
    public void onPause() {
        super.onPause();
        mUiHandler.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putParcelable(getClass().getSimpleName() + "_model", mModel);

        //Save the fragment's instance
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(FRAGMENT_TAG_LIST);
        if (fragment != null) {
            getSupportFragmentManager().putFragment(outState, FRAGMENT_TAG_LIST, fragment);
        }
        fragment = getSupportFragmentManager().findFragmentByTag(FRAGMENT_TAG_DETAILS);
        if (fragment != null) {
            getSupportFragmentManager().putFragment(outState, FRAGMENT_TAG_DETAILS, fragment);
        }
    }

    private void onWizardResult(ActivityResult result) {
        if (result.getResultCode() == RESULT_OK) {
            final Intent data = result.getData();
            if (data == null) {
                return;
            }
            // Save the account
            Account newAccount = IntentCompat.getParcelableExtra(data,
                    SetupAccountActivity.EXTRA_ACCOUNT, Account.class);
            if (newAccount == null) {
                return;
            }
            boolean accountExists = false;
            for (Account account : mAccounts) {
                // Current account
                if (account.isSameAs(newAccount)) {
                    accountExists = true;
                    break;
                }
            }

            if (!accountExists) {
                mAccount = newAccount;
                setAnalyticsAccount(mAccount);
                mAccounts = Preferences.addOrUpdateAccount(this, mAccount);
                Preferences.setAccount(this, mAccount);
                Formatter.refreshCachedPreferences(this);
                CacheHelper.createAccountCacheDir(this, mAccount);
                setupAccountUrlHandlingStatus(mAccount, true);
                downloadRepositoryLogo(mAccount);
                NotificationsHelper.createNotificationChannel(this, mAccount);
                AnalyticsManagerImpl.instance().accountEvent(this, mAccount, true);
            } else {
                showWarning(R.string.account_exists);
            }

            // Switch to the new account
            performAccountSwitch();
        } else {
            // If we don't have account, then close the activity.
            // Otherwise, do nothing
            if (Preferences.getAccount(this) == null) {
                finish();
            }
        }
    }

    private void onAccountSettingsResult(ActivityResult result) {
        // Refresh current view
        mAccount = Preferences.getAccount(this);
        setAnalyticsAccount(mAccount);
        if (mModel.currentNavigationItemId == INVALID_ITEM) {
            mModel.currentNavigationItemId = Preferences.getAccountHomePageId(this, mAccount);
        }
        Formatter.refreshCachedPreferences(this);
        updateRepositoryPill();
        performNavigateTo();
    }

    @Override
    public ContentBinding getContentBinding() {
        return mBinding;
    }

    @Override
    public DrawerLayout getDrawerLayout() {
        return mBinding.drawerLayout;
    }

    private void loadAccounts() {
        mAccount = Preferences.getAccount(this);
        setAnalyticsAccount(mAccount);
        mAccounts = Preferences.getAccounts(this);
        if (mAccount != null) {
            Formatter.refreshCachedPreferences(this);
        }
    }

    private void setupNavigationDrawer() {
        // Bind the header, in code rather than in layout so we can have access to
        // binding variables
        mHeaderDrawerBinding = DataBindingUtil.inflate(LayoutInflater.from(this),
                R.layout.navigation_header, mBinding.drawerNavigationView, false);
        mBinding.drawerNavigationView.addHeaderView(mHeaderDrawerBinding.getRoot());
        mBinding.drawerNavigationView.setOnMenuButtonClickListener(this::onNavigationMenuItemClick);

        // Listen for click events and select the current one
        mBinding.drawerNavigationView.setDrawerNavigationItemSelectedListener(item -> {
            requestNavigateTo(item.getItemId(), false, true);
            return true;
        });

        // Update the accounts and current account information
        if (mAccount != null) {
            updateCurrentAccountDrawerInfo();
            updateAccountCustomFilters();
        }
        syncNavigationDrawer();

        if (getMiniDrawerLayout() != null) {
            mHeaderDrawerBinding.header.setOnClickListener(v -> {
                if (getMiniDrawerLayout().isOpen()) {
                    getMiniDrawerLayout().closePane();
                } else {
                    getMiniDrawerLayout().openPane();
                }
            });
        }
    }

    private void syncNavigationDrawer() {
        performUpdateNavigationDrawer();

        // Sync the current selection status
        if (mModel.currentNavigationItemId != -1) {
            performSelectItem(mModel.currentNavigationItemId, true);
        }
    }

    private void requestNotificationsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !sNotificationsPermissionRequested
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            sNotificationsPermissionRequested = true;
            mNotificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private boolean hasAnyAccountNotificationsEnabled() {
        if (!getResources().getBoolean(R.bool.has_notifications_support)) {
            return false;
        }
        for (Account acct : Preferences.getAccounts(this)) {
            if (acct.hasNotificationsSupport()
                    && acct.hasAuthenticatedAccessMode()
                    && Preferences.isAccountNotificationsEnabled(this, acct)) {
                return true;
            }
        }
        return false;
    }

    private void performUpdateNavigationDrawer() {
        final boolean auth = mAccount != null && mAccount.hasAuthenticatedAccessMode();
        final boolean supportNotifications = mAccount != null && mAccount.hasNotificationsSupport()
                && Preferences.isAccountNotificationsEnabled(this, mAccount)
                && getResources().getBoolean(R.bool.has_notifications_support);
        if (supportNotifications || hasAnyAccountNotificationsEnabled()) {
            requestNotificationsPermission();
        }
        final Menu menu = mBinding.drawerNavigationView.getMenu();
        menu.setGroupVisible(R.id.category_my_menu, auth);
        // Drafts are removed from Api on 2.15+
        menu.findItem(R.id.menu_drafts).setVisible(auth
                && !ModelHelper.isEqualsOrGreaterVersionThan(mAccount, 2.15d));
        menu.setGroupVisible(R.id.category_my_filters,
                mCustomFilters != null && !mCustomFilters.isEmpty());
        mHeaderDrawerBinding.setModel(mModel);
    }

    private boolean performSelectItem(int itemId, boolean force) {
        final Menu menu = mBinding.drawerNavigationView.getMenu();
        final MenuItem item = menu.findItem(itemId);
        if (item != null) {
            boolean changed = itemId != mModel.currentNavigationItemId;
            mBinding.drawerNavigationView.setCheckedItem(item.getItemId());
            mModel.currentNavigationItemId = itemId;
            return force || changed;
        }
        return false;
    }

    private void requestNavigateTo(int itemId, boolean force, boolean async) {
        // Select the item
        final boolean navigate = performSelectItem(itemId, force);

        // Close the drawer
        if (mBinding.drawerLayout != null) {
            if (mBinding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                mBinding.drawerLayout.closeDrawer(GravityCompat.START, true);
                mBinding.drawerNavigationView.updateNavigationView();
            }
        }

        if (navigate) {
            if (async) {
                Message.obtain(mUiHandler, MESSAGE_NAVIGATE_TO).sendToTarget();
            } else {
                performNavigateTo();
            }
        }
    }

    @Override
    public void onAccountMenuSelected(Account account) {
        mAccount = account;
        setAnalyticsAccount(mAccount);
        performAccountSwitch();
    }

    @Override
    public void onAccountMenuDeleted(Account account) {
        requestAccountDeletion(account);
    }

    @Override
    public void onAccountMenuAction(int itemId) {
        if (itemId == R.id.menu_account_settings) {
            openAccountSettings();
        } else if (itemId == R.id.menu_account_notifications) {
            openAccountNotifications();
        } else if (itemId == R.id.menu_account_status) {
            openAccountStatusChooser();
        } else if (itemId == R.id.menu_account_stats) {
            openAccountStats();
        } else if (itemId == R.id.menu_account_server_info) {
            openAccountServerInfo();
        } else if (itemId == R.id.menu_account_password) {
            openAccountSetup();
        } else if (itemId == R.id.menu_drop_account) {
            requestAccountDeletion(mAccount);
        } else if (itemId == R.id.menu_add_account) {
            Intent i = new Intent(this, SetupAccountActivity.class);
            mWizardLauncher.launch(i);
        } else if (itemId == R.id.menu_share) {
            String action = getString(R.string.action_share);
            String title = getString(R.string.share_app_title);
            final String deepLink = getString(R.string.link_play_store, getPackageName());
            String text = getString(R.string.share_app_text, deepLink);
            ActivityHelper.share(this, action, title, text);
        } else if (itemId == R.id.menu_privacy) {
            final String link = getString(R.string.link_privacy);
            ActivityHelper.openUriInCustomTabs(this, link);
        } else if (itemId == R.id.menu_source_code) {
            final String repository = getString(R.string.link_source_code);
            ActivityHelper.openUriInCustomTabs(this, repository);
        } else if (itemId == R.id.menu_about) {
            openAboutScreen();
        }
    }

    // AboutLibraries 14.x deprecates View-based LibsBuilder in favor of Compose
    @SuppressWarnings("deprecation")
    private void openAboutScreen() {
        LibsBuilder builder = new LibsBuilder()
                .withAboutAppName(getString(R.string.app_name))
                .withAboutDescription(getString(R.string.app_description))
                .withAboutIconShown(true)
                .withActivityTitle(getString(R.string.menu_about))
                .withAboutVersionShown(true)
                .withLicenseShown(true);
        builder.start(this);
    }

    private void performNavigateTo() {
        final Menu menu = mBinding.drawerNavigationView.getMenu();
        final MenuItem item = menu.findItem(mModel.currentNavigationItemId);
        if (item == null || mAccount == null) {
            return;
        }

        final int itemId = item.getItemId();
        if (itemId == R.id.menu_trending) {
            openTrendingFragment();
        } else if (itemId == R.id.menu_following) {
            openFollowingFragment();
        } else if (itemId == R.id.menu_dashboard) {
            openDashboardFragment();
        } else {
            // Is a filter menu?
            mModel.filterQuery = getQueryFilterExpressionFromMenuItemId(item.getItemId());
            if (mModel.filterQuery != null) {
                mModel.filterName = item.getTitle().toString()
                        .split(DrawerNavigationView.SEPARATOR)[0];
                openFilterFragment(item.getItemId(), mModel.filterName, mModel.filterQuery);
            }
        }
    }

    @SuppressLint("RestrictedApi")
    private void updateAccountCustomFilters() {
        // Remove all custom filters and re-add them
        final DrawerNavigationMenu menu =
                (DrawerNavigationMenu) mBinding.drawerNavigationView.getMenu();
        int myFiltersGroupIndex = menu.findGroupIndex(R.id.category_my_filters);
        MenuItem group = menu.getItem(myFiltersGroupIndex);
        SubMenu myFiltersSubMenu = group.getSubMenu();
        int count = myFiltersSubMenu.size() - 1;
        for (int i = count; i >= 0; i--) {
            ((DrawerNavigationSubMenu)myFiltersSubMenu).removeItemAt(i);
        }

        mCustomFilters = Preferences.getAccountCustomFilters(this, mAccount);
        if (mCustomFilters != null) {
            int i = 0;
            for (CustomFilter filter : mCustomFilters) {
                int id = MY_FILTERS_GROUP_BASE_ID + i;
                String title = filter.mName
                        + DrawerNavigationView.SEPARATOR
                        + filter.mQuery.toString()
                        + DrawerNavigationView.SEPARATOR
                        + "ic_close";
                MenuItem item = myFiltersSubMenu.add(group.getGroupId(), id, Menu.NONE, title);
                item.setIcon(R.drawable.ic_filter);
                item.setCheckable(true);
                i++;
            }
        }

        menu.setGroupVisible(R.id.category_my_filters,
                mCustomFilters != null && !mCustomFilters.isEmpty());
        mBinding.drawerNavigationView.setCheckedItem(mModel.currentNavigationItemId);
    }

    private void updateCurrentAccountDrawerInfo() {
        mModel.accountRepository = mAccount.getRepositoryDisplayName();
        mHeaderDrawerBinding.setModel(mModel);
        mHeaderDrawerBinding.executePendingBindings();

        // Refresh the avatar of the toolbar
        invalidateMenu();
        updateRepositoryPill();
    }

    private void updateRepositoryPill() {
        // Only the layouts with the title below the toolbar have room for it
        if (mBinding.repositoryPill == null || mAccount == null) {
            return;
        }
        mBinding.repositoryName.setText(mAccount.getRepositoryDisplayName());
        mBinding.repositoryPill.setContentDescription(mAccount.getRepositoryDisplayName());
        RepositoryLogoHelper.bindLogo(this, mAccount, mBinding.repositoryLogo);
        mBinding.repositoryPill.setOnClickListener(v -> openAccountMenu());
        mBinding.repositoryPill.setVisibility(View.VISIBLE);
        updateRepositoryName();
    }

    private void downloadRepositoryLogo(final Account account) {
        final Context context = getApplicationContext();
        if (!RepositoryLogoHelper.needsDownload(context, account)) {
            return;
        }
        new BackgroundTask<Boolean>() {
            @Override
            protected Boolean doInBackground() {
                return RepositoryLogoHelper.downloadLogo(context, account);
            }

            @Override
            protected void onPostExecute(Boolean downloaded) {
                if (downloaded && !isDestroyed()) {
                    updateRepositoryPill();
                }
            }
        }.execute();
    }

    private void setupAccountAction() {
        addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                if (mAccount == null) {
                    return;
                }
                inflater.inflate(R.menu.account_menu, menu);
                final View action = menu.findItem(R.id.menu_account).getActionView();
                if (action == null) {
                    return;
                }
                action.setContentDescription(getString(R.string.account_details));
                action.setOnClickListener(v -> openAccountMenu());
                RviewImageHelper.bindAvatar(MainActivity.this, mAccount.mAccount,
                        action.findViewById(R.id.account_action_avatar),
                        RviewImageHelper.getDefaultAvatar(
                                MainActivity.this, R.color.md_secondary));
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                return false;
            }
        });
    }

    private void openAccountMenu() {
        if (hasStateSaved()
                || getSupportFragmentManager().findFragmentByTag(AccountMenuDialogFragment.TAG) != null) {
            return;
        }
        AccountMenuDialogFragment.newInstance().show(
                getSupportFragmentManager(), AccountMenuDialogFragment.TAG);
    }

    private void performAccountSwitch() {
        // Check that we are in a valid status before update the ui
        if (mAccount == null) {
            if (mAccounts.size() == 0) {
                return;
            }

            // Use the first one account
            mAccount = mAccounts.get(0);
            setAnalyticsAccount(mAccount);
        }
        Preferences.setAccount(this, mAccount);
        Formatter.refreshCachedPreferences(this);
        fetchAccountStatus(mAccount);
        AnalyticsManagerImpl.instance().accountSelected(this, mAccount);

        // Refresh the ui
        updateCurrentAccountDrawerInfo();
        updateAccountCustomFilters();
        syncNavigationDrawer();

        // And navigate to the default menu
        requestNavigateTo(Preferences.getAccountHomePageId(this, mAccount), true, true);
    }

    private void requestAccountDeletion(final Account account) {
        if (account == null) {
            return;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.account_deletion_title)
                .setMessage(R.string.account_deletion_message)
                .setPositiveButton(R.string.action_delete, (dialogInterface, i) ->
                        Message.obtain(mUiHandler, MESSAGE_DELETE_ACCOUNT, account.getAccountHash())
                                .sendToTarget())
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.show();
    }

    @SuppressWarnings("Convert2streamapi")
    private void performDeleteAccount(String accountHash) {
        List<Account> accounts = Preferences.getAccounts(this);
        for (Account acct : accounts) {
            if (acct.getAccountHash().equals(accountHash)) {
                boolean currentAccount = mAccount != null &&
                        mAccount.getAccountHash().equals(acct.getAccountHash());
                if (currentAccount) {
                    AnalyticsManagerImpl.instance().accountEvent(this, mAccount, false);
                    performDeleteAccount(mAccount, true);
                } else {
                    AnalyticsManagerImpl.instance().accountEvent(this, acct, false);
                    performDeleteAccount(acct, false);
                }

                // Close the drawer
                if (mBinding.drawerLayout != null) {
                    if (mBinding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                        mBinding.drawerLayout.closeDrawer(GravityCompat.START, true);
                        mBinding.drawerNavigationView.updateNavigationView();
                    }
                }
                break;
            }
        }
    }

    private void performDeleteAccount(Account acct, boolean isCurrent) {
        // Remove the account
        boolean accountDeleted = false;
        int count = mAccounts.size();
        for (int i = 0; i < count; i++) {
            Account account = mAccounts.get(i);
            if (account.isSameAs(acct)) {
                accountDeleted = true;
                mAccounts.remove(i);
                break;
            }
        }

        if (!accountDeleted) {
            showError(R.string.account_deletion_confirm_message);
            return;
        }

        // Remove the account
        Preferences.removeAccount(this, acct);
        if (isCurrent) {
            Preferences.setAccount(this, null);
        }
        Formatter.refreshCachedPreferences(this);
        Preferences.removeAccountPreferences(this, acct);
        CacheHelper.removeAccountCacheDir(this, acct);
        RepositoryLogoHelper.removeLogo(this, acct);
        NotificationEntity.deleteAccountNotifications(this, acct.getAccountHash());
        NotificationsHelper.deleteNotificationChannel(this, acct);

        // Unregister the url handling for this repository if no other account for the
        // same repository is active
        if (ModelHelper.canAccountHandleUrls(this, acct)) {
            boolean unregisterUrlHandler = true;
            List<Account> accounts = Preferences.getAccounts(getApplicationContext());
            for (Account account : accounts) {
                if (UriHelper.sanitizeEndpoint(acct.mRepository.mUrl).equals(
                            UriHelper.sanitizeEndpoint(account.mRepository.mUrl))) {
                    unregisterUrlHandler = false;
                    break;
                }
            }
            if (unregisterUrlHandler) {
                ModelHelper.setAccountUrlHandlingStatus(getApplicationContext(), acct, false);
            }
        }

        // Show message
        Snackbar.make(mBinding.getRoot(), R.string.account_deletion_confirm_message,
                Snackbar.LENGTH_SHORT).show();

        if (isCurrent) {
            mAccount = null;
            setAnalyticsAccount(null);

            performAccountSwitch();

            // Have any account? No, then launch setup account wizard
            launchAddAccountIfNeeded();
        }
    }

    private void openAccountSetup() {
        mUiHandler.post(() -> {
            if (mAccount != null) {
                Intent i = new Intent(this, AuthorizationAccountSetupActivity.class);
                startActivity(i);
            }
        });
    }

    private void openAccountSettings() {
        mUiHandler.post(() -> {
            if (mAccount != null) {
                Intent i = new Intent(MainActivity.this, AccountSettingsActivity.class);
                mAccountSettingsLauncher.launch(i);
            }
        });
    }

    private void openAccountNotifications() {
        mUiHandler.post(() -> {
            if (mAccount != null) {
                Intent i = new Intent(MainActivity.this, NotificationsActivity.class);
                i.putExtra(Constants.EXTRA_ACCOUNT_HASH, mAccount.getAccountHash());
                i.putExtra(Constants.EXTRA_HAS_PARENT, false);
                startActivity(i);
            }
        });
    }

    private void openAccountStatusChooser() {
        mUiHandler.post(() -> {
            if (mAccount != null) {
                SetAccountStatusDialogFragment fragment = SetAccountStatusDialogFragment.newInstance();
                fragment.show(getSupportFragmentManager(), SetAccountStatusDialogFragment.TAG);
            }
        });

    }

    private void openAccountStats() {
        mUiHandler.post(() -> {
            if (mAccount != null) {
                ChangeQuery filter = new ChangeQuery().owner(
                        ModelHelper.getSafeAccountOwner(mAccount.mAccount));
                String title = getString(R.string.account_details);
                String displayName = ModelHelper.getAccountDisplayName(mAccount.mAccount);
                String extra = SerializationManager.getInstance().toJson(mAccount.mAccount);
                ActivityHelper.openStatsActivity(
                        this, title, displayName, StatsFragment.ACCOUNT_STATS,
                        String.valueOf(mAccount.mAccount.accountId), filter, extra);
            }
        });
    }

    private void openAccountServerInfo() {
        mUiHandler.post(() -> {
            if (mAccount != null) {
                ServerInfoDialogFragment fragment = ServerInfoDialogFragment.newInstance();
                fragment.show(getSupportFragmentManager(), ServerInfoDialogFragment.TAG);
            }
        });
    }

    private void openDashboardFragment() {
        mModel.filterName = getString(R.string.menu_dashboard);
        mModel.filterQuery = null;

        Fragment newFragment = DashboardFragment.newInstance();
        openFragment(-1, getString(R.string.menu_dashboard), null, newFragment);
    }

    private void openTrendingFragment() {
        mModel.filterName = getString(R.string.menu_trending);
        mModel.filterQuery = null;

        Fragment newFragment = TrendingChangeListFragment.newInstance();
        openFragment(-1, getString(R.string.menu_trending), null, newFragment);
    }

    private void openFollowingFragment() {
        mModel.filterName = getString(R.string.menu_following);
        mModel.filterQuery = null;

        Fragment newFragment = FollowingChangeListFragment.newInstance();
        openFragment(-1, getString(R.string.menu_following), null, newFragment);
    }

    private void openFilterFragment(int id, CharSequence title, String filter) {
        Fragment newFragment = ChangeListByFilterFragment.newInstance(filter, false, true, true);
        openFragment(id, title, filter, newFragment);
    }

    private void openFragment(int id, CharSequence title, String filter, Fragment fragment) {
        // Setup the title and tabs
        invalidateTabs();
        setSafeActionBarTitle(title, null);
        setSearchQuery(filter);
        // It could be scrolled out, and the new page could be too short to scroll it back
        mBinding.appBar.setExpanded(true, false);

        // Open the filter fragment
        mModel.selectedChangeId = INVALID_ITEM;
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(false);
        Fragment oldFragment = getSupportFragmentManager().findFragmentByTag(FRAGMENT_TAG_LIST);
        if (oldFragment != null) {
            tx.remove(oldFragment);
        }
        oldFragment = getSupportFragmentManager().findFragmentByTag(FRAGMENT_TAG_DETAILS);
        if (oldFragment != null) {
            tx.remove(oldFragment);
        }
        tx.replace(R.id.content, fragment, FRAGMENT_TAG_LIST).commit();

        // Select the drawer item
        if (id > 0) {
            mBinding.drawerNavigationView.setCheckedItem(id);
            mModel.currentNavigationItemId = id;
        }
    }

    private void onNavigationMenuItemClick(int menuId) {
        if (mCustomFilters != null &&
                menuId >= MY_FILTERS_GROUP_BASE_ID && menuId < OTHER_ACCOUNTS_GROUP_BASE_ID) {
            performDeleteCustomFilter(menuId);
        }
    }

    private void performDeleteCustomFilter(int menuId) {
        CustomFilter filter = mCustomFilters.get(menuId - MY_FILTERS_GROUP_BASE_ID);
        mCustomFilters.remove(filter);
        Preferences.setAccountCustomFilters(this, mAccount, mCustomFilters);

        if (mModel.currentNavigationItemId == menuId) {
            int defaultMenu = Preferences.getAccountHomePageId(this, mAccount);
            requestNavigateTo(defaultMenu, true, true);
        }
        updateAccountCustomFilters();
    }

    private boolean launchAddAccountIfNeeded() {
        if (mAccount == null) {
            Intent i = new Intent(this, SetupAccountActivity.class);
            mWizardLauncher.launch(i);
            return true;
        }
        return false;
    }

    private String getQueryFilterExpressionFromMenuItemId(int itemId) {
        // Custom filters
        if (mCustomFilters != null &&
                itemId >= MY_FILTERS_GROUP_BASE_ID && itemId <= OTHER_ACCOUNTS_GROUP_BASE_ID) {
            int filterIndex = itemId - MY_FILTERS_GROUP_BASE_ID;
            CustomFilter customFilter = mCustomFilters.get(filterIndex);
            return customFilter.mQuery.toString();
        }

        // Predefined filters
        String[] names = getResources().getStringArray(R.array.query_filters_ids_names);
        String[] filters = getResources().getStringArray(R.array.query_filters_values);
        int count = names.length;
        for (int i = 0; i < count; i++) {
            int id = Preferences.getMenuItemIdByName(names[i]);
            if (itemId == id) {
                return filters[i];
            }
        }

        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> void onRefreshEnd(Fragment from, T result) {
        super.onRefreshEnd(from, result);
        if (result == null) {
            return;
        }

        if (mIsTwoPane && result instanceof List) {
            Fragment current = getSupportFragmentManager().findFragmentByTag(
                    FRAGMENT_TAG_LIST);
            if (current instanceof PageableFragment) {
                current = ((PageableFragment) current).getCurrentFragment();
                if (current != null && !current.equals(from)) {
                    // This is not the visible fragment. ignore its results
                    return;
                }
            } else {
                if (!current.equals(from)) {
                    // This is not the visible fragment. ignore its results
                    return;
                }
            }

            List<ChangeInfo> changes = (List<ChangeInfo>) result;
            if (!changes.isEmpty() && mModel.selectedChangeId == INVALID_ITEM) {
                onChangeItemSelected(changes.get(0).legacyChangeId);
            }
        } else if (result instanceof ChangeInfo) {
            mModel.selectedChangeId = ((ChangeInfo) result).legacyChangeId;
        }
    }

    private void setupAccountUrlHandlingStatus(Account account, boolean status) {
        Preferences.setAccountHandleLinks(this, account, status);
        if (ModelHelper.canAccountHandleUrls(getApplicationContext(), account)) {
            ModelHelper.setAccountUrlHandlingStatus(getApplicationContext(), account, status);
        }
    }

    private void fetchAccountStatus(Account account) {
        AccountStatusFetcherService.fetch(this, account);
    }

    @Override
    public void performReload() {
        Message.obtain(mUiHandler, MESSAGE_NAVIGATE_TO).sendToTarget();
    }
}
