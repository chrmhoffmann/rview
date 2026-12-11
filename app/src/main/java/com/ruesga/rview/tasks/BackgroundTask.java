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
package com.ruesga.rview.tasks;

import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import androidx.annotation.MainThread;
import androidx.annotation.WorkerThread;

/**
 * Runs some work in a background thread and delivers its result in the main thread, like the
 * deprecated AsyncTask. The result isn't delivered if the task was cancelled.
 */
public abstract class BackgroundTask<Result> {

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "BackgroundTask");
        thread.setDaemon(true);
        return thread;
    });
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private volatile boolean mCancelled;
    private Thread mThread;

    @WorkerThread
    protected abstract Result doInBackground();

    @MainThread
    protected void onPostExecute(Result result) {
    }

    @MainThread
    public final void execute() {
        // Exceptions aren't caught, so they crash the app like they did with AsyncTask
        EXECUTOR.execute(() -> {
            synchronized (this) {
                if (mCancelled) {
                    return;
                }
                mThread = Thread.currentThread();
            }
            final Result result;
            try {
                result = doInBackground();
            } finally {
                synchronized (this) {
                    mThread = null;
                    // Don't leave the interrupted flag in a thread of the pool
                    Thread.interrupted();
                }
            }
            HANDLER.post(() -> {
                if (!mCancelled) {
                    onPostExecute(result);
                }
            });
        });
    }

    /**
     * Cancels the task, so its result is never delivered.
     *
     * @param mayInterruptIfRunning whether to interrupt the thread if the work is running
     */
    public final void cancel(boolean mayInterruptIfRunning) {
        synchronized (this) {
            mCancelled = true;
            if (mayInterruptIfRunning && mThread != null) {
                mThread.interrupt();
            }
        }
    }

    public final boolean isCancelled() {
        return mCancelled;
    }
}
