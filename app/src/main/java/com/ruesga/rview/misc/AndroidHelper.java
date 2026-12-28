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
package com.ruesga.rview.misc;

import android.app.Activity;
import android.app.ActivityManager.TaskDescription;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.loadingindicator.LoadingIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.ruesga.rview.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

public class AndroidHelper {

    private static final String TAG = "AndroidHelper";

    public static Activity getActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }

    public static Locale getCurrentLocale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }

    public static void showErrorSnackbar(Context context, @NonNull View parent,
            @StringRes int message) {
        Snackbar snackbar = Snackbar.make(parent, message, Snackbar.LENGTH_LONG);
        snackbar.setBackgroundTint(ContextCompat.getColor(context, R.color.md_error_container));
        snackbar.setTextColor(ContextCompat.getColor(context, R.color.md_on_error_container));
        snackbar.show();
    }

    public static void showWarningSnackbar(Context context, @NonNull View parent,
            @StringRes int message) {
        Snackbar snackbar = Snackbar.make(parent, message, Snackbar.LENGTH_LONG);
        snackbar.setBackgroundTint(ContextCompat.getColor(context, R.color.md_tertiary_container));
        snackbar.setTextColor(ContextCompat.getColor(context, R.color.md_on_tertiary_container));
        snackbar.show();
    }

    public  static void hideSoftKeyboard(Context context, Window window) {
        if (window == null) {
            return;
        }

        View view = window.getCurrentFocus();
        if (view != null) {
            InputMethodManager imm = (InputMethodManager) context.getSystemService(
                    Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        }
    }

    public static String loadRawResourceAsStream(Context ctx) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                ctx.getResources().openRawResource(R.raw.repositories)))) {
            char[] chars = new char[4096];
            int read;
            while ((read = reader.read(chars, 0, 4096)) != -1) {
                sb.append(chars, 0, read);
            }
        }
        return sb.toString();
    }

    public static void configureTaskDescription(Activity activity) {
        final int color = ContextCompat.getColor(activity, R.color.md_surface);
        final TaskDescription taskDesc;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            taskDesc = new TaskDescription.Builder()
                    .setIcon(R.mipmap.ic_launcher)
                    .setPrimaryColor(color)
                    .build();
        } else {
            taskDesc = createLegacyTaskDescription(color);
        }
        activity.setTaskDescription(taskDesc);
    }

    // The builder isn't available before Android 13
    @SuppressWarnings("deprecation")
    private static TaskDescription createLegacyTaskDescription(int color) {
        return new TaskDescription(null, R.mipmap.ic_launcher, color);
    }

    public static Intent createCaptureImageIntent(Context context) {
        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        if (intent.resolveActivity(context.getPackageManager()) == null) {
            return null;
        }

        try {
            Uri uri = CacheHelper.createNewTemporaryFileUri(context, ".jpg");
            if (uri != null) {
                intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
                return intent;
            }

        } catch (IOException ex) {
            Log.e(TAG, "Cannot create image capture intent", ex);
        }
        Log.e(TAG, "Cannot create image capture intent: null");
        return null;
    }

    public static String obtainUrlFromClipboard(Context context) {
        String url = null;
        ClipboardManager clipboard =
                (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null && clipboard.getPrimaryClip() != null
                && clipboard.getPrimaryClip().getItemCount() > 0) {
            ClipData.Item item = clipboard.getPrimaryClip().getItemAt(0);
            CharSequence data = item.getText();
            if (data != null) {
                Matcher m = Pattern.compile(StringHelper.WEB_REGEXP).matcher(data);
                if (m.find()) {
                    url = m.group();
                }
            }
        }
        return url;
    }

    public static boolean isRoaming(ConnectivityManager cm) {
        NetworkCapabilities capabilities = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return capabilities != null &&
                !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING);
    }

    /**
     * Creates a non cancelable dialog with an indeterminate progress and a message, instead of
     * the deprecated ProgressDialog.
     */
    public static AlertDialog createProgressDialog(Context context, CharSequence message) {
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

    // Broadcasts that only reach this app, instead of the deprecated LocalBroadcastManager

    public static void sendLocalBroadcast(Context context, Intent intent) {
        intent.setPackage(context.getPackageName());
        context.sendBroadcast(intent);
    }

    public static void registerLocalReceiver(
            Context context, BroadcastReceiver receiver, IntentFilter filter) {
        ContextCompat.registerReceiver(context, receiver, filter,
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    public static void unregisterLocalReceiver(Context context, BroadcastReceiver receiver) {
        try {
            context.unregisterReceiver(receiver);
        } catch (IllegalArgumentException ex) {
            // Not registered
        }
    }

    public static void copyToClipboard(Context context, String text) {
        if (TextUtils.isEmpty(text)) {
            return;
        }
        final ClipboardManager clipboard = context.getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText(text, text));
        // The system already shows a confirmation starting with Android 13
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show();
        }
    }
}
