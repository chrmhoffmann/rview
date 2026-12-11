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
package com.ruesga.rview.rx;

import java.util.HashMap;
import java.util.Map;

import androidx.lifecycle.ViewModel;

/**
 * Holds the requests of an activity or a fragment while it is recreated (e.g. by a rotation).
 */
public class LoaderStore extends ViewModel {
    private final Map<String, LoaderSubscription<?>> mSubscriptions = new HashMap<>();
    private boolean mIsObservingLifecycle;
    private boolean mIsObservingView;
    private int mDetachCount;

    synchronized boolean tryStartObservingLifecycle() {
        if (mIsObservingLifecycle) {
            return false;
        }
        mIsObservingLifecycle = true;
        return true;
    }

    synchronized void stopObservingLifecycle() {
        mIsObservingLifecycle = false;
    }

    synchronized boolean tryStartObservingView() {
        if (mIsObservingView) {
            return false;
        }
        mIsObservingView = true;
        return true;
    }

    synchronized void stopObservingView() {
        mIsObservingView = false;
    }

    synchronized int getDetachCount() {
        return mDetachCount;
    }

    @SuppressWarnings("unchecked")
    synchronized <T> LoaderSubscription<T> get(String tag) {
        return (LoaderSubscription<T>) mSubscriptions.get(tag);
    }

    synchronized void put(String tag, LoaderSubscription<?> subscription) {
        mSubscriptions.put(tag, subscription);
    }

    synchronized void detachAll() {
        mDetachCount++;
        for (LoaderSubscription<?> subscription : mSubscriptions.values()) {
            subscription.detach();
        }
    }

    @Override
    protected synchronized void onCleared() {
        for (LoaderSubscription<?> subscription : mSubscriptions.values()) {
            subscription.clear();
        }
        mSubscriptions.clear();
    }
}
