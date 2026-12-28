/*
 * Copyright (C) 2026 Jorge Ruesga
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

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.shape.MaterialShapeDrawable;
import com.ruesga.rview.R;
import com.ruesga.rview.gerrit.model.Features;
import com.ruesga.rview.misc.EmojiHelper;
import com.ruesga.rview.misc.ModelHelper;
import com.ruesga.rview.misc.RviewImageHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.preferences.Preferences;

import androidx.activity.ComponentDialog;
import androidx.annotation.DrawableRes;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.DialogFragment;

/**
 * The menu of the avatar of the toolbar: the options of the current account, the rest of
 * the accounts and the information about the app.
 */
public class AccountMenuDialogFragment extends DialogFragment {

    public static final String TAG = "AccountMenuDialogFragment";

    /** To be implemented by the activity */
    public interface OnAccountMenuListener {
        void onAccountMenuAction(@IdRes int actionId);
        void onAccountMenuSelected(Account account);
        void onAccountMenuDeleted(Account account);
    }

    public static AccountMenuDialogFragment newInstance() {
        return new AccountMenuDialogFragment();
    }

    public AccountMenuDialogFragment() {
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        if (getResources().getBoolean(R.bool.config_isTablet)) {
            final MaterialAlertDialogBuilder builder =
                    new MaterialAlertDialogBuilder(requireActivity());
            if (builder.getBackground() instanceof MaterialShapeDrawable) {
                ((MaterialShapeDrawable) builder.getBackground()).setFillColor(
                        ColorStateList.valueOf(MaterialColors.getColor(builder.getContext(),
                                com.google.android.material.R.attr.colorSurfaceContainer, TAG)));
            }
            final View view = LayoutInflater.from(builder.getContext())
                    .inflate(R.layout.account_menu_dialog, null, false);
            bind(view);
            return builder.setView(view).create();
        }

        final Dialog dialog = new ComponentDialog(requireActivity(), R.style.AppTheme_AccountMenu);
        final View view = LayoutInflater.from(dialog.getContext())
                .inflate(R.layout.account_menu_dialog, null, false);
        bind(view);
        dialog.setContentView(view);
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT);
            final WindowInsetsControllerCompat controller =
                    WindowCompat.getInsetsController(window, view);
            final boolean light = MaterialColors.isColorLight(MaterialColors.getColor(
                    view, com.google.android.material.R.attr.colorSurfaceContainer));
            controller.setAppearanceLightStatusBars(light);
            controller.setAppearanceLightNavigationBars(light);
        }
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            final Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        return dialog;
    }

    private void bind(View view) {
        view.findViewById(R.id.account_menu_close).setOnClickListener(v -> dismiss());
        for (int id : new int[]{R.id.menu_account_settings, R.id.menu_share, R.id.menu_privacy,
                R.id.menu_source_code, R.id.menu_about}) {
            view.findViewById(id).setOnClickListener(v -> performAction(id));
        }

        final Context context = view.getContext();
        final Account current = Preferences.getAccount(context);
        if (current != null) {
            bindCurrentAccount(view, current);
        }

        final ViewGroup others = view.findViewById(R.id.account_menu_others);
        for (Account account : Preferences.getAccounts(context)) {
            if (current != null && current.isSameAs(account)) {
                continue;
            }
            bindOtherAccount(others, account);
        }
        addAction(others, R.id.menu_add_account,
                R.drawable.ic_add_circle_outline, R.string.menu_add_account);
    }

    private void bindCurrentAccount(View view, Account account) {
        final Context context = view.getContext();
        ((TextView) view.findViewById(R.id.account_menu_name))
                .setText(account.getAccountDisplayName());
        ((TextView) view.findViewById(R.id.account_menu_repository))
                .setText(account.getRepositoryDisplayName());
        RviewImageHelper.bindAvatar(context, account.mAccount,
                view.findViewById(R.id.account_menu_avatar),
                RviewImageHelper.getDefaultAvatar(context, R.color.md_secondary));

        final ViewGroup group = view.findViewById(R.id.account_menu_current);
        final boolean auth = account.hasAuthenticatedAccessMode();
        if (account.hasNotificationsSupport()
                && Preferences.isAccountNotificationsEnabled(context, account)
                && getResources().getBoolean(R.bool.has_notifications_support)) {
            addAction(group, R.id.menu_account_notifications,
                    R.drawable.ic_notifications, R.string.menu_account_notifications);
        }
        if (auth && account.getServerVersion() != null
                && ModelHelper.getGerritApi(context, account).supportsFeature(
                        Features.ACCOUNT_STATUS, account.getServerVersion())) {
            final View item = addAction(group, R.id.menu_account_status,
                    R.drawable.ic_tag_faces, R.string.menu_account_status);
            if (!TextUtils.isEmpty(account.mAccount.status)) {
                setSummary(item, EmojiHelper.resolveEmojiStatus(
                        context, account.mAccount.status));
            }
        }
        if (auth) {
            addAction(group, R.id.menu_account_stats,
                    R.drawable.ic_stats, R.string.menu_account_stats);
        }
        addAction(group, R.id.menu_account_server_info,
                R.drawable.ic_gerrit, R.string.menu_account_server_info);
        addAction(group, R.id.menu_account_password,
                R.drawable.ic_password, R.string.menu_account_password);
        addAction(group, R.id.menu_drop_account,
                R.drawable.ic_delete, R.string.menu_drop_account);
    }

    private void bindOtherAccount(ViewGroup group, Account account) {
        final View item = addItem(group, account.getAccountDisplayName());
        setSummary(item, account.getRepositoryDisplayName());

        final ImageView icon = item.findViewById(R.id.account_menu_item_icon);
        icon.getLayoutParams().width = ViewGroup.LayoutParams.MATCH_PARENT;
        icon.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
        RviewImageHelper.bindAvatar(group.getContext(), account, account.mAccount, icon,
                RviewImageHelper.getDefaultAvatar(group.getContext(), R.color.md_secondary));

        item.setOnClickListener(v -> {
            dismiss();
            getListener().onAccountMenuSelected(account);
        });
        final View delete = item.findViewById(R.id.account_menu_item_delete);
        delete.setVisibility(View.VISIBLE);
        delete.setOnClickListener(v -> {
            dismiss();
            getListener().onAccountMenuDeleted(account);
        });
    }

    private View addAction(ViewGroup group, @IdRes int id,
            @DrawableRes int icon, @StringRes int title) {
        final View item = addItem(group, getString(title));
        item.setId(id);
        final ImageView view = item.findViewById(R.id.account_menu_item_icon);
        view.setImageResource(icon);
        ImageViewCompat.setImageTintList(view, ColorStateList.valueOf(MaterialColors.getColor(
                view, com.google.android.material.R.attr.colorOnSurfaceVariant)));
        item.setOnClickListener(v -> performAction(id));
        return item;
    }

    private View addItem(ViewGroup group, CharSequence title) {
        final View item = LayoutInflater.from(group.getContext())
                .inflate(R.layout.account_menu_item, group, false);
        ((TextView) item.findViewById(R.id.account_menu_item_title)).setText(title);
        group.addView(item);
        return item;
    }

    private void setSummary(View item, CharSequence text) {
        final TextView summary = item.findViewById(R.id.account_menu_item_summary);
        summary.setText(text);
        summary.setVisibility(View.VISIBLE);
    }

    private void performAction(@IdRes int id) {
        dismiss();
        getListener().onAccountMenuAction(id);
    }

    private OnAccountMenuListener getListener() {
        return (OnAccountMenuListener) requireActivity();
    }
}
