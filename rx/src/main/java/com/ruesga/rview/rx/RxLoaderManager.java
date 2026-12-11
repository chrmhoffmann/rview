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

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelProvider;
import io.reactivex.Observable;
import io.reactivex.functions.BiFunction;
import io.reactivex.functions.Function;

/**
 * Manages requests that survive to the recreation of the activity or the fragment that owns them.
 * The loaders must be created every time that the owner (or its view) is created. If there is
 * already a request with the same tag, the observer receives its current state.
 */
public class RxLoaderManager {
    private static final String DEFAULT_TAG = "default";

    private final LoaderStore mStore;

    private RxLoaderManager(LoaderStore store) {
        mStore = store;
    }

    public static RxLoaderManager get(FragmentActivity activity) {
        final LoaderStore store = new ViewModelProvider(activity).get(LoaderStore.class);
        if (activity.getLifecycle().getCurrentState() != Lifecycle.State.DESTROYED
                && store.tryStartObservingLifecycle()) {
            activity.getLifecycle().addObserver(new LifecycleEventObserver() {
                @Override
                public void onStateChanged(
                        @NonNull LifecycleOwner source, @NonNull Lifecycle.Event event) {
                    if (event == Lifecycle.Event.ON_DESTROY) {
                        store.stopObservingLifecycle();
                        store.detachAll();
                        source.getLifecycle().removeObserver(this);
                    }
                }
            });
        }
        return new RxLoaderManager(store);
    }

    public static RxLoaderManager get(Fragment fragment) {
        final LoaderStore store = new ViewModelProvider(fragment).get(LoaderStore.class);
        if (store.tryStartObservingView()) {
            // Don't notify to a fragment without a view
            fragment.getParentFragmentManager().registerFragmentLifecycleCallbacks(
                    new FragmentManager.FragmentLifecycleCallbacks() {
                        @Override
                        public void onFragmentViewDestroyed(
                                @NonNull FragmentManager fm, @NonNull Fragment f) {
                            if (f == fragment) {
                                store.stopObservingView();
                                store.detachAll();
                                fm.unregisterFragmentLifecycleCallbacks(this);
                            }
                        }

                        @Override
                        public void onFragmentDestroyed(
                                @NonNull FragmentManager fm, @NonNull Fragment f) {
                            if (f == fragment) {
                                store.stopObservingView();
                                store.detachAll();
                                fm.unregisterFragmentLifecycleCallbacks(this);
                            }
                        }
                    }, false);
        }
        return new RxLoaderManager(store);
    }

    public <T> RxLoader<T> create(Observable<T> observable, RxLoaderObserver<T> observer) {
        return create(DEFAULT_TAG, observable, observer);
    }

    public <T> RxLoader<T> create(
            String tag, Observable<T> observable, RxLoaderObserver<T> observer) {
        return new RxLoader<>(mStore, tag, observable, observer);
    }

    public <A, T> RxLoader1<A, T> create(
            Function<A, Observable<T>> function, RxLoaderObserver<T> observer) {
        return create(DEFAULT_TAG, function, observer);
    }

    public <A, T> RxLoader1<A, T> create(
            String tag, Function<A, Observable<T>> function, RxLoaderObserver<T> observer) {
        return new RxLoader1<>(mStore, tag, function, observer);
    }

    public <A, B, T> RxLoader2<A, B, T> create(
            BiFunction<A, B, Observable<T>> function, RxLoaderObserver<T> observer) {
        return create(DEFAULT_TAG, function, observer);
    }

    public <A, B, T> RxLoader2<A, B, T> create(
            String tag, BiFunction<A, B, Observable<T>> function, RxLoaderObserver<T> observer) {
        return new RxLoader2<>(mStore, tag, function, observer);
    }
}
