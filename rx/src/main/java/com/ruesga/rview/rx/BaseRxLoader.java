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

import android.os.Handler;
import android.os.Looper;

import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;

abstract class BaseRxLoader<T> {
    private final LoaderStore mStore;
    private final String mTag;
    // The store only has a weak reference to the observer
    private final RxLoaderObserver<T> mObserver;

    BaseRxLoader(LoaderStore store, String tag, RxLoaderObserver<T> observer) {
        mStore = store;
        mTag = tag;
        mObserver = observer;

        LoaderSubscription<T> subscription = mStore.get(mTag);
        if (subscription != null) {
            final int detachCount = mStore.getDetachCount();
            new Handler(Looper.getMainLooper()).post(() -> {
                if (mStore.getDetachCount() == detachCount
                        && mStore.get(mTag) == subscription
                        && !subscription.isDisposed()) {
                    subscription.attach(observer);
                }
            });
        }
    }

    boolean isStarted() {
        return mStore.get(mTag) != null;
    }

    void startRequest(Observable<T> observable) {
        if (!isStarted()) {
            subscribe(observable);
        }
    }

    void restartRequest(Observable<T> observable) {
        LoaderSubscription<T> subscription = mStore.get(mTag);
        if (subscription != null) {
            subscription.dispose();
        }
        subscribe(observable);
    }

    void notifyError(Throwable cause) {
        mObserver.onError(cause);
    }

    private void subscribe(Observable<T> observable) {
        LoaderSubscription<T> subscription = new LoaderSubscription<>();
        mStore.put(mTag, subscription);
        subscription.attach(mObserver);
        if (!subscription.isDisposed()) {
            observable.observeOn(AndroidSchedulers.mainThread()).subscribe(subscription);
        }
    }

    /**
     * Cancels the request and forgets its result. {@code restart()} must be used to start a new
     * request after calling {@code clear()}.
     */
    public void clear() {
        LoaderSubscription<T> subscription = mStore.get(mTag);
        if (subscription != null) {
            subscription.clear();
        }
    }
}
