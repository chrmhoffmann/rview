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
package com.ruesga.rview.misc;

import com.google.gson.reflect.TypeToken;
import com.ruesga.rview.TestUtils;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.gerrit.model.ApprovalInfo;
import com.ruesga.rview.gerrit.model.ChangeInfo;
import com.ruesga.rview.gerrit.model.ChangeMessageInfo;
import com.ruesga.rview.gerrit.model.LabelInfo;
import com.ruesga.rview.model.ContinuousIntegrationInfo;
import com.ruesga.rview.model.Repository;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.powermock.core.classloader.annotations.PrepareForTest;
import org.powermock.modules.junit4.PowerMockRunner;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import androidx.annotation.Nullable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(PowerMockRunner.class)
@PrepareForTest({android.util.Log.class, android.text.TextUtils.class})
public class ContinuousIntegrationHelperTest {

    private static final int DEFAULT_PATCHSET_NUMBER = 1;

    private final List<Repository> repositories = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        TestUtils.mockCommonAndroidClasses();

        try {
            Type type = new TypeToken<ArrayList<Repository>>() {}.getType();
            repositories.addAll(TestUtils.loadJson(type, new File(TestUtils.getRootDirectory(),
                    "app/src/main/res/raw/repositories.json")));
        } catch (IOException ex) {
            throw new FileNotFoundException(new File("app/src/main/res/raw/repositories.json").getAbsolutePath());
        }

        // These servers no longer exist, but the format of their messages is still tested
        addRepository("Diamond Light Source", "https://gerrit.diamond.ac.uk/", "^(Jenkins.*)$");
        addRepository("oVirt", "https://gerrit.ovirt.org/", "^(Jenkins.*|gerrit-hooks)$");
    }

    @Test
    public void testExtractContinuousIntegrationInfo() throws Exception {
        List<ContinuousIntegrationInfo> cis;

        // AOSP (1)
        cis = extractContinuousIntegrationInfo("AOSP", 1);
        assertEquals(7, cis.size());
        assertEquals("aosp-master/aosp_arm64-eng", cis.get(0).mName);
        assertEquals("https://android-build.googleplex.com/builds/pending/P4720458/aosp_arm64-eng/latest",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);

        // AOSP (2)
        cis = extractContinuousIntegrationInfo("AOSP", 2);
        assertEquals(12, cis.size());
        assertEquals("git_master/marlin-userdebug", cis.get(6).mName);
        assertEquals("https://android-build.googleplex.com/builds/pending/P4783922/kernel_test/latest",
                cis.get(6).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.FAILURE, cis.get(6).mStatus);

        // OpenDev (formerly OpenStack)
        cis = extractContinuousIntegrationInfo("OpenDev", null);
        assertEquals(36, cis.size());
        assertEquals("dsvm-tempest-zadara-driver", cis.get(1).mName);
        assertEquals("http://openstack-ci-logs.zadarastorage.com/85/499285/1/check/dsvm-tempest-zadara-driver/a1691cd",
                cis.get(1).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.FAILURE, cis.get(1).mStatus);

        // Chromium
        cis = extractContinuousIntegrationInfo("Chromium", null);
        assertEquals(0, cis.size());

        // CouchBase
        cis = extractContinuousIntegrationInfo("CouchBase", null);
        assertEquals(3, cis.size());
        assertEquals("restricted-branch-check", cis.get(2).mName);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.FAILURE, cis.get(2).mStatus);

        // Diamond Light Source
        cis = extractContinuousIntegrationInfo("Diamond Light Source", null);
        assertEquals(1, cis.size());
        assertEquals("GDA.master-junit.tests-gerrit", cis.get(0).mName);
        assertEquals("http://jenkins.diamond.ac.uk:8080/job/GDA.master-junit.tests-gerrit/8264/",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);

        // Gerrit
        cis = extractContinuousIntegrationInfo("Gerrit", null);
        assertEquals(3, cis.size());
        assertEquals("bazel/notedb", cis.get(0).mName);
        assertEquals("https://gerrit-ci.gerritforge.com/job/Gerrit-verifier-bazel/28933/console",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.FAILURE, cis.get(0).mStatus);

        // Linaro
        cis = extractContinuousIntegrationInfo("Linaro", null);
        assertEquals(4, cis.size());
        assertEquals("android-lcr-reference-hikey-o", cis.get(0).mName);
        assertEquals("https://ci.linaro.org/job/android-lcr-reference-hikey-o/8/",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);

        // LineageOs
        cis = extractContinuousIntegrationInfo("LineageOS", null);
        assertEquals(2, cis.size());
        assertEquals("wiki", cis.get(0).mName);
        assertEquals("https://jenkins.lineageos.org/job/infra/job/wiki/246/",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.FAILURE, cis.get(0).mStatus);

        // LineageOS (Buildkite). The first build failed and it was run again
        cis = extractContinuousIntegrationInfo("LineageOS", 1);
        assertEquals(1, cis.size());
        assertEquals("wiki-preview", cis.get(0).mName);
        assertEquals("https://buildkite.com/lineageos/wiki-preview/builds/3541",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);

        // LineageOS (GitHub Actions)
        cis = extractContinuousIntegrationInfo("LineageOS", 2);
        assertEquals(1, cis.size());
        assertEquals("GitHub Actions", cis.get(0).mName);
        assertEquals("https://github.com/LineageOS/hudson/actions/runs/48839271017",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.FAILURE, cis.get(0).mStatus);

        // Intel HPDD
        cis = extractContinuousIntegrationInfo("Intel HPDD", null);
        assertEquals(5, cis.size());
        assertEquals("CentOS 6.7 x86_64 (BUILD)", cis.get(0).mName);
        assertEquals("http://build.lustre.org/builders/CentOS%206.7%20x86_64%20%28BUILD%29/builds/10790",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);

        // ONAP
        cis = extractContinuousIntegrationInfo("Onap", null);
        assertEquals(2, cis.size());
        assertEquals("vfc-nfvo-catalog-master-catalog-verify-python", cis.get(0).mName);
        assertEquals("https://jenkins.onap.org/job/vfc-nfvo-catalog-master-catalog-verify-python/21/",
                cis.get(0).mUrl);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);

        // oVirt
        cis = extractContinuousIntegrationInfo("oVirt", null);
        assertEquals(8, cis.size());
        assertEquals("Check Backport", cis.get(0).mName);
        assertEquals(ContinuousIntegrationInfo.BuildStatus.SUCCESS, cis.get(0).mStatus);
    }

    @Test
    public void testFindContinuousIntegrationLabel() {
        ChangeInfo change = new ChangeInfo();
        assertNull(ContinuousIntegrationHelper.findContinuousIntegrationLabel(change));

        change.labels = new HashMap<>();
        change.labels.put("Code-Review", new LabelInfo());
        change.labels.put("Verified", new LabelInfo());
        assertNull(ContinuousIntegrationHelper.findContinuousIntegrationLabel(change));

        change.labels.put("CI", new LabelInfo());
        assertEquals("CI", ContinuousIntegrationHelper.findContinuousIntegrationLabel(change));
    }

    @Test
    public void testCanReplaceVotes() throws Exception {
        Repository repository = findRepositoryById("LineageOS");
        ContinuousIntegrationInfo job = new ContinuousIntegrationInfo("GitHub Actions",
                "https://github.com/", ContinuousIntegrationInfo.BuildStatus.SUCCESS);
        ContinuousIntegrationInfo jobWithoutUrl = new ContinuousIntegrationInfo("job",
                null, ContinuousIntegrationInfo.BuildStatus.SUCCESS);
        ApprovalInfo bot = createVote("github-actions-no-perms", 1);
        ApprovalInfo reviewer = createVote("Somebody", 1);
        ApprovalInfo noVote = createVote("Somebody", 0);

        LabelInfo label = new LabelInfo();
        label.all = new ApprovalInfo[]{noVote, bot};
        assertTrue(ContinuousIntegrationHelper.canReplaceVotes(
                label, Collections.singletonList(job), repository));
        assertFalse(ContinuousIntegrationHelper.canReplaceVotes(
                label, Collections.singletonList(jobWithoutUrl), repository));
        assertFalse(ContinuousIntegrationHelper.canReplaceVotes(
                label, Collections.emptyList(), repository));

        label.all = new ApprovalInfo[]{bot, reviewer};
        assertFalse(ContinuousIntegrationHelper.canReplaceVotes(
                label, Collections.singletonList(job), repository));
    }

    private ApprovalInfo createVote(String name, int value) {
        ApprovalInfo approval = new ApprovalInfo();
        approval.owner = new AccountInfo();
        approval.owner.name = name;
        approval.value = value;
        return approval;
    }

    private List<ContinuousIntegrationInfo> extractContinuousIntegrationInfo(
            final String id, @Nullable final Integer number) throws Exception {
        final Repository repository = findRepositoryById(id);

        Type type = new TypeToken<List<ChangeMessageInfo>>(){}.getType();
        String testName = id.toLowerCase().replaceAll(" ", "");
        if (number != null) {
            testName += "-" + number;
        }
        List<ChangeMessageInfo> messages =
                TestUtils.loadJson(type, "/com/ruesga/rview/misc/ci-" + testName + ".txt");

        List<ContinuousIntegrationInfo> cis =
                ContinuousIntegrationHelper.extractContinuousIntegrationInfo(
                        DEFAULT_PATCHSET_NUMBER,
                        messages.toArray(new ChangeMessageInfo[0]),
                        repository);
        Collections.sort(cis);
        return cis;
    }

    private void addRepository(String name, String url, String ciAccounts) {
        Repository repository = new Repository(name, url, false);
        repository.mCiAccounts = ciAccounts;
        repositories.add(repository);
    }

    private Repository findRepositoryById(String id) throws IOException {
        for (Repository repository : repositories) {
            if (repository.mName.equals(id)) {
                return repository;
            }
        }
        throw new IOException("Repository not found");
    }
}
