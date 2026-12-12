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

import android.annotation.SuppressLint;
import android.os.Build;

import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.model.AuthTokenInfo;
import com.ruesga.rview.gerrit.model.AuthTokenInput;
import com.ruesga.rview.gerrit.model.DraftActionType;
import com.ruesga.rview.gerrit.model.ReviewInput;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.Credentials;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import retrofit2.HttpException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Checks the supported authentication methods against a local server
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
public class GerritAuthenticationTest {

    private static final String DIGEST_CHALLENGE =
            "Digest realm=\"Gerrit\", qop=\"auth\", nonce=\"abc123\"";

    private final MockWebServer mServer = new MockWebServer();
    private boolean mHasLoginForm;
    private boolean mIsSessionAlive = true;
    private int mSessionCheckStatusCode;
    private String mBasePath = "/";

    @Before
    public void setUp() throws Exception {
        mServer.start();
    }

    @After
    public void tearDown() throws Exception {
        mServer.shutdown();
    }

    @Test
    public void testBasicAuthentication() throws Exception {
        serve("Basic realm=\"Gerrit\"");
        performRequests(createClient("secret"));
    }

    @Test
    public void testDigestAuthentication() throws Exception {
        serve(DIGEST_CHALLENGE);
        performRequests(createClient("secret"));
    }

    @Test
    public void testWrongPassword() {
        for (String challenge : new String[]{"Basic realm=\"Gerrit\"", DIGEST_CHALLENGE}) {
            serve(challenge);
            assertUnauthorized(createClient("wrong"));
        }
    }

    @Test
    public void testUnsupportedChallenge() {
        serve(null);
        assertUnauthorized(createClient("wrong"));
        serve("Negotiate");
        assertUnauthorized(createClient("wrong"));
    }

    @Test
    public void testLoginForm() throws Exception {
        mHasLoginForm = true;
        serve(null);
        performRequests(createClient("secret"));
        assertUnauthorized(createClient("wrong"));
    }

    @Test
    public void testSession() throws Exception {
        for (String path : new String[]{"/a/", "/r/a/"}) {
            mBasePath = path.substring(0, path.length() - 2);
            mIsSessionAlive = true;
            mSessionCheckStatusCode = 0;
            serve(null);
            GerritApiClient client = new GerritApiClient(mServer.url(path).toString(),
                    Authorization.fromSession("session", "token", false),
                    GerritApiClientTest.TEST_PLATFORM);
            performRequests(client);

            AuthTokenInfo token = client.createAccountToken(
                    GerritApi.SELF_ACCOUNT, "rview", new AuthTokenInput()).blockingFirst();
            assertEquals("new-token", token.token);

            // Expired sessions are handled as anonymous by the server
            mIsSessionAlive = false;
            assertUnauthorized(client);
        }
    }

    @Test
    public void testSessionMixedCaseUrlAndExpiredDetection() throws Exception {
        mBasePath = "/";
        mIsSessionAlive = true;
        mSessionCheckStatusCode = 0;
        serve(null);

        String mixedCaseUrl = "HTTP://" + mServer.getHostName().toUpperCase(Locale.US)
                + ":" + mServer.getPort() + "/a/";
        GerritApiClient client = new GerritApiClient(mixedCaseUrl,
                Authorization.fromSession("session", "token", false),
                GerritApiClientTest.TEST_PLATFORM);
        performRequests(client);

        // 404 on /accounts/self means the session is not valid anymore -> 401
        mIsSessionAlive = false;
        mSessionCheckStatusCode = 404;
        assertUnauthorized(client);

        // Transient errors (429, 5xx) on /accounts/self must not be treated as an expired session
        for (int code : new int[]{429, 503}) {
            mSessionCheckStatusCode = code;
            try {
                client.getChanges(ChangeQuery.parse("is:open"), 1, 0, null).blockingFirst();
                fail("Request should be rejected");
            } catch (RuntimeException ex) {
                Throwable cause = ex;
                while (cause != null && !(cause instanceof HttpException)) {
                    cause = cause.getCause();
                }
                assertTrue(String.valueOf(ex), cause != null);
                assertEquals(403, ((HttpException) cause).code());
            }
        }
    }

    @Test
    @SuppressLint("CheckResult")
    public void testCredentialsAreNotLogged() {
        final StringBuilder log = new StringBuilder();
        mIsSessionAlive = true;
        serve(null);
        new GerritApiClient(mServer.url("/a/").toString(),
                Authorization.fromSession("session", "xsrf-token", false),
                new GerritApiClientTest.TestPlatform() {
                    @Override
                    public void log(String message) {
                        log.append(message).append("\n");
                    }
                }).createAccountToken(
                        GerritApi.SELF_ACCOUNT, "rview", new AuthTokenInput()).blockingFirst();
        assertTrue(log.toString().contains("/accounts/self/tokens/rview"));
        assertFalse(log.toString().contains("new-token"));
        assertFalse(log.toString().contains("xsrf-token"));
    }

    private GerritApiClient createClient(String password) {
        return new GerritApiClient(mServer.url("/a/").toString(),
                new Authorization("user", password, false), GerritApiClientTest.TEST_PLATFORM);
    }

    private static void performRequests(GerritApiClient client) throws Exception {
        assertEquals(7, client.getAccount(GerritApi.SELF_ACCOUNT).blockingFirst().accountId);
        assertEquals(5, client.getChanges(ChangeQuery.parse("is:open AND owner:self AND (-is:wip)"),
                1, 0, null).blockingFirst().get(0).legacyChangeId);

        ReviewInput input = new ReviewInput();
        input.labels = Collections.singletonMap("Code-Review", 1);
        input.drafts = DraftActionType.PUBLISH;
        assertEquals(Integer.valueOf(1), client.setChangeRevisionReview(
                "5", GerritApi.CURRENT_REVISION, input).blockingFirst().labels.get("Code-Review"));
    }

    private static void assertUnauthorized(GerritApiClient client) {
        try {
            client.getAccount(GerritApi.SELF_ACCOUNT).blockingFirst();
            fail("Request should be rejected");
        } catch (RuntimeException ex) {
            Throwable cause = ex;
            while (cause != null && !(cause instanceof HttpException)) {
                cause = cause.getCause();
            }
            assertTrue(String.valueOf(ex), cause != null);
            assertEquals(401, ((HttpException) cause).code());
        }
    }

    private void serve(String challenge) {
        mServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                final String path = String.valueOf(request.getPath());
                if (path.equals("/login/")) {
                    return login(request);
                }
                final boolean hasSession = mIsSessionAlive
                        && String.valueOf(request.getHeader("Cookie")).contains("session");
                if (!path.startsWith("/a/") && !hasSession) {
                    if (path.contains("/accounts/self") && mSessionCheckStatusCode > 0) {
                        return new MockResponse().setResponseCode(mSessionCheckStatusCode);
                    }
                    return new MockResponse().setResponseCode(403).setBody("requires login");
                }
                if (hasSession && (!path.startsWith(mBasePath) || path.contains("/a/")
                        || (!"GET".equals(request.getMethod())
                                && request.getHeader("X-Gerrit-Auth") == null))) {
                    return new MockResponse().setResponseCode(500).setBody("Invalid request");
                }
                if (!hasSession && !isAuthorized(request)) {
                    MockResponse response = new MockResponse().setResponseCode(401)
                            .setBody("Unauthorized");
                    return challenge == null
                            ? response : response.setHeader("WWW-Authenticate", challenge);
                }
                final String body;
                if (path.endsWith("/version")) {
                    body = "\"3.14.5\"";
                } else if (path.endsWith("/review")) {
                    body = "{\"labels\":{\"Code-Review\":1}}";
                } else if (path.endsWith("/accounts/self/tokens/rview")) {
                    body = "{\"id\":\"rview\",\"token\":\"new-token\"}";
                } else if (path.contains("/accounts/self")) {
                    body = "{\"_account_id\":7}";
                } else {
                    body = "[{\"_number\":5}]";
                }
                return new MockResponse().setHeader("Content-Type", "application/json")
                        .setBody(")]}'\n" + body);
            }
        });
    }

    private MockResponse login(RecordedRequest request) {
        final String form = request.getBody().readUtf8();
        if (mHasLoginForm && form.equals("username=user&password=secret")) {
            return new MockResponse()
                    .addHeader("Set-Cookie", "GerritAccount=session; Path=/")
                    .addHeader("Set-Cookie", "XSRF_TOKEN=token; Path=/")
                    .setBody("<html></html>");
        }
        return new MockResponse().setResponseCode(401).setBody("<html></html>");
    }

    private static boolean isAuthorized(RecordedRequest request) {
        final String auth = request.getHeader("Authorization");
        if (auth == null) {
            return false;
        }
        if (auth.startsWith("Basic ")) {
            return auth.equals(Credentials.basic("user", "secret"));
        }
        return get(auth, "response").equals(md5(md5("user:Gerrit:secret") + ":"
                + get(auth, "nonce") + ":" + get(auth, "nc") + ":" + get(auth, "cnonce") + ":"
                + get(auth, "qop") + ":" + md5(request.getMethod() + ":" + get(auth, "uri"))));
    }

    private static String get(String auth, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"?([^\",]+)").matcher(auth);
        return m.find() ? m.group(1) : "";
    }

    private static String md5(String text) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("MD5").digest(
                    text.getBytes(StandardCharsets.UTF_8))) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
