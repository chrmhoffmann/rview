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

import com.google.gson.Gson;
import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.filter.StatusType;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.gerrit.model.ChangeMessageInfo;
import com.ruesga.rview.gerrit.model.CommentInfo;
import com.ruesga.rview.gerrit.model.Features;
import com.ruesga.rview.gerrit.model.ServerVersion;
import com.ruesga.rview.gerrit.model.SubmitRequirementStatusType;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Offline checks of the differences between versions of the Gerrit api
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
public class GerritCompatibilityTest {

    private static final Gson GSON = GsonHelper.createGerritGsonBuilder(false, null).create();

    private static double version(String version) {
        return new ServerVersion(version).getVersion();
    }

    private static boolean supports(Features feature, String version) {
        return new GerritApiClient("https://localhost/", null, GerritApiClientTest.TEST_PLATFORM)
                .supportsFeature(feature, new ServerVersion(version));
    }

    @Test
    public void testVersionsAreComparable() {
        String[] versions = {"2.9", "2.11", "2.14.3", "2.16", "3.0.1", "3.1", "3.2", "3.9.5",
                "3.10", "3.15.0-rc4-413-g4140b4d506", "3.20", "4.0"};
        for (int i = 1; i < versions.length; i++) {
            assertTrue(versions[i - 1] + " < " + versions[i],
                    version(versions[i - 1]) < version(versions[i]));
        }

        // The notation used by the annotations
        assertEquals(2.14d, version("2.14.3"), 0);
        assertEquals(3.02d, version("3.2.14"), 0);
        assertEquals(3.15d, version("3.15.0-rc4-413-g4140b4d506"), 0);
    }

    @Test
    public void testDevelopmentVersion() {
        ServerVersion version = new ServerVersion("DEV-master-1234");
        assertTrue(version.isDevelopmentVersion());
        assertEquals(GerritApi.API_VERSION, version.createDevelopmentVersion().getVersion(), 0);
    }

    @Test
    public void testRemovedFeatures() {
        assertTrue(supports(Features.ASSIGNEE, "3.7.9"));
        assertFalse(supports(Features.ASSIGNEE, "3.8.0"));
        assertFalse(supports(Features.ASSIGNEE, "3.14.5"));
        assertTrue(supports(Features.IGNORE, "3.6.8"));
        assertFalse(supports(Features.IGNORE, "3.7.0"));
        assertTrue(supports(Features.MARK_AS_REVIEWED, "3.4.8"));
        assertFalse(supports(Features.MARK_AS_REVIEWED, "3.5.0"));
        assertFalse(supports(Features.ROBOT_COMMENTS, "2.13"));
        assertTrue(supports(Features.ROBOT_COMMENTS, "3.12.2"));
        assertFalse(supports(Features.ROBOT_COMMENTS, "3.13.1"));
        assertTrue(supports(Features.CC, "3.15.0"));
    }

    @Test
    public void testNegativeLabelScore() {
        assertEquals("label:\"Code-Review=-1\"",
                new ChangeQuery().label("Code-Review", -1).toString());
        assertEquals("label:\"Code-Review=+2\"",
                new ChangeQuery().label("Code-Review", 2).toString());
        assertEquals("status:new", new ChangeQuery().status(StatusType.NEW).toString());
    }

    @Test
    public void testCommentReply() {
        CommentInfo comment = GSON.fromJson(
                "{\"id\":\"b\",\"in_reply_to\":\"a\",\"change_message_id\":\"m\"}",
                CommentInfo.class);
        assertEquals("a", comment.inReplyTo);
        assertEquals("m", comment.changeMessageId);
    }

    @Test
    public void testAccountsInMessage() {
        ChangeMessageInfo message = GSON.fromJson("{\"id\":\"1\","
                + "\"date\":\"2026-12-11 12:44:24.000000000\","
                + "\"message\":\"Removed Verified-1 by <GERRIT_ACCOUNT_10>\\n\","
                + "\"accounts_in_message\":[{\"_account_id\":10,\"name\":\"Jane Roe\"}]}",
                ChangeMessageInfo.class);
        assertEquals("Removed Verified-1 by Jane Roe\n", message.message);
        assertNotNull(message.date);
        assertNotNull(message._reviewer_updates);
    }

    @Test
    public void testSubmitRequirements() {
        ChangeInfo change = GSON.fromJson("{\"submitted\":\"2026-12-11 12:44:24.000000000\","
                + "\"submittable\":false,\"submit_requirements\":[{\"name\":\"Verified\","
                + "\"status\":\"UNSATISFIED\",\"is_legacy\":false}]}", ChangeInfo.class);
        assertNotNull(change.submitted);
        assertEquals("Verified", change.submitRequirements[0].name);
        assertEquals(SubmitRequirementStatusType.UNSATISFIED, change.submitRequirements[0].status);
    }

    @Test
    public void testServerVersionParsingEdgeCases() {
        ServerVersion twoPart = new ServerVersion("3.10");
        assertEquals(3.10d, twoPart.getVersion(), 0);
        assertEquals("3.10", twoPart.toString());

        ServerVersion rc = new ServerVersion("3.10-rc1");
        assertEquals(3.10d, rc.getVersion(), 0);

        ServerVersion rcDotted = new ServerVersion("3.10-rc1.2");
        assertEquals(3.10d, rcDotted.getVersion(), 0);

        ServerVersion dev = new ServerVersion("DEV").createDevelopmentVersion();
        assertEquals(GerritApi.API_VERSION, dev.getVersion(), 0);
        dev.build = null;
        assertEquals(GerritApi.API_VERSION, dev.createDevelopmentVersion().getVersion(), 0);
    }

    @Test
    public void testAccountsInMessageEdgeCases() {
        ChangeMessageInfo message = GSON.fromJson("{\"id\":\"1\","
                + "\"message\":\"By <GERRIT_ACCOUNT_1> and <GERRIT_ACCOUNT_2>\","
                + "\"accounts_in_message\":[null,"
                + "{\"_account_id\":1,\"name\":\"Plain\",\"display_name\":\"Preferred\"},"
                + "{\"_account_id\":2,\"name\":\"\",\"username\":\"fallback_user\"}]}",
                ChangeMessageInfo.class);
        assertEquals("By Preferred and fallback_user", message.message);
    }

    @Test
    @SuppressLint("CheckResult")
    public void testColdStartCachesFeatures() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    String path = String.valueOf(request.getPath());
                    if (path.contains("/config/server/version")) {
                        return new MockResponse().setBody(")]}'\n\"3.12.2\"");
                    }
                    return new MockResponse().setBody(")]}'\n[]");
                }
            });
            server.start();

            GerritApiClient client = new GerritApiClient(
                    server.url("/").toString(), null, GerritApiClientTest.TEST_PLATFORM);
            client.getChanges(new ChangeQuery().status(StatusType.OPEN), 1, 0, null)
                    .blockingFirst();
            assertNotNull(client.mServerVersion);
            assertEquals(3.12d, client.mServerVersion.getVersion(), 0);
            assertTrue(client.supportsFeature(Features.ROBOT_COMMENTS));
            assertFalse(client.supportsFeature(Features.ASSIGNEE));

            // Calling getServerVersion() directly also populates supported features
            GerritApiClient direct = new GerritApiClient(
                    server.url("/").toString(), null, GerritApiClientTest.TEST_PLATFORM);
            direct.getServerVersion().blockingFirst();
            assertTrue(direct.supportsFeature(Features.ROBOT_COMMENTS));
            assertFalse(direct.supportsFeature(Features.ASSIGNEE));
        }
    }
}
