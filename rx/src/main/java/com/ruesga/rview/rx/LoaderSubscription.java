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

import java.lang.ref.WeakReference;

import io.reactivex.Observer;
import io.reactivex.disposables.Disposable;

/**
 * Caches the state of a request, so it could be delivered to other observer when the activity or
 * the fragment is recreated.
 */
class LoaderSubscription<T> implements Observer<T> {
    private WeakReference<RxLoaderObserver<T>> mObserver = new WeakReference<>(null);
    private Disposable mDisposable;
    private volatile boolean mIsDisposed;
    private boolean mIsCleared;
    private boolean mIsCompleted;
    private T mLastValue;
    private Throwable mError;

    void attach(RxLoaderObserver<T> observer) {
        mObserver = new WeakReference<>(observer);
        if (mIsDisposed) {
            return;
        }
        if (!mIsCleared && !mIsCompleted && mError == null) {
            observer.onStarted();
        }
        if (mIsDisposed) {
            return;
        }
        if (mLastValue != null) {
            observer.onNext(mLastValue);
        }
        if (mIsDisposed) {
            return;
        }
        if (mIsCompleted) {
            observer.onComplete();
        } else if (mError != null) {
            observer.onError(mError);
        }
    }

    void detach() {
        mObserver.clear();
    }

    boolean isDisposed() {
        return mIsDisposed;
    }

    void dispose() {
        detach();
        final Disposable d;
        synchronized (this) {
            mIsDisposed = true;
            d = mDisposable;
        }
        if (d != null) {
            d.dispose();
        }
    }

    void clear() {
        dispose();
        mIsCleared = true;
        mIsCompleted = false;
        mLastValue = null;
        mError = null;
    }

    @Override
    public void onSubscribe(Disposable d) {
        final boolean disposed;
        synchronized (this) {
            mDisposable = d;
            disposed = mIsDisposed;
        }
        if (disposed) {
            d.dispose();
        }
    }

    @Override
    public void onNext(T value) {
        if (mIsDisposed) {
            return;
        }
        mLastValue = value;
        final RxLoaderObserver<T> observer = mObserver.get();
        if (observer != null) {
            observer.onNext(value);
        }
    }

    @Override
    public void onError(Throwable error) {
        if (mIsDisposed) {
            return;
        }
        mError = error;
        final RxLoaderObserver<T> observer = mObserver.get();
        if (observer != null) {
            observer.onError(error);
        }
    }

    @Override
    public void onComplete() {
        if (mIsDisposed) {
            return;
        }
        mIsCompleted = true;
        final RxLoaderObserver<T> observer = mObserver.get();
        if (observer != null) {
            observer.onComplete();
        }
    }
}
