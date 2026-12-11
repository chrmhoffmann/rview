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
package com.ruesga.rview.gerrit;

/**
 * The credentials to access to a Gerrit server. There are two ways of access:
 * <ul>
 *     <li>A username with a password (an access token, a HTTP password, ...)</li>
 *     <li>The session of a browser in which the user signed in</li>
 * </ul>
 */
public class Authorization {
    public final String mUsername;
    public final transient String mPassword;
    public final transient String mSessionCookie;
    public final transient String mSessionToken;
    public final boolean mTrustAllCertificates;

    public Authorization() {
        this(null, null, false);
    }

    public Authorization(String username, String password, boolean trustAllCertificates) {
        this(username, password, null, null, trustAllCertificates);
    }

    private Authorization(String username, String password, String sessionCookie,
            String sessionToken, boolean trustAllCertificates) {
        mUsername = username;
        mPassword = password;
        mSessionCookie = sessionCookie;
        mSessionToken = sessionToken;
        mTrustAllCertificates = trustAllCertificates;
    }

    /**
     * @param sessionCookie the value of the GerritAccount cookie
     * @param sessionToken the value of the XSRF_TOKEN cookie
     */
    public static Authorization fromSession(
            String sessionCookie, String sessionToken, boolean trustAllCertificates) {
        return new Authorization(null, null, sessionCookie, sessionToken, trustAllCertificates);
    }

    public boolean isSession() {
        return mSessionCookie != null && mSessionToken != null;
    }

    public boolean isAnonymousUser() {
        return mUsername == null && !isSession();
    }
}
