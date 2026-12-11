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
package com.ruesga.rview.services;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.ruesga.rview.BuildConfig;
import com.ruesga.rview.gerrit.GerritApi;
import com.ruesga.rview.gerrit.model.CloudNotificationInput;
import com.ruesga.rview.gerrit.model.CloudNotificationResponseMode;
import com.ruesga.rview.misc.ExceptionHelper;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.preferences.Preferences;
import com.ruesga.rview.rx.Empty;
import com.ruesga.rview.rx.SafeObservable;

import java.util.List;

import androidx.annotation.NonNull;
import androidx.core.app.JobIntentService;

public class DeviceRegistrationService extends JobIntentService {

    private static final String TAG = "DeviceRegisterService";

    private static final String REGISTER_DEVICE_ACTION = BuildConfig.APPLICATION_ID + ".actions.REGISTER_DEVICE";
    private static final String EXTRA_ACCOUNT = "account";

    private static final int JOB_ID = 1001;

    private static final Object FIREBASE_LOCK = new Object();

    public DeviceRegistrationService() {
        super();
    }

    public static void register(Context context, Account account) {
        Intent work = new Intent();
        work.setAction(REGISTER_DEVICE_ACTION);
        if (account != null) {
            work.putExtra(DeviceRegistrationService.EXTRA_ACCOUNT, account.getAccountHash());
        }
        enqueueWork(context, DeviceRegistrationService.class, JOB_ID, work);
    }

    @Override
    @SuppressWarnings("Convert2streamapi")
    protected void onHandleWork(@NonNull Intent intent) {
        if (REGISTER_DEVICE_ACTION.equals(intent.getAction())) {
            String account = intent.getStringExtra(EXTRA_ACCOUNT);
            List<Account> accounts = Preferences.getAccounts(this);
            for (Account acct : accounts) {
                // Only those accounts that can and wants notifications
                if (acct.hasNotificationsSupport() &&
                        acct.hasAuthenticatedAccessMode() &&
                        account == null || acct.getAccountHash().equals(account)) {
                    // Perform registration in background
                    Thread t = new Thread(() -> {
                        // Register/Unregister device
                        final Context ctx = DeviceRegistrationService.this.getApplicationContext();
                        if (Preferences.isAccountNotificationsEnabled(ctx, acct)) {
                            performDeviceRegistration(ctx, acct);
                        } else {
                            performDeviceUnregistration(ctx, acct);
                        }
                    });
                    t.start();
                }
            }
        }
    }

    @SuppressLint("CheckResult")
    @SuppressWarnings("ResultOfMethodCallIgnored")
    private void performDeviceRegistration(Context ctx, Account account) {
        String deviceId = getToken(account);
        if (deviceId == null) {
            return;
        }

        CloudNotificationInput input = new CloudNotificationInput();
        input.token = account.getAccountHash();
        input.events = Preferences.getAccountNotificationsEvents(ctx, account);
        input.responseMode = CloudNotificationResponseMode.DATA;

        GerritApi api = ModelHelper.getGerritApi(ctx, account);
        try {
            SafeObservable.fromNullCallable(() -> {
                        api.registerCloudNotification(GerritApi.SELF_ACCOUNT, deviceId, input)
                                .blockingFirst();
                        return Empty.NULL;
                    }).blockingFirst();

        } catch (Exception ex) {
            Log.e(TAG, "Failed to register device: " + deviceId + "/" + input.token, ex);
        }
    }

    @SuppressLint("CheckResult")
    @SuppressWarnings("ResultOfMethodCallIgnored")
    private void performDeviceUnregistration(Context ctx, Account account) {
        String deviceId = getToken(account);
        if (deviceId == null) {
            return;
        }

        final String accountToken = account.getAccountHash();
        GerritApi api = ModelHelper.getGerritApi(ctx, account);
        boolean unregistered = false;
        try {
            SafeObservable.fromNullCallable(() -> {
                        api.unregisterCloudNotification(
                                GerritApi.SELF_ACCOUNT, deviceId, accountToken).blockingFirst();
                        return Empty.NULL;
                    }).blockingFirst();
            unregistered = true;
        } catch (Exception ex) {
            if (ExceptionHelper.isResourceNotFoundException(ex)) {
                unregistered = true;
            } else {
                Log.e(TAG, "Failed to unregister device: " + deviceId + "/" + accountToken, ex);
            }
        }

        if (unregistered) {
            Log.i(TAG, "Device unregistered: " + deviceId + "/" + accountToken);
            account.mNotificationsSenderId = null;
            Preferences.addOrUpdateAccount(this, account);
            Account acct = Preferences.getAccount(this);
            if (acct != null && account.getAccountHash().equals(acct.getAccountHash())) {
                Preferences.setAccount(this, account);
            }
        }
    }

    // Every Gerrit server has its own sender id. Since tokens are bound to the sender of the
    // firebase app, we need an app per sender
    private FirebaseApp getFirebaseApp(String senderId) {
        final Context appContext = getApplicationContext();
        synchronized (FIREBASE_LOCK) {
            for (FirebaseApp app : FirebaseApp.getApps(appContext)) {
                if (app.getName().equals(senderId)) {
                    return app;
                }
            }
            FirebaseOptions defaultOptions = FirebaseApp.getInstance().getOptions();
            String apiKey = defaultOptions.getApiKey();
            if (TextUtils.isEmpty(apiKey) || "<empty>".equals(apiKey)) {
                Log.w(TAG, "Firebase API key is not configured; cannot obtain FCM token");
                return null;
            }
            FirebaseOptions options = new FirebaseOptions.Builder(defaultOptions)
                    .setGcmSenderId(senderId)
                    .build();
            return FirebaseApp.initializeApp(appContext, options, senderId);
        }
    }

    private String getToken(Account account) {
        if (account == null || TextUtils.isEmpty(account.mNotificationsSenderId)) {
            return null;
        }
        final String senderId = account.mNotificationsSenderId.trim();
        if (TextUtils.isEmpty(senderId)) {
            return null;
        }
        try {
            final FirebaseApp app = getFirebaseApp(senderId);
            if (app == null) {
                return null;
            }
            return Tasks.await(app.get(FirebaseMessaging.class).getToken());
        } catch (Exception ex) {
            Log.w(TAG, "Failed to obtain a Firebase token", ex);
        }
        return null;
    }
}
