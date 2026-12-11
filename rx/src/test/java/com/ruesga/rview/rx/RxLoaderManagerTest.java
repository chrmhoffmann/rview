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

import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import io.reactivex.plugins.RxJavaPlugins;
import io.reactivex.schedulers.TestScheduler;
import io.reactivex.subjects.PublishSubject;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
public class RxLoaderManagerTest {

    private static PublishSubject<String> sSubject;

    private static class Recorder extends RxLoaderObserver<String> {
        private final List<String> mEvents = new ArrayList<>();

        @Override
        public void onStarted() {
            mEvents.add("started");
        }

        @Override
        public void onNext(String value) {
            mEvents.add(value);
        }

        @Override
        public void onError(Throwable error) {
            mEvents.add("error");
        }

        @Override
        public void onComplete() {
            mEvents.add("completed");
        }

        private void assertEvents(String... events) {
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(Arrays.asList(events), mEvents);
            mEvents.clear();
        }
    }

    public static class TestActivity extends FragmentActivity {
        private final Recorder mObserver = new Recorder();
        private RxLoader1<String, String> mLoader;

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            mLoader = RxLoaderManager.get(this).create(
                    "test", prefix -> sSubject.map(v -> prefix + v), mObserver);
        }
    }

    public static class TestFragment extends Fragment {
        private final Recorder mObserver = new Recorder();
        private RxLoader<String> mLoader;

        @Nullable
        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                @Nullable Bundle savedInstanceState) {
            return new View(getContext());
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
            mLoader = RxLoaderManager.get(this).create(sSubject, mObserver);
        }
    }

    private final AtomicReference<Throwable> mUncaught = new AtomicReference<>();

    @Before
    public void setUp() {
        sSubject = PublishSubject.create();
        RxJavaPlugins.setErrorHandler(mUncaught::set);
    }

    @After
    public void tearDown() {
        RxJavaPlugins.reset();
    }

    @Test
    public void testStartAndRestart() {
        TestActivity activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        activity.mObserver.assertEvents();
        activity.mLoader.start("a");
        activity.mLoader.start("b");
        sSubject.onNext("1");
        activity.mObserver.assertEvents("started", "a1");
        activity.mLoader.restart("c");
        sSubject.onNext("2");
        sSubject.onComplete();
        activity.mObserver.assertEvents("started", "c2", "completed");
    }

    @Test
    public void testClear() {
        TestActivity activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        activity.mLoader.start("a");
        activity.mLoader.clear();
        assertFalse(sSubject.hasObservers());
        sSubject.onNext("1");
        activity.mObserver.assertEvents("started");
        activity.mLoader.restart("b");
        sSubject.onError(new IllegalStateException());
        activity.mObserver.assertEvents("started", "error");
    }

    @Test
    public void testActivityRecreation() {
        ActivityController<TestActivity> controller =
                Robolectric.buildActivity(TestActivity.class).setup();
        controller.get().mLoader.start("a");
        controller.recreate();
        controller.get().mObserver.assertEvents("started");
        sSubject.onNext("1");
        controller.get().mObserver.assertEvents("a1");
        sSubject.onComplete();
        controller.get().mObserver.assertEvents("completed");
        controller.recreate();
        controller.get().mObserver.assertEvents("a1", "completed");

        // A cleared loader doesn't deliver anything
        controller.get().mLoader.clear();
        controller.recreate();
        controller.get().mObserver.assertEvents();
    }

    @Test
    public void testCancelWhenFinished() {
        ActivityController<TestActivity> controller =
                Robolectric.buildActivity(TestActivity.class).setup();
        controller.get().mLoader.start("a");
        controller.get().finish();
        controller.pause().stop().destroy();
        assertFalse(sSubject.hasObservers());
    }

    @Test
    public void testFragmentWithoutView() {
        FragmentActivity activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        TestFragment fragment = new TestFragment();
        activity.getSupportFragmentManager().beginTransaction()
                .add(android.R.id.content, fragment, "f").commitNow();
        fragment.mLoader.start();
        fragment.mObserver.assertEvents("started");

        // The view is destroyed but the request continues
        activity.getSupportFragmentManager().beginTransaction().detach(fragment).commitNow();
        sSubject.onNext("1");
        fragment.mObserver.assertEvents();
        activity.getSupportFragmentManager().beginTransaction().attach(fragment).commitNow();
        fragment.mObserver.assertEvents("started", "1");

        activity.getSupportFragmentManager().beginTransaction().remove(fragment).commitNow();
        assertFalse(sSubject.hasObservers());
    }

    @Test
    public void testSafeObservable() {
        assertEquals("1", SafeObservable.fromCallable(() -> "1").blockingFirst());
        assertSame(Empty.NULL, SafeObservable.<Object>fromNullCallable(
                () -> Collections.emptyIterator().next()).blockingFirst());

        // Errors after the observable was disposed are ignored
        TestScheduler scheduler = new TestScheduler();
        final AtomicReference<io.reactivex.disposables.Disposable> d = new AtomicReference<>();
        d.set(SafeObservable.fromCallable(() -> {
            d.get().dispose();
            throw new IllegalStateException();
        }).subscribeOn(scheduler).subscribe(v -> { }, e -> { }));
        scheduler.triggerActions();
        assertNull(mUncaught.get());

        // Disposed before execution skips callable
        AtomicInteger calls = new AtomicInteger();
        SafeObservable.fromCallable(() -> {
            calls.incrementAndGet();
            return "ignored";
        }).subscribeOn(scheduler).subscribe().dispose();
        scheduler.triggerActions();
        assertEquals(0, calls.get());
    }

    @Test
    public void testActivityDestroyedDetachesObserver() {
        ActivityController<TestActivity> controller =
                Robolectric.buildActivity(TestActivity.class).setup();
        TestActivity activity = controller.get();
        activity.mLoader.start("a");
        activity.mObserver.assertEvents("started");

        controller.pause().stop().destroy();
        sSubject.onNext("1");
        activity.mObserver.assertEvents();
    }

    @Test
    public void testReentrantClearOnRecreation() {
        ActivityController<TestActivity> controller =
                Robolectric.buildActivity(TestActivity.class).setup();
        controller.get().mLoader.start("a");
        sSubject.onNext("1");
        sSubject.onComplete();
        controller.get().mObserver.assertEvents("started", "a1", "completed");

        final AtomicReference<RxLoader<String>> loaderRef = new AtomicReference<>();
        final Recorder recorder = new Recorder() {
            @Override
            public void onNext(String value) {
                super.onNext(value);
                loaderRef.get().clear();
            }
        };
        controller.recreate();
        loaderRef.set(RxLoaderManager.get(controller.get()).create("test", sSubject, recorder));
        recorder.assertEvents("a1");
    }

    @Test
    public void testReentrantRestartInOnNext() {
        TestActivity activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        Recorder initialRecorder = new Recorder();
        RxLoader1<String, String> loader = RxLoaderManager.get(activity).create(
                "reentrant", prefix -> sSubject.map(v -> prefix + v), initialRecorder);
        loader.start("a");
        sSubject.onNext("1");
        sSubject.onComplete();
        initialRecorder.assertEvents("started", "a1", "completed");

        sSubject = PublishSubject.create();
        final AtomicReference<RxLoader1<String, String>> loaderRef = new AtomicReference<>();
        final Recorder reentrantRecorder = new Recorder() {
            private boolean mRestarted;

            @Override
            public void onNext(String value) {
                super.onNext(value);
                if (!mRestarted) {
                    mRestarted = true;
                    loaderRef.get().restart("b");
                }
            }
        };
        loaderRef.set(RxLoaderManager.get(activity).create(
                "reentrant", prefix -> sSubject.map(v -> prefix + v), reentrantRecorder));
        reentrantRecorder.assertEvents("a1", "started");
    }

    @Test
    public void testStartSkipsFactoryWhenAlreadyStarted() {
        TestActivity activity = Robolectric.buildActivity(TestActivity.class).setup().get();
        AtomicInteger calls1 = new AtomicInteger();
        AtomicInteger calls2 = new AtomicInteger();
        RxLoader1<String, String> loader1 = RxLoaderManager.get(activity).create(
                "l1", arg -> {
                    calls1.incrementAndGet();
                    return sSubject;
                }, new Recorder());
        RxLoader2<String, String, String> loader2 = RxLoaderManager.get(activity).create(
                "l2", (a, b) -> {
                    calls2.incrementAndGet();
                    return sSubject;
                }, new Recorder());

        loader1.start("x").start("y");
        loader2.start("x", "y").start("z", "w");
        assertEquals(1, calls1.get());
        assertEquals(1, calls2.get());
    }
}
