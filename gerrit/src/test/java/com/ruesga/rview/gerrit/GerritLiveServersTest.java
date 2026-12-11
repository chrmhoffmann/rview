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

import android.os.Build;

import com.ruesga.rview.gerrit.filter.ChangeQuery;
import com.ruesga.rview.gerrit.filter.Option;
import com.ruesga.rview.gerrit.filter.StatusType;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.gerrit.model.ChangeOptions;
import com.ruesga.rview.gerrit.model.CommentInfo;
import com.ruesga.rview.gerrit.model.DiffInfo;
import com.ruesga.rview.gerrit.model.Features;
import com.ruesga.rview.gerrit.model.FileInfo;
import com.ruesga.rview.gerrit.model.WhitespaceType;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

/**
 * Performs (anonymously) the same requests as the app against servers with different versions.
 * It requires connectivity.
 */
@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE, manifest = Config.NONE)
public class GerritLiveServersTest {

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static Collection<Object[]> servers() {
        return Arrays.asList(new Object[][]{
                {"https://gerrit-review.googlesource.com/"},
                {"https://android-review.googlesource.com/"},
                {"https://review.lineageos.org/"},
                {"https://review.opendev.org/"},
                {"https://gerrit.wikimedia.org/r/"},
        });
    }

    // The options requested by the change details screen
    private static final List<ChangeOptions> OPTIONS = Arrays.asList(
            ChangeOptions.DETAILED_ACCOUNTS, ChangeOptions.DETAILED_LABELS,
            ChangeOptions.ALL_REVISIONS, ChangeOptions.ALL_FILES, ChangeOptions.ALL_COMMITS,
            ChangeOptions.MESSAGES, ChangeOptions.REVIEWED, ChangeOptions.CHANGE_ACTIONS,
            ChangeOptions.CHECK, ChangeOptions.WEB_LINKS, ChangeOptions.DOWNLOAD_COMMANDS,
            ChangeOptions.REVIEWER_UPDATES, ChangeOptions.SUBMITTABLE,
            ChangeOptions.SUBMIT_REQUIREMENTS);

    private final GerritApiClient mClient;

    public GerritLiveServersTest(String endpoint) {
        mClient = new GerritApiClient(endpoint, null, GerritApiClientTest.TEST_PLATFORM);
    }

    @Before
    public void checkEnabled() {
        Assume.assumeTrue("Skipping live server tests (set -Drview.liveTests=true to run)",
                Boolean.getBoolean("rview.liveTests"));
    }

    private ChangeInfo findChange() {
        return mClient.getChanges(new ChangeQuery().status(StatusType.MERGED), 1, 0, null)
                .blockingFirst().get(0);
    }

    @Test
    public void testDiffWithoutKnownVersion() {
        String id = String.valueOf(findChange().legacyChangeId);
        // A new client, which didn't request the version yet
        mClient.mServerVersion = null;
        DiffInfo diff = mClient.getChangeRevisionFileDiff(id, GerritApi.CURRENT_REVISION,
                "/COMMIT_MSG", null, Option.INSTANCE, null, WhitespaceType.IGNORE_NONE, null)
                .blockingFirst();
        assertNotNull(diff.content);
    }

    @Test
    public void testChangeDetails() {
        String id = String.valueOf(findChange().legacyChangeId);
        ChangeInfo change = mClient.getChange(id, OPTIONS).blockingFirst();
        assertNotNull(change.currentRevision);
        assertNotNull(change.submitted);
        assertNotNull(change.submitRequirements);
        assertNotNull(change.labels);
        if (change.messages != null) {
            for (int i = 0; i < change.messages.length; i++) {
                assertFalse(change.messages[i].message.contains("<GERRIT_ACCOUNT_"));
            }
        }

        Map<String, FileInfo> files = mClient.getChangeRevisionFiles(
                id, change.currentRevision, null, null).blockingFirst();
        assertFalse(files.isEmpty());
        assertNotNull(mClient.getChangeRevisionSubmitType(
                id, change.currentRevision).blockingFirst());
        assertNotNull(mClient.getProjectConfig(change.project).blockingFirst());
        Map<String, List<CommentInfo>> comments = mClient.getChangeRevisionComments(
                id, change.currentRevision).blockingFirst();
        assertNotNull(comments);
        if (mClient.supportsFeature(Features.ROBOT_COMMENTS)) {
            assertNotNull(mClient.getChangeRevisionRobotComments(
                    id, change.currentRevision).blockingFirst());
        }
        assertNotNull(mClient.getChangeRevisionRelatedChanges(
                id, change.currentRevision).blockingFirst());
        assertNotNull(mClient.getServerInfo().blockingFirst().change);
    }

    @Test
    public void testFilters() throws Exception {
        for (String filter : new String[]{"status:open", "status:merged", "status:abandoned",
                "is:open AND (-is:wip)", "attention:1", "label:Code-Review=-1"}) {
            List<ChangeInfo> changes = mClient.getChanges(
                    ChangeQuery.parse(filter), 2, 0, null).blockingFirst();
            assertNotNull(filter, changes);
        }
        assertEquals(2, mClient.getChanges(
                new ChangeQuery().status(StatusType.OPEN), 2, 1, null).blockingFirst().size());
    }
}
