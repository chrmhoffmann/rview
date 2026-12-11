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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.ruesga.rview.AppCompatDelegateActivity;
import com.ruesga.rview.R;
import com.ruesga.rview.gerrit.GerritApi;
import com.ruesga.rview.misc.UriHelper;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

/**
 * Displays the login page of the Gerrit server, and returns the session once the user signed in.
 * The credentials are only introduced in the pages of the server and of its authentication
 * provider. The address of the current page is always visible.
 */
public class BrowserLoginActivity extends AppCompatDelegateActivity {

    private static final String EXTRA_URL = "url";
    private static final String EXTRA_TRUST_ALL_CERTIFICATES = "trust_all_certificates";
    public static final String EXTRA_SESSION_COOKIE = "session_cookie";
    public static final String EXTRA_SESSION_TOKEN = "session_token";

    private static final String GERRIT_ACCOUNT_COOKIE = "GerritAccount";
    private static final String XSRF_TOKEN_COOKIE = "XSRF_TOKEN";
    private static final String GOOGLE_ACCOUNTS_HOST = "accounts.google.com";
    private static final String GOOGLE_SOURCE_DOMAIN = "googlesource.com";

    private class LoginWebViewClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            // Stay always in secure pages of this view (don't open other apps)
            return !isAllowed(request.getUrl());
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            hideNotice();
            updateAddress(url);
            checkSession();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            checkSession();
        }

        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
            updateAddress(url);
            checkSession();
        }

        @Override
        public void onReceivedError(
                WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                showNotice(R.string.browser_login_error);
            }
        }

        @Override
        @SuppressLint("WebViewClientOnReceivedSslError")
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            // Only if the user explicitly trusted the certificates of this server
            final Uri uri = Uri.parse(error.getUrl());
            if (mTrustAllCertificates && hasSameHost(uri, mRepository)) {
                handler.proceed();
            } else {
                handler.cancel();
                showNotice(R.string.exception_server_ssl_issue);
            }
        }
    }

    private Uri mRepository;
    private boolean mTrustAllCertificates;
    private WebView mWebView;
    private TextView mNotice;
    private boolean mFinished;

    public static Intent createIntent(
            Context context, String url, boolean trustAllCertificates) {
        Intent intent = new Intent(context, BrowserLoginActivity.class);
        intent.putExtra(EXTRA_URL, UriHelper.sanitizeEndpoint(url));
        intent.putExtra(EXTRA_TRUST_ALL_CERTIFICATES, trustAllCertificates);
        return intent;
    }

    /**
     * The sessions of googlesource.com depend on the Google account, which can't be used here
     */
    public static boolean isSupported(String url) {
        final String host = url == null ? null
                : Uri.parse(UriHelper.sanitizeEndpoint(url)).getHost();
        if (host == null) {
            return false;
        }
        final String lowerHost = host.toLowerCase(Locale.US);
        return !GOOGLE_SOURCE_DOMAIN.equals(lowerHost)
                && !lowerHost.endsWith("." + GOOGLE_SOURCE_DOMAIN);
    }

    @Override
    @SuppressLint("SetJavaScriptEnabled")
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
        final String url = getIntent().getStringExtra(EXTRA_URL);
        if (TextUtils.isEmpty(url)) {
            finish();
            return;
        }
        mRepository = Uri.parse(url);
        if (mRepository.getHost() == null) {
            finish();
            return;
        }
        mTrustAllCertificates = getIntent().getBooleanExtra(EXTRA_TRUST_ALL_CERTIFICATES, false);

        setContentView(R.layout.browser_login_activity);
        setSupportActionBar(findViewById(R.id.toolbar));
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.browser_login_title);
        }
        mNotice = findViewById(R.id.notice);

        mWebView = new WebView(this);
        ((FrameLayout) findViewById(R.id.web_container)).addView(mWebView);
        WebSettings settings = mWebView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        mWebView.setWebViewClient(new LoginWebViewClient());
        final ProgressBar progressBar = findViewById(R.id.progress);
        mWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int progress) {
                progressBar.setProgress(progress);
                progressBar.setVisibility(progress == 100 ? View.INVISIBLE : View.VISIBLE);
            }
        });

        // Start always without any previous session
        CookieManager.getInstance().removeAllCookies(
                v -> {
                    if (mWebView != null) {
                        mWebView.loadUrl(mRepository + GerritApi.LOGIN_URI + "/");
                    }
                });
    }

    @Override
    protected void onDestroy() {
        // The session belongs to the account. Don't leave anything in the browser
        mFinished = true;
        if (mWebView != null) {
            mWebView.stopLoading();
            mWebView.clearCache(true);
            mWebView.clearHistory();
            mWebView.clearFormData();
            FrameLayout container = findViewById(R.id.web_container);
            if (container != null) {
                container.removeAllViews();
            }
            mWebView.destroy();
            mWebView = null;
        }
        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.removeAllCookies(null);
        cookieManager.flush();
        WebStorage.getInstance().deleteAllData();
        super.onDestroy();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private boolean performBackNavigation() {
        if (mWebView != null && mWebView.canGoBack()) {
            mWebView.goBack();
            return true;
        }
        return false;
    }

    private boolean isAllowed(Uri uri) {
        return "https".equalsIgnoreCase(uri.getScheme())
                // The user configured the server without encryption
                || ("http".equalsIgnoreCase(uri.getScheme())
                        && "http".equalsIgnoreCase(mRepository.getScheme())
                        && hasSameHost(uri, mRepository));
    }

    private static boolean hasSameHost(Uri a, Uri b) {
        return a.getHost() != null && a.getHost().equalsIgnoreCase(b.getHost());
    }

    private void updateAddress(String url) {
        final Uri uri = Uri.parse(url);
        if (getSupportActionBar() != null && uri.getHost() != null) {
            getSupportActionBar().setSubtitle(uri.getScheme() + "://" + uri.getHost());
        }
        if (GOOGLE_ACCOUNTS_HOST.equalsIgnoreCase(uri.getHost())) {
            showNotice(R.string.browser_login_google_unsupported);
        }
    }

    private void hideNotice() {
        if (mNotice != null) {
            mNotice.setVisibility(View.GONE);
        }
    }

    private void showNotice(@StringRes int message) {
        mNotice.setText(message);
        mNotice.setVisibility(View.VISIBLE);
    }

    private void checkSession() {
        if (mFinished) {
            return;
        }
        final Map<String, String> cookies = parseCookies(
                CookieManager.getInstance().getCookie(mRepository.toString()));
        final String session = cookies.get(GERRIT_ACCOUNT_COOKIE);
        final String token = cookies.get(XSRF_TOKEN_COOKIE);
        if (!TextUtils.isEmpty(session) && !TextUtils.isEmpty(token)) {
            mFinished = true;
            Intent data = new Intent();
            data.putExtra(EXTRA_SESSION_COOKIE, session);
            data.putExtra(EXTRA_SESSION_TOKEN, token);
            setResult(RESULT_OK, data);
            finish();
        }
    }

    private static Map<String, String> parseCookies(@Nullable String header) {
        final Map<String, String> cookies = new HashMap<>();
        if (header != null) {
            for (String cookie : header.split(";")) {
                final int pos = cookie.indexOf('=');
                if (pos > 0) {
                    cookies.put(cookie.substring(0, pos).trim(), cookie.substring(pos + 1).trim());
                }
            }
        }
        return cookies;
    }
}
