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
package com.ruesga.rview.wizards;

import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.ruesga.rview.R;
import com.ruesga.rview.databinding.WizardAccountPageFragmentBinding;
import com.ruesga.rview.exceptions.NoActivityAttachedException;
import com.ruesga.rview.exceptions.UnsupportedServerVersionException;
import com.ruesga.rview.gerrit.Authorization;
import com.ruesga.rview.gerrit.GerritApi;
import com.ruesga.rview.gerrit.GerritServiceFactory;
import com.ruesga.rview.gerrit.NoConnectivityException;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.gerrit.model.AuthTokenInfo;
import com.ruesga.rview.gerrit.model.AuthTokenInput;
import com.ruesga.rview.gerrit.model.Features;
import com.ruesga.rview.gerrit.model.ServerInfo;
import com.ruesga.rview.gerrit.model.ServerVersion;
import com.ruesga.rview.misc.ActivityHelper;
import com.ruesga.rview.misc.ExceptionHelper;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.misc.SerializationManager;
import com.ruesga.rview.misc.UriHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.preferences.Constants;
import com.ruesga.rview.preferences.Preferences;
import com.ruesga.rview.rx.RxLoader1;
import com.ruesga.rview.rx.RxLoader2;
import com.ruesga.rview.rx.RxLoaderManager;
import com.ruesga.rview.rx.RxLoaderObserver;
import com.ruesga.rview.rx.SafeObservable;
import com.ruesga.rview.wizard.WizardActivity;
import com.ruesga.rview.wizard.WizardPageFragment;
import com.ruesga.rview.wizard.misc.TextChangedWatcher;
import com.ruesga.rview.wizard.validators.DependencyValidator;
import com.ruesga.rview.wizard.validators.NonEmptyTextValidator;
import com.ruesga.rview.wizard.validators.TextInputValidatorObserver;
import com.ruesga.rview.wizard.validators.Validator;

import java.util.Locale;
import java.util.concurrent.Callable;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;
import androidx.databinding.DataBindingUtil;
import androidx.core.text.HtmlCompat;
import me.saket.bettermovementmethod.BetterLinkMovementMethod;

import static com.ruesga.rview.misc.ExceptionHelper.isException;
import static com.ruesga.rview.misc.ExceptionHelper.isSSLException;
import static com.ruesga.rview.misc.ExceptionHelper.isServerUnavailableException;

public class AccountPageFragment extends WizardPageFragment {

    private static final String TAG = "AccountPageFragment";

    public static final String STATE_ACCOUNT_ACCESS_MODE = "account.access.mode";
    public static final String STATE_ACCOUNT_USERNAME = "account.username";
    public static final String STATE_ACCOUNT_PASSWORD = "account.password";
    public static final String STATE_ACCOUNT_INFO = "account.info";
    public static final String STATE_ACCOUNT_SESSION_COOKIE = "account.session.cookie";
    public static final String STATE_ACCOUNT_SESSION_TOKEN = "account.session.token";
    public static final String STATE_ACCOUNT_SESSION_URL = "account.session.url";
    private static final String STATE_ACCOUNT_CONFIRMED = "account.confirmed";
    public static final String STATE_REPO_NAME = "repo.name";
    public static final String STATE_REPO_URL = "repo.url";
    public static final String STATE_REPO_TRUST_ALL_CERTIFICATES = "repo.trustAllCertificates";
    public static final String STATE_SINGLE_PAGE = "page.single.page";
    public static final String STATE_AUTHENTICATION_FAILURE = "page.authentication.failure";
    public static final String STATE_GERRIT_VERSION = "gerrit.version";
    public static final String STATE_GERRIT_CONFIG = "gerrit.config";

    @Keep
    @SuppressWarnings("unused")
    public static class Model {
        public Spanned message;
        public String username;
        public String password;
        private AccountInfo accountInfo;
        public boolean authenticatedAccess;
        private String repoName;
        private String repoUrl;
        private boolean repoTrustAllCertificates;
        private boolean wasConfirmed;
        public boolean singlePage;
        private boolean authenticationFailure;
        private String sessionCookie;
        private String sessionToken;
        private String sessionUrl;
        public boolean browserSupported;
        public boolean signingIn;
        public Spanned sessionMessage;

        public boolean hasSession() {
            return sessionCookie != null && sessionToken != null;
        }

        private void setSession(String cookie, String token) {
            setSession(cookie, token, null);
        }

        private void setSession(String cookie, String token, String url) {
            sessionCookie = cookie;
            sessionToken = token;
            sessionUrl = url;
        }

        private Authorization getAuthorization() {
            if (!authenticatedAccess) {
                return new Authorization(null, null, repoTrustAllCertificates);
            }
            if (hasSession()) {
                return Authorization.fromSession(
                        sessionCookie, sessionToken, repoTrustAllCertificates);
            }
            return new Authorization(username, password, repoTrustAllCertificates);
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }

    @Keep
    @SuppressWarnings("unused")
    public static class EventHandlers {
        AccountPageFragment mFragment;
        public EventHandlers(AccountPageFragment fragment) {
            mFragment = fragment;
        }

        public void onClickPressed(View view) {
            if (view.getId() == R.id.access_mode_switcher_layout) {
                boolean checked = mFragment.mBinding.accessModeSwitcher.isChecked();
                mFragment.mBinding.accessModeSwitcher.setChecked(!checked);
                if (checked && mFragment.getActivity() != null) {
                    ((WizardActivity) mFragment.getActivity()).closeKeyboardIfNeeded();
                }
            }
        }

        public void onBrowserLoginPressed(View view) {
            mFragment.performBrowserLogin();
        }

        public void onDiscardSessionPressed(View view) {
            mFragment.performDiscardSession();
        }
    }

    private static class BrowserSession {
        private String mCookie;
        private String mToken;
        private AccountInfo mAccount;
        private boolean mSupportsTokens;
    }

    private final RxLoaderObserver<BrowserSession> mSessionObserver
            = new RxLoaderObserver<BrowserSession>() {
        @Override
        public void onStarted() {
            setSigningIn(true);
        }

        @Override
        public void onNext(BrowserSession session) {
            mSessionLoader.clear();
            setSigningIn(false);
            onSessionReady(session);
        }

        @Override
        public void onError(Throwable error) {
            mSessionLoader.clear();
            setSigningIn(false);
            showMessage(getString(ExceptionHelper.exceptionToMessage(
                    requireContext(), TAG, error)));
        }
    };

    private final RxLoaderObserver<AuthTokenInfo> mTokenObserver
            = new RxLoaderObserver<AuthTokenInfo>() {
        @Override
        public void onStarted() {
            setSigningIn(true);
        }

        @Override
        public void onNext(AuthTokenInfo token) {
            mTokenLoader.clear();
            setSigningIn(false);
            onTokenReady(token);
        }

        @Override
        public void onError(Throwable error) {
            mTokenLoader.clear();
            setSigningIn(false);
            Log.w(TAG, "Can't create an access token", error);
            showMessage(getString(R.string.account_wizard_account_page_token_failed));
        }
    };

    private final ActivityResultLauncher<Intent> mBrowserLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), this::onBrowserLoginResult);

    private RxLoader2<String, String, BrowserSession> mSessionLoader;
    private RxLoader1<BrowserSession, AuthTokenInfo> mTokenLoader;

    private WizardAccountPageFragmentBinding mBinding;
    private Model mModel = new Model();
    private EventHandlers mEventHandlers;
    private ServerVersion mServerVersion;
    private ServerInfo mServerInfo;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        final Context context = inflater.getContext();
        if (mEventHandlers == null) {
            mEventHandlers = new EventHandlers(this);
        }

        mBinding = DataBindingUtil.inflate(inflater, getPageLayout(), container, false);
        bindHelpLinks();

        // The username and the password aren't needed if there is a session
        DependencyValidator dependencyValidator = new DependencyValidator(
                mBinding.accessModeSwitcher, new NonEmptyTextValidator(context)) {
            @Override
            public boolean validate(View v) {
                return mModel.hasSession() || super.validate(v);
            }
        };
        setValidatorsForView(mBinding.accountUsernameEdit, new TextInputValidatorObserver(this),
                dependencyValidator);
        setValidatorsForView(mBinding.accountPasswordEdit, new TextInputValidatorObserver(this),
                dependencyValidator);

        mBinding.setModel(mModel);
        mBinding.setHandlers(mEventHandlers);

        mBinding.accessModeSwitcher.setOnCheckedChangeListener((compoundButton, isChecked) -> {
            if (!isChecked && getActivity() != null) {
                ((WizardActivity) getActivity()).closeKeyboardIfNeeded();
            }

            mModel.authenticatedAccess = isChecked;
            mBinding.accountUsername.setError(null);
            mBinding.accountUsername.clearFocus();
            mBinding.accountPassword.setError(null);
            mBinding.accountPassword.clearFocus();
            mBinding.accessModeSwitcher.requestFocus();
            mBinding.setModel(mModel);
            triggerAllValidators(compoundButton);
            mModel.wasConfirmed = false;
        });

        mBinding.accountUsernameEdit.addTextChangedListener(new TextChangedWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                mModel.wasConfirmed = false;
            }
        });
        mBinding.accountPasswordEdit.addTextChangedListener(new TextChangedWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                mModel.wasConfirmed = false;
            }
        });

        // Check validators (to ensure all them will be cleaned)
        if (!mModel.authenticatedAccess) {
            triggerAllValidators(null);
        }

        return mBinding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        RxLoaderManager loaderManager = RxLoaderManager.get(this);
        mSessionLoader = loaderManager.create(
                "session", this::fetchSessionAccount, mSessionObserver);
        mTokenLoader = loaderManager.create("token", this::createAccessToken, mTokenObserver);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mBinding.unbind();
        mBinding = null;
    }

    @Override
    public Bundle savedState() {
        Bundle bundle = new Bundle();
        bundle.putBoolean(STATE_ACCOUNT_ACCESS_MODE, mModel.authenticatedAccess);
        bundle.putString(STATE_ACCOUNT_USERNAME, mModel.username);
        bundle.putString(STATE_ACCOUNT_PASSWORD, mModel.password);
        bundle.putString(STATE_ACCOUNT_SESSION_COOKIE, mModel.sessionCookie);
        bundle.putString(STATE_ACCOUNT_SESSION_TOKEN, mModel.sessionToken);
        bundle.putString(STATE_ACCOUNT_SESSION_URL, mModel.sessionUrl);
        bundle.putString(STATE_ACCOUNT_INFO,
                SerializationManager.getInstance().toJson(mModel.accountInfo));
        bundle.putBoolean(STATE_ACCOUNT_CONFIRMED, mModel.wasConfirmed);

        bundle.putString(STATE_REPO_NAME, mModel.repoName);
        bundle.putString(STATE_REPO_URL, mModel.repoUrl);
        bundle.putBoolean(STATE_REPO_TRUST_ALL_CERTIFICATES, mModel.repoTrustAllCertificates);

        bundle.putBoolean(STATE_AUTHENTICATION_FAILURE, mModel.authenticationFailure);
        bundle.putBoolean(STATE_SINGLE_PAGE, mModel.singlePage);

        if (mServerVersion != null) {
            bundle.putString(STATE_GERRIT_VERSION,
                    SerializationManager.getInstance().toJson(mServerVersion));

        }
        if (mServerInfo != null) {
            bundle.putString(STATE_GERRIT_CONFIG,
                    SerializationManager.getInstance().toJson(mServerInfo));

        }
        return bundle;
    }

    @Override
    public void restoreState(Context context, Bundle savedState) {
        if (savedState.containsKey(STATE_AUTHENTICATION_FAILURE)) {
            mModel.authenticationFailure = mModel.singlePage =
                    savedState.getBoolean(STATE_AUTHENTICATION_FAILURE);
        } else if (savedState.containsKey(STATE_SINGLE_PAGE)) {
            mModel.singlePage = savedState.getBoolean(STATE_SINGLE_PAGE);
        }
        mModel.message = HtmlCompat.fromHtml(context.getString(
                mModel.authenticationFailure
                        ? R.string.account_wizard_account_authentication_failure_page_message
                        : R.string.account_wizard_account_page_message,
                savedState.getString(STATE_REPO_NAME)), HtmlCompat.FROM_HTML_MODE_LEGACY);
        mModel.repoName = savedState.getString(STATE_REPO_NAME);
        mModel.repoUrl = savedState.getString(STATE_REPO_URL);
        mModel.repoTrustAllCertificates =
                savedState.getBoolean(STATE_REPO_TRUST_ALL_CERTIFICATES, false);
        mModel.authenticatedAccess = savedState.getBoolean(STATE_ACCOUNT_ACCESS_MODE, false);
        mModel.username = savedState.getString(STATE_ACCOUNT_USERNAME);
        mModel.password = savedState.getString(STATE_ACCOUNT_PASSWORD);
        String repoUrl = UriHelper.sanitizeEndpoint(mModel.repoUrl);
        String sessionCookie = savedState.getString(STATE_ACCOUNT_SESSION_COOKIE);
        String sessionToken = savedState.getString(STATE_ACCOUNT_SESSION_TOKEN);
        String sessionUrl = savedState.getString(STATE_ACCOUNT_SESSION_URL);
        boolean hasSavedSession = !TextUtils.isEmpty(sessionCookie)
                || !TextUtils.isEmpty(sessionToken);
        if (hasSavedSession && TextUtils.equals(repoUrl, sessionUrl)) {
            mModel.setSession(sessionCookie, sessionToken, sessionUrl);
        } else {
            mModel.setSession(null, null, null);
        }
        mModel.browserSupported = BrowserLoginActivity.isSupported(mModel.repoUrl);
        if (savedState.containsKey(STATE_ACCOUNT_INFO)
                && (!hasSavedSession || mModel.hasSession())) {
            mModel.accountInfo = SerializationManager.getInstance().fromJson(
                    savedState.getString(STATE_ACCOUNT_INFO), AccountInfo.class);
        } else if (hasSavedSession && !mModel.hasSession()) {
            mModel.accountInfo = null;
            mModel.wasConfirmed = false;
        }
        updateSessionMessage(context);
        if (savedState.containsKey(STATE_ACCOUNT_CONFIRMED)) {
            mModel.wasConfirmed = savedState.getBoolean(STATE_ACCOUNT_CONFIRMED);
        }

        String serverVersion = savedState.getString(STATE_GERRIT_VERSION);
        if (!TextUtils.isEmpty(serverVersion)) {
            mServerVersion = SerializationManager.getInstance().fromJson(
                    serverVersion, ServerVersion.class);
        }
        String serverConfig = savedState.getString(STATE_GERRIT_CONFIG);
        if (!TextUtils.isEmpty(serverConfig)) {
            mServerInfo = SerializationManager.getInstance().fromJson(
                    serverConfig, ServerInfo.class);
        }

        if (mBinding != null) {
            mBinding.setModel(mModel);
        }
    }

    @Override
    public int getPageTitle() {
        return mModel.authenticationFailure
                ? R.string.account_wizard_account_authentication_failure_page_title
                : R.string.account_wizard_account_page_title;
    }

    @Override
    public int getPageIcon() {
        return R.drawable.ic_person;
    }

    @Override
    public int getPageLayout() {
        return R.layout.wizard_account_page_fragment;
    }

    @Override
    public boolean hasBackAction() {
        return !mModel.singlePage;
    }

    @Override
    public int getBackActionLabel() {
        return R.string.action_previous;
    }

    @Override
    public int getBackActionDrawable() {
        return R.drawable.ic_chevron_left;
    }

    @Override
    public boolean hasForwardAction() {
        return true;
    }

    @Override
    public int getForwardActionLabel() {
        return mModel.singlePage ? R.string.action_done : R.string.action_next;
    }

    @Override
    public int getForwardActionDrawable() {
        return mModel.singlePage ? 0 : R.drawable.ic_chevron_right;
    }

    @Override
    public boolean hasPageOptionsMenu() {
        return true;
    }

    @Override
    public int getPageOptionsMenu() {
        return R.menu.wizard_account_page;
    }

    @Override
    public PopupMenu.OnMenuItemClickListener getPageOptionsMenuOnItemClickListener() {
        return item -> {
            if (item.getItemId() == R.id.menu_help) {
                openHelp();
            }
            return false;
        };
    }

    @Override
    public Callable<Boolean> doForwardAction() {
        // Check if the url passed is a valid Gerrit endpoint
        return () -> {
            if (mModel.wasConfirmed && mModel.accountInfo != null) {
                return Boolean.TRUE;
            }
            try {
                if (!mModel.authenticatedAccess) {
                    String anonymousCowardName = getAnonymousCowardName();
                    if (anonymousCowardName == null) {
                        anonymousCowardName = getString(R.string.account_anonymous_coward);
                    }
                    mModel.accountInfo = new AccountInfo();
                    mModel.accountInfo.accountId = Account.ANONYMOUS_ACCOUNT_ID;
                    mModel.accountInfo.name = anonymousCowardName;
                    return checkServerVersion();
                }

                // Check if the activity is attached
                if (getActivity() == null) {
                    throw new NoActivityAttachedException();
                }

                // Login and obtain version. Also call getAnonymousCowardName to obtain
                // server config
                boolean ret = logIn() && checkServerVersion();
                try {
                    getAnonymousCowardName();
                } catch (Exception ex) {
                    // Ignore
                }
                return ret;
            } catch (Exception ex) {
                postUpdateErrorMessage(ex);
                mModel.wasConfirmed = false;
                throw  ex;
            }
        };
    }

    private boolean logIn() {
        //noinspection ConstantConditions
        Context ctx = getActivity().getApplicationContext();
        Authorization authorization = mModel.getAuthorization();
        GerritApi client = GerritServiceFactory.getInstance(ctx, mModel.repoUrl, authorization);
        mModel.accountInfo = client.getAccount(GerritApi.SELF_ACCOUNT).blockingFirst();
        return mModel.accountInfo != null;
    }

    private boolean checkServerVersion() throws UnsupportedServerVersionException {
        //noinspection ConstantConditions
        Context ctx = getActivity().getApplicationContext();
        Authorization authorization = mModel.getAuthorization();
        GerritApi client = GerritServiceFactory.getInstance(ctx, mModel.repoUrl, authorization);
        ServerVersion version = client.getServerVersion().blockingFirst();
        if (version.getVersion() < Constants.MINIMAL_SUPPORTED_VERSION) {
            throw new UnsupportedServerVersionException();
        }
        mServerVersion = version;
        return true;
    }

    private void performBrowserLogin() {
        if (getActivity() == null || mModel.signingIn) {
            return;
        }
        ((WizardActivity) getActivity()).closeKeyboardIfNeeded();
        mBrowserLauncher.launch(BrowserLoginActivity.createIntent(
                getActivity(), mModel.repoUrl, mModel.repoTrustAllCertificates));
    }

    private void performDiscardSession() {
        mModel.setSession(null, null);
        mModel.accountInfo = null;
        mModel.wasConfirmed = false;
        refreshView();
    }

    private void onBrowserLoginResult(ActivityResult result) {
        final Intent data = result.getData();
        if (result.getResultCode() != Activity.RESULT_OK || data == null) {
            return;
        }
        mSessionLoader.clear();
        mSessionLoader.restart(
                data.getStringExtra(BrowserLoginActivity.EXTRA_SESSION_COOKIE),
                data.getStringExtra(BrowserLoginActivity.EXTRA_SESSION_TOKEN));
    }

    private Observable<BrowserSession> fetchSessionAccount(String cookie, String token) {
        final Context ctx = requireContext().getApplicationContext();
        final String url = mModel.repoUrl;
        final Authorization authorization = Authorization.fromSession(
                cookie, token, mModel.repoTrustAllCertificates);
        return SafeObservable.fromCallable(() -> {
                    GerritApi client = GerritServiceFactory.getInstance(ctx, url, authorization);
                    BrowserSession session = new BrowserSession();
                    session.mCookie = cookie;
                    session.mToken = token;
                    session.mAccount = client.getAccount(GerritApi.SELF_ACCOUNT).blockingFirst();
                    // Tokens are always linked to a username
                    session.mSupportsTokens = client.supportsFeature(Features.AUTH_TOKENS)
                            && !TextUtils.isEmpty(session.mAccount.username);
                    return session;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread());
    }

    private Observable<AuthTokenInfo> createAccessToken(BrowserSession session) {
        final Context ctx = requireContext().getApplicationContext();
        final String url = mModel.repoUrl;
        final Authorization authorization = Authorization.fromSession(
                session.mCookie, session.mToken, mModel.repoTrustAllCertificates);
        return SafeObservable.fromCallable(() -> {
                    GerritApi client = GerritServiceFactory.getInstance(ctx, url, authorization);
                    final String id = Preferences.getAccessTokenId(ctx);
                    // Replace the previous token of this device
                    for (AuthTokenInfo token : client.getAccountTokens(
                            GerritApi.SELF_ACCOUNT).blockingFirst()) {
                        if (id.equals(token.id)) {
                            client.deleteAccountToken(GerritApi.SELF_ACCOUNT, id).blockingFirst();
                        }
                    }
                    return client.createAccountToken(GerritApi.SELF_ACCOUNT, id,
                            new AuthTokenInput()).blockingFirst();
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread());
    }

    private void onSessionReady(BrowserSession session) {
        final String username = session.mAccount.username;
        if (mModel.singlePage && !TextUtils.isEmpty(mModel.username)
                && !TextUtils.isEmpty(username) && !mModel.username.equals(username)) {
            showMessage(getString(R.string.account_wizard_account_page_other_account,
                    username, mModel.username));
            return;
        }

        mModel.setSession(session.mCookie, session.mToken,
                UriHelper.sanitizeEndpoint(mModel.repoUrl));
        mModel.accountInfo = session.mAccount;
        mModel.wasConfirmed = false;
        updateSessionMessage(requireContext());
        refreshView();

        if (session.mSupportsTokens) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.account_wizard_account_page_token_title)
                    .setMessage(getString(R.string.account_wizard_account_page_token_message,
                            ModelHelper.getAccountDisplayName(session.mAccount),
                            Preferences.getAccessTokenId(requireContext())))
                    .setPositiveButton(R.string.account_wizard_account_page_token_create,
                            (dialog, which) -> {
                                mTokenLoader.clear();
                                mTokenLoader.restart(session);
                            })
                    .setNegativeButton(R.string.account_wizard_account_page_token_skip, null)
                    .show();
        }
    }

    @Override
    public boolean canPerformForwardAction() {
        return !mModel.signingIn && super.canPerformForwardAction();
    }

    private void onTokenReady(AuthTokenInfo token) {
        if (token == null || TextUtils.isEmpty(token.token)
                || mModel.accountInfo == null || TextUtils.isEmpty(mModel.accountInfo.username)) {
            showMessage(getString(R.string.account_wizard_account_page_token_failed));
            return;
        }
        // From now on, this is like any other username and password
        mModel.username = mModel.accountInfo.username;
        mModel.password = token.token;
        mModel.setSession(null, null);
        mModel.wasConfirmed = false;
        updateSessionMessage(requireContext());
        refreshView();
    }

    private void updateSessionMessage(Context context) {
        mModel.sessionMessage = !mModel.hasSession() || mModel.accountInfo == null ? null
                : HtmlCompat.fromHtml(context.getString(
                        R.string.account_wizard_account_page_browser_session,
                        TextUtils.htmlEncode(
                                ModelHelper.getAccountDisplayName(mModel.accountInfo))),
                        HtmlCompat.FROM_HTML_MODE_LEGACY);
    }

    private void refreshView() {
        if (mBinding != null) {
            mBinding.setModel(mModel);
            mBinding.executePendingBindings();
            triggerAllValidators(null);
        }
    }

    private void setSigningIn(boolean signingIn) {
        mModel.signingIn = signingIn;
        if (mBinding != null) {
            mBinding.setModel(mModel);
        }
        if (getActivity() instanceof WizardActivity) {
            ((WizardActivity) getActivity()).onValidationChanged(this);
        }
    }

    private void showMessage(String message) {
        if (getActivity() != null) {
            ((WizardActivity) getActivity()).showMessage(message);
        }
    }

    private String getAnonymousCowardName() {
        try {
            //noinspection ConstantConditions
            Context ctx = getActivity().getApplicationContext();
            Authorization authorization = mModel.getAuthorization();
            GerritApi client = GerritServiceFactory.getInstance(ctx, mModel.repoUrl, authorization);
            ServerInfo serverInfo = client.getServerInfo().blockingFirst();
            mServerInfo = serverInfo;
            return serverInfo.user.anonymousCowardName;
        } catch (Exception ex) {
            if (ExceptionHelper.isAuthenticationException(ex)) {
                // Unauthorized. We can't access this gerrit instance in anonymous mode
                throw ex;
            }
            Log.w(TAG, "Gerrit repository doesn't provided server configuration.");
        }
        return null;
    }

    private void postUpdateErrorMessage(final Exception cause) {
        if (mBinding != null) {
            mBinding.accountUsername.post(() -> {
                // Just ignore it if we don't have a valid context
                if (!(cause instanceof NoActivityAttachedException)) {
                    final Context context = mBinding.accountUsername.getContext();
                    if (isException(cause, UnsupportedServerVersionException.class)) {
                        //noinspection ConstantConditions
                        ((WizardActivity) getActivity()).showMessage(context.getString(
                                R.string.exception_unsupported_server_version));
                    } else if (isException(cause, NoConnectivityException.class)) {
                        //noinspection ConstantConditions
                        ((WizardActivity) getActivity()).showMessage(context.getString(
                                R.string.exception_no_network_available));
                    } else if (isServerUnavailableException(cause)) {
                        //noinspection ConstantConditions
                        ((WizardActivity) getActivity()).showMessage(context.getString(
                                R.string.exception_server_cannot_be_reached));
                    } else if (isSSLException(cause)) {
                        //noinspection ConstantConditions
                        ((WizardActivity) getActivity()).showMessage(context.getString(
                                R.string.exception_server_ssl_issue));
                        Log.e(TAG, "Server reports some SSL issue", cause);
                    } else {
                        if (!mModel.authenticatedAccess &&
                                ExceptionHelper.isAuthenticationException(cause)) {
                            Log.e(TAG, "Server request authentication access", cause);
                            //noinspection ConstantConditions
                            ((WizardActivity) getActivity()).showMessage(context.getString(
                                    R.string.exception_unsupported_guess_mode));
                        } else if (!mModel.authenticatedAccess &&
                                ExceptionHelper.isResourceNotFoundException(cause)) {
                            Log.e(TAG, "Server request not found", cause);
                            //noinspection ConstantConditions
                            ((WizardActivity) getActivity()).showMessage(context.getString(
                                    R.string.exception_invalid_endpoint));
                        } else {
                            Log.e(TAG, "Invalid user or password", cause);
                            if (!mModel.authenticatedAccess) {
                                //noinspection ConstantConditions
                                ((WizardActivity) getActivity()).showMessage(context.getString(
                                        R.string.exception_server_connection_issue));
                            } else if (mModel.hasSession()) {
                                performDiscardSession();
                                //noinspection ConstantConditions
                                ((WizardActivity) getActivity()).showMessage(context.getString(
                                        R.string.exception_server_connection_issue));
                            } else {
                                mBinding.accountUsername.setError(context.getString(
                                        R.string.exception_invalid_user_password));
                            }
                        }
                    }
                }
            });
        }
    }

    public void onViewValidated(View v, Validator failed) {
        TextInputLayout layout = getTextInputLayoutFromView(v);
        if (layout != null) {
            layout.setError(failed == null ? null : failed.getMessage());
        }
    }

    private TextInputLayout getTextInputLayoutFromView(View v) {
        TextInputLayout layout = null;
        final int viewId = v.getId();
        if (viewId == R.id.account_username_edit) {
            layout = mBinding.accountUsername;
        } else if (viewId == R.id.account_password_edit) {
            layout = mBinding.accountPassword;
        }
        return layout;
    }

    private void bindHelpLinks() {
        mBinding.accountAuthenticationHint.setMovementMethod(BetterLinkMovementMethod.getInstance());
        String msg = getString(R.string.account_wizard_account_page_authenticated_access_hint);
        String link = getString(R.string.account_wizard_account_page_password_hint_here);
        String text = String.format(Locale.getDefault(), msg, link, link);


        // Link to http-password url
        Spannable span = Spannable.Factory.getInstance().newSpannable(text);
        int pos = msg.indexOf("%1$s");
        if (pos >= 0) {
            span.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View v) {
                    // Click on span doesn't provide sound feedback it the text view doesn't
                    // handle a click event. Just perform a click effect.
                    v.playSoundEffect(SoundEffectConstants.CLICK);
                    openHttpPasswordUrl();
                }
            }, pos, pos + link.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        // Link to sign url
        pos = msg.indexOf("%2$s");
        if (pos >= 0) {
            span.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View v) {
                    // Click on span doesn't provide sound feedback it the text view doesn't
                    // handle a click event. Just perform a click effect.
                    v.playSoundEffect(SoundEffectConstants.CLICK);
                    openSignInUrl();
                }
            }, pos, pos + link.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        mBinding.accountAuthenticationHint.setText(span);
    }

    private void openHttpPasswordUrl() {
        if (getActivity() == null) {
            // Activity was disposed. Ignore this event.
            return;
        }
        final String url = mModel.repoUrl + GerritApi.HTTP_PASSWORD_URI;
        ActivityHelper.openUriInCustomTabs(getActivity(), url, true);
    }

    private void openSignInUrl() {
        if (getActivity() == null) {
            // Activity was disposed. Ignore this event.
            return;
        }
        final String url = mModel.repoUrl + GerritApi.LOGIN_URI;
        ActivityHelper.openUriInCustomTabs(getActivity(), url, true);
    }

    private void openHelp() {
        if (getActivity() == null) {
            // Activity was disposed. Ignore this event.
            return;
        }

        //noinspection ConstantConditions
        AlertDialog dialog = new MaterialAlertDialogBuilder(getContext())
                .setTitle(R.string.menu_help)
                .setMessage(R.string.account_wizard_account_page_help)
                .setPositiveButton(R.string.action_close, null)
                .create();
        dialog.show();
    }
}
