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

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;
import android.widget.ImageView;

import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.bumptech.glide.signature.ObjectKey;
import com.ruesga.rview.gerrit.OkHttpHelper;
import com.ruesga.rview.model.Account;
import com.ruesga.rview.model.Repository;
import com.ruesga.rview.preferences.Preferences;
import com.ruesga.rview.widget.LetterDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.preference.Preference;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.BufferedSource;

/**
 * The logos of the repositories. The app has the ones of the predefined repositories, the others
 * are downloaded from their servers when the account is added. The user can choose other image.
 */
public class RepositoryLogoHelper {

    private static final String TAG = "RepositoryLogoHelper";

    private static final String ASSETS_URI = "file:///android_asset/logos/";
    private static final String LOGOS_FOLDER = "logos";

    private static final int LOGO_SIZE = 144;
    private static final int MIN_ICON_SIZE = 16;
    private static final int MAX_ICONS = 6;
    private static final long MAX_DOWNLOAD_SIZE = 1024 * 1024L;

    // The icon that Gerrit serves if it wasn't customized. It isn't the logo of anybody.
    private static final String GERRIT_ICON_SHA256 =
            "fcb7a1cc7f5600556ec7c4df349ba3271e251b9020e2786b4321a5a06558653c";

    private static final Pattern LINK = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern REL = createAttributePattern("rel");
    private static final Pattern HREF = createAttributePattern("href");

    private RepositoryLogoHelper() {
    }

    /** Displays the logo of the repository of the account, or its first letter if it has no logo */
    public static void bindLogo(Context context, Account account, ImageView view) {
        final LetterDrawable letter =
                new LetterDrawable(context, account.getRepositoryDisplayName(), -1);
        final Uri uri = getLogoUri(context, account);
        if (uri == null) {
            GlideApp.with(context).clear(view);
            view.setImageDrawable(letter);
            return;
        }
        load(context, uri).error(letter).into(view);
    }

    /** Displays the logo of the repository of the account as the icon of a preference */
    public static void bindLogo(Context context, Account account, Preference preference, int size) {
        final LetterDrawable letter =
                new LetterDrawable(context, account.getRepositoryDisplayName(), size);
        final Uri uri = getLogoUri(context, account);
        if (uri == null) {
            preference.setIcon(letter);
            return;
        }
        load(context, uri).override(size).error(letter).into(new CustomTarget<Drawable>() {
            @Override
            public void onResourceReady(@NonNull Drawable resource,
                    @Nullable Transition<? super Drawable> transition) {
                preference.setIcon(resource);
            }

            @Override
            public void onLoadFailed(@Nullable Drawable errorDrawable) {
                preference.setIcon(errorDrawable);
            }

            @Override
            public void onLoadCleared(@Nullable Drawable placeholder) {
                preference.setIcon(letter);
            }
        });
    }

    private static GlideRequest<Drawable> load(Context context, Uri uri) {
        // The files are replaced when the user chooses other image
        final long version = "file".equals(uri.getScheme()) && uri.getPath() != null
                ? new File(uri.getPath()).lastModified() : 0;
        return GlideApp.with(context).load(uri).signature(new ObjectKey(version)).circleCrop();
    }

    // The image chosen by the user, the logo of the app or the one downloaded from the server
    private static Uri getLogoUri(Context context, Account account) {
        final File custom = getCustomLogoFile(context, account);
        if (custom.exists()) {
            return Uri.fromFile(custom);
        }
        final Repository predefined = ModelHelper.findRepositoryForAccount(context, account);
        if (predefined != null) {
            return TextUtils.isEmpty(predefined.mLogo)
                    ? null : Uri.parse(ASSETS_URI + predefined.mLogo + ".webp");
        }
        final File file = getLogoFile(context, account);
        return file.exists() ? Uri.fromFile(file) : null;
    }

    public static boolean hasCustomLogo(Context context, Account account) {
        return getCustomLogoFile(context, account).exists();
    }

    /** Uses an image of the user as the logo. Returns whether the image is valid */
    @WorkerThread
    public static boolean setCustomLogo(Context context, Account account, Uri image) {
        try {
            final Bitmap bitmap = ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(context.getContentResolver(), image),
                    (decoder, info, source) -> {
                        final int size = Math.min(
                                info.getSize().getWidth(), info.getSize().getHeight());
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetSampleSize(
                                Math.max(1, Integer.highestOneBit(size / LOGO_SIZE)));
                    });
            return save(createLogo(bitmap), getCustomLogoFile(context, account));
        } catch (IOException | SecurityException ex) {
            Log.w(TAG, "Can't read the image", ex);
            return false;
        }
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static void removeCustomLogo(Context context, Account account) {
        getCustomLogoFile(context, account).delete();
    }

    public static boolean needsDownload(Context context, Account account) {
        return ModelHelper.findRepositoryForAccount(context, account) == null
                && !getLogoFile(context, account).exists();
    }

    /** Downloads the logo from the server of the account. Returns whether there is one */
    @WorkerThread
    public static boolean downloadLogo(Context context, Account account) {
        final HttpUrl endpoint =
                HttpUrl.parse(UriHelper.sanitizeEndpoint(account.mRepository.mUrl));
        if (endpoint == null) {
            return false;
        }
        final OkHttpClient client = (account.mRepository.mTrustAllCertificates
                    ? OkHttpHelper.getUnsafeClientBuilder() : OkHttpHelper.getSafeClientBuilder())
                .callTimeout(20, TimeUnit.SECONDS)
                .build();

        for (HttpUrl icon : findIcons(client, endpoint)) {
            final byte[] data = download(client, icon);
            if (data == null || GERRIT_ICON_SHA256.equals(sha256(data))) {
                continue;
            }
            final Bitmap bitmap = decode(data);
            if (bitmap != null) {
                return save(createLogo(bitmap), getLogoFile(context, account));
            }
        }
        return false;
    }

    /** Removes the logo of a deleted account, unless other account uses the same repository */
    @SuppressWarnings("ResultOfMethodCallIgnored")
    public static void removeLogo(Context context, Account account) {
        final File file = getLogoFile(context, account);
        for (Account other : Preferences.getAccounts(context)) {
            if (getLogoFile(context, other).equals(file)) {
                return;
            }
        }
        file.delete();
        removeCustomLogo(context, account);
    }

    private static File getLogoFile(Context context, Account account) {
        return getLogoFile(context, account, ".png");
    }

    private static File getCustomLogoFile(Context context, Account account) {
        return getLogoFile(context, account, "-custom.png");
    }

    private static File getLogoFile(Context context, Account account, String suffix) {
        final String url = UriHelper.sanitizeEndpoint(account.mRepository.mUrl);
        final String name = UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)).toString();
        return new File(new File(context.getFilesDir(), LOGOS_FOLDER), name + suffix);
    }

    private static List<HttpUrl> findIcons(OkHttpClient client, HttpUrl endpoint) {
        // Gerrit could be in a folder of the web server of the organization
        final Set<HttpUrl> pages = new LinkedHashSet<>();
        pages.add(endpoint);
        pages.add(endpoint.newBuilder().encodedPath("/").query(null).build());

        final Set<HttpUrl> icons = new LinkedHashSet<>();
        for (HttpUrl page : pages) {
            final byte[] html = download(client, page);
            if (html != null) {
                icons.addAll(parseIcons(page, new String(html, StandardCharsets.UTF_8)));
            }
            final HttpUrl favicon = page.resolve("favicon.ico");
            if (favicon != null) {
                icons.add(favicon);
            }
        }
        final List<HttpUrl> result = new ArrayList<>(icons);
        return result.subList(0, Math.min(result.size(), MAX_ICONS));
    }

    /** Obtains the icons of a page, first the big ones for the home screen of the phones */
    @VisibleForTesting
    static List<HttpUrl> parseIcons(@NonNull HttpUrl page, @NonNull String html) {
        final List<HttpUrl> icons = new ArrayList<>();
        int touchIcons = 0;
        final Matcher links = LINK.matcher(html);
        while (links.find()) {
            final String rel = getAttribute(REL, links.group());
            final String href = getAttribute(HREF, links.group());
            if (rel == null || href == null) {
                continue;
            }
            final HttpUrl url = page.resolve(href.replace("&amp;", "&"));
            // Android can't decode svg images
            if (url == null || url.encodedPath().toLowerCase(Locale.US).endsWith(".svg")) {
                continue;
            }
            final String type = rel.toLowerCase(Locale.US);
            if (type.startsWith("apple-touch-icon")) {
                icons.add(touchIcons++, url);
            } else if (type.equals("icon") || type.equals("shortcut icon")) {
                icons.add(url);
            }
        }
        return icons;
    }

    private static Pattern createAttributePattern(String name) {
        return Pattern.compile("\\s" + name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
                Pattern.CASE_INSENSITIVE);
    }

    private static String getAttribute(Pattern pattern, String tag) {
        final Matcher matcher = pattern.matcher(tag);
        if (!matcher.find()) {
            return null;
        }
        for (int i = 1; i <= matcher.groupCount(); i++) {
            if (matcher.group(i) != null) {
                return matcher.group(i).trim();
            }
        }
        return null;
    }

    private static byte[] download(OkHttpClient client, HttpUrl url) {
        final Request request = new Request.Builder().url(url).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                return null;
            }
            final BufferedSource source = response.body().source();
            if (source.request(MAX_DOWNLOAD_SIZE + 1)) {
                // Too big
                return null;
            }
            return source.readByteArray();
        } catch (IOException ex) {
            Log.w(TAG, "Can't download the logo of the repository", ex);
            return null;
        }
    }

    private static String sha256(byte[] data) {
        try {
            final StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            return null;
        }
    }

    private static Bitmap decode(byte[] data) {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        final int size = Math.min(options.outWidth, options.outHeight);
        if (size < MIN_ICON_SIZE) {
            return null;
        }
        options.inJustDecodeBounds = false;
        options.inSampleSize = Math.max(1, Integer.highestOneBit(size / LOGO_SIZE));
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    // The logo is displayed inside a circle, so the ones without background need some room
    private static Bitmap createLogo(Bitmap icon) {
        final int w = icon.getWidth();
        final int h = icon.getHeight();
        final boolean hasBackground = Color.alpha(icon.getPixel(0, 0)) == 0xff
                && Color.alpha(icon.getPixel(w - 1, h - 1)) == 0xff;
        final float scale = hasBackground
                ? (float) LOGO_SIZE / Math.min(w, h)
                : LOGO_SIZE * 0.72f / Math.max(w, h);
        final int dw = Math.round(w * scale);
        final int dh = Math.round(h * scale);
        final int left = (LOGO_SIZE - dw) / 2;
        final int top = (LOGO_SIZE - dh) / 2;

        final Bitmap logo = Bitmap.createBitmap(LOGO_SIZE, LOGO_SIZE, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(logo);
        canvas.drawColor(Color.WHITE);
        canvas.drawBitmap(icon, null, new Rect(left, top, left + dw, top + dh),
                new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return logo;
    }

    private static boolean save(Bitmap logo, File file) {
        final File folder = file.getParentFile();
        if (folder == null || (!folder.exists() && !folder.mkdirs())) {
            return false;
        }
        try (OutputStream os = new FileOutputStream(file)) {
            return logo.compress(Bitmap.CompressFormat.PNG, 100, os);
        } catch (IOException ex) {
            Log.w(TAG, "Can't save the logo of the repository", ex);
            return false;
        }
    }
}
