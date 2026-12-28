/*
 * Copyright (C) 2017 Jorge Ruesga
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
package com.ruesga.rview.attachments.gdrive.oauth;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.common.Scopes;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Scope;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.loadingindicator.LoadingIndicator;
import com.ruesga.rview.attachments.AuthenticationException;
import com.ruesga.rview.attachments.AuthenticationInfo;
import com.ruesga.rview.attachments.Provider;
import com.ruesga.rview.attachments.R;
import com.ruesga.rview.attachments.gdrive.GDriveRestApi;
import com.ruesga.rview.attachments.gdrive.GDriveRestApiClient;
import com.ruesga.rview.attachments.preferences.Constants;
import com.ruesga.rview.attachments.preferences.Preferences;
import com.ruesga.rview.rx.RxLoader;
import com.ruesga.rview.rx.RxLoaderManager;
import com.ruesga.rview.rx.RxLoaderObserver;
import com.ruesga.rview.rx.SafeObservable;

import java.util.Arrays;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.schedulers.Schedulers;

@SuppressWarnings("deprecation")
public class OAuthProxyFragment extends Fragment {

    public static final String TAG = "OAuthProxyFragment";

    private static final String STATE_AUTH_REQUESTED = "auth_requested";

    private final RxLoaderObserver<AuthenticationInfo> mOAuthFlowObserver
            = new RxLoaderObserver<AuthenticationInfo>() {
        @Override
        public void onNext(AuthenticationInfo auth) {
            mOAuthFlowLoader.clear();

            Preferences.setAuthenticationInfo(getContext(), Provider.GDRIVE, auth);
            // Only for this app, instead of the deprecated LocalBroadcastManager
            Intent filter = new Intent(Constants.ATTACHMENT_PROVIDER_CHANGED_ACTION);
            filter.setPackage(requireContext().getPackageName());
            requireContext().sendBroadcast(filter);
            finishFragment();
        }

        @Override
        public void onError(Throwable error) {
            mOAuthFlowLoader.clear();
            handleError();
        }

        @Override
        public void onStarted() {
            if (mDialog != null) {
                mDialog.dismiss();
            }
            mDialog = createProgressDialog(
                    requireActivity(), getString(R.string.attachment_negotiate_keys));
            mDialog.show();
        }
    };


    private AlertDialog mDialog;
    private RxLoader<AuthenticationInfo> mOAuthFlowLoader;
    private boolean mAuthRequested;

    private final ActivityResultLauncher<IntentSenderRequest> mAuthorizationLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_CANCELED) {
                            finishFragment();
                            return;
                        }
                        if (result.getResultCode() != Activity.RESULT_OK) {
                            handleError();
                            return;
                        }
                        try {
                            handleAuthorization(Identity.getAuthorizationClient(requireActivity())
                                    .getAuthorizationResultFromIntent(result.getData()));
                        } catch (ApiException ex) {
                            Log.w(TAG, "Failed to obtain the authorization", ex);
                            handleError();
                        }
                    });


    public static OAuthProxyFragment newInstance() {
        return new OAuthProxyFragment();
    }

    public OAuthProxyFragment() {
    }

    public void show(FragmentManager fragmentManager) {
        FragmentTransaction ft = fragmentManager.beginTransaction();
        ft.add(this, TAG);
        ft.commit();
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            mAuthRequested = savedInstanceState.getBoolean(STATE_AUTH_REQUESTED, false);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_AUTH_REQUESTED, mAuthRequested);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View v = new View(getContext());
        v.setBackgroundColor(Color.RED);
        if (container != null) {
            container.addView(v);
        }
        return v;
    }

    @Override
    public final void onDestroyView() {
        super.onDestroyView();
        if (mDialog != null) {
            mDialog.dismiss();
        }
        mDialog = null;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        createLoadersWithValidContext();

        if (mAuthRequested) {
            return;
        }

        AuthenticationInfo auth = Preferences.getAuthenticationInfo(getContext(), Provider.GDRIVE);
        if (auth == null || TextUtils.isEmpty(auth.serverAuthCode)) {
            // Request the user to login into its Google account and request permissions
            requestAuthorization();
            return;
        }

        // Has a valid server token. Just retrieve an accessToken
        requestAccessToken();
    }

    private void createLoadersWithValidContext() {
        RxLoaderManager loaderManager = RxLoaderManager.get(this);
        mOAuthFlowLoader = loaderManager.create(
                "auth_flow", performOAuthFlow(), mOAuthFlowObserver);
    }

    private void requestAuthorization() {
        AuthorizationRequest request = AuthorizationRequest.builder()
                .setRequestedScopes(Arrays.asList(
                        new Scope(Scopes.EMAIL), new Scope(Scopes.DRIVE_FILE)))
                .setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT)
                .requestOfflineAccess(getString(R.string.gdrive_client_id), true)
                .build();
        Identity.getAuthorizationClient(requireActivity())
                .authorize(request)
                .addOnSuccessListener(requireActivity(), result -> {
                    if (!isAdded()) {
                        return;
                    }
                    if (result.hasResolution() && result.getPendingIntent() != null) {
                        // The user must choose the account and grant the access. From now on, the
                        // result is delivered even if this fragment is recreated
                        mAuthRequested = true;
                        mAuthorizationLauncher.launch(new IntentSenderRequest.Builder(
                                result.getPendingIntent().getIntentSender()).build());
                    } else {
                        handleAuthorization(result);
                    }
                })
                .addOnFailureListener(requireActivity(), ex -> {
                    Log.w(TAG, "Failed to request the authorization", ex);
                    handleError();
                });
    }

    private void handleAuthorization(AuthorizationResult result) {
        if (TextUtils.isEmpty(result.getServerAuthCode())) {
            handleError();
            return;
        }

        // Save the server auth code and the user email
        AuthenticationInfo auth = new AuthenticationInfo();
        auth.serverAuthCode = result.getServerAuthCode();
        GoogleSignInAccount account = result.toGoogleSignInAccount();
        auth.accountEmail = account != null ? account.getEmail() : null;
        Preferences.setAuthenticationInfo(getContext(), Provider.GDRIVE, auth);

        requestAccessToken();
    }

    private void handleError() {
        if (getContext() != null) {
            Toast.makeText(getContext(), R.string.attachment_failed_to_login,
                    Toast.LENGTH_SHORT).show();
        }
        finishFragment();
    }

    private void finishFragment() {
        if (mDialog != null) {
            mDialog.dismiss();
            mDialog = null;
        }
        if (isAdded()) {
            getParentFragmentManager().beginTransaction()
                    .remove(this)
                    .commitAllowingStateLoss();
        }
    }

    private void requestAccessToken() {
        // The loader is retained if this fragment is recreated
        mAuthRequested = true;
        mOAuthFlowLoader.clear();
        mOAuthFlowLoader.restart();
    }

    private Observable<AuthenticationInfo> performOAuthFlow() {
        final GDriveRestApiClient client = GDriveRestApiClient.newClientInstance(getContext());
        return SafeObservable.fromNullCallable(() -> {
                final AuthenticationInfo auth = Preferences.getAuthenticationInfo(
                        getContext(), Provider.GDRIVE);
                if (auth == null) {
                    throw new AuthenticationException();
                }
                //noinspection ConstantConditions
                final String clientId = getContext().getString(R.string.gdrive_client_id);
                final String secret = getContext().getString(R.string.gdrive_client_secret);
                AccessToken token = client.requestAccessToken(
                        auth.serverAuthCode, clientId, secret, GDriveRestApi.OAUTH_REDIRECT_URL,
                                GDriveRestApi.OAUTH_GRANT_TYPE_AUTH_TOKEN)
                                        .blockingFirst();
                auth.accessToken = token.accessToken;
                auth.refreshToken = token.refreshToken;
                auth.expiresIn = System.currentTimeMillis() + (token.expiresIn * 1000L);
                auth.tokenType = token.tokenType;
                Log.i(TAG, "Got GDrive access token. Will expired in " + auth.expiresIn);
                return auth;
            })
            .subscribeOn(Schedulers.io())
            .observeOn(AndroidSchedulers.mainThread());
    }

    /**
     * Creates a non cancelable dialog with an indeterminate progress and a message, instead of
     * the deprecated ProgressDialog.
     */
    private static AlertDialog createProgressDialog(Context context, CharSequence message) {
        final AlertDialog.Builder builder = new MaterialAlertDialogBuilder(context);
        final Context ctx = builder.getContext();
        final float density = ctx.getResources().getDisplayMetrics().density;
        final int padding = (int) (24 * density);

        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setPadding(padding, padding, padding, padding);
        layout.addView(new LoadingIndicator(ctx));
        TextView text = new TextView(ctx);
        text.setText(message);
        text.setPaddingRelative(padding, 0, 0, 0);
        layout.addView(text);

        return builder.setView(layout).setCancelable(false).create();
    }
}
