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

import java.util.NoSuchElementException;
import java.util.concurrent.Callable;

import io.reactivex.Observable;
import io.reactivex.exceptions.Exceptions;

/**
 * Creates observables which ignore the errors that happen once they were disposed (instead of
 * sending them to the uncaught exception handler, which crashes the application).
 */
public final class SafeObservable {

    private SafeObservable() {
    }

    public static <T> Observable<T> fromCallable(Callable<? extends T> callable) {
        return Observable.create(emitter -> {
            if (emitter.isDisposed()) {
                return;
            }
            final T value;
            try {
                value = callable.call();
                if (value == null) {
                    throw new NullPointerException("Callable returned null");
                }
            } catch (Throwable cause) {
                Exceptions.throwIfFatal(cause);
                emitter.tryOnError(cause);
                return;
            }
            emitter.onNext(value);
            emitter.onComplete();
        });
    }

    /**
     * Same as {@link #fromCallable(Callable)}, but allowing callables that depend on the first
     * value of an empty observable. In that case, the result is {@link Empty#NULL}, so it must
     * only be used when the caller isn't interested in the value.
     */
    @SuppressWarnings("unchecked")
    public static <T> Observable<T> fromNullCallable(Callable<? extends T> callable) {
        return fromCallable(() -> {
            try {
                return callable.call();
            } catch (NoSuchElementException ex) {
                return (T) Empty.NULL;
            }
        });
    }
}
