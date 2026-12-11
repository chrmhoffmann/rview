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
package com.ruesga.rview.attachments.services;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.app.job.JobWorkItem;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.ruesga.rview.attachments.Attachment;
import com.ruesga.rview.attachments.AttachmentsProvider;
import com.ruesga.rview.attachments.AttachmentsProviderFactory;
import com.ruesga.rview.attachments.R;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import androidx.core.content.IntentCompat;

/**
 * Uploads the content of the attachments in a job, so the system doesn't kill the upload when the
 * user leaves the app just after sending the message.
 */
public class AttachmentsContentUploadService extends JobService {

    private static final String TAG = "AttachUploadService";

    private static final String EXTRA_ATTACHMENTS = "attachments";

    private static final int JOB_ID = 1001;

    private static final ExecutorService sExecutor = Executors.newSingleThreadExecutor();

    private volatile boolean mStopped;

    public static void enqueueWork(Context context, ArrayList<Attachment> attachments) {
        if (context == null || attachments == null || attachments.isEmpty()) {
            return;
        }
        Intent work = new Intent();
        work.putParcelableArrayListExtra(EXTRA_ATTACHMENTS, attachments);
        JobInfo job = new JobInfo.Builder(JOB_ID,
                new ComponentName(context, AttachmentsContentUploadService.class))
                .setOverrideDeadline(0)
                .build();
        context.getSystemService(JobScheduler.class).enqueue(job, new JobWorkItem(work));
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        mStopped = false;
        sExecutor.execute(() -> processWork(params));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        // Start again later with the work that wasn't completed
        mStopped = true;
        return true;
    }

    private void processWork(JobParameters params) {
        try {
            // The job finishes when there isn't more work
            JobWorkItem item;
            while (!mStopped && (item = params.dequeueWork()) != null) {
                final Intent work = item.getIntent();
                work.setExtrasClassLoader(Attachment.class.getClassLoader());
                final List<Attachment> attachments = IntentCompat.getParcelableArrayListExtra(
                        work, EXTRA_ATTACHMENTS, Attachment.class);
                if (attachments != null) {
                    performUpload(getApplicationContext(), attachments);
                }
                params.completeWork(item);
            }
        } catch (SecurityException | IllegalArgumentException ex) {
            // The system stopped the job meanwhile
            Log.w(TAG, "The job was stopped", ex);
        }
    }

    private static void performUpload(Context ctx, List<Attachment> attachments) {
        AttachmentsProvider provider = AttachmentsProviderFactory.getAttachmentProvider(ctx);
        if (!provider.isSupported()) {
            Log.w(TAG, "Can't upload attachments. Provider is not supported");
            notifyUploadError(ctx);
            return;
        }

        // Upload every attachment
        if (!provider.uploadAttachmentsContent(attachments)) {
            Log.w(TAG, "Failed to upload all attachments's content");
            notifyUploadError(ctx);
        }
    }

    private static void notifyUploadError(Context ctx) {
        Handler handler = new Handler(Looper.getMainLooper());
        handler.post(() -> Toast.makeText(ctx,
                R.string.attachment_cannot_upload_attachment,
                Toast.LENGTH_SHORT).show());
    }
}
