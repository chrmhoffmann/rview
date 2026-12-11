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

import io.reactivex.Observable;
import io.reactivex.functions.BiFunction;

public class RxLoader2<A, B, T> extends BaseRxLoader<T> {
    private final BiFunction<A, B, Observable<T>> mFunction;

    RxLoader2(LoaderStore store, String tag, BiFunction<A, B, Observable<T>> function,
            RxLoaderObserver<T> observer) {
        super(store, tag, observer);
        mFunction = function;
    }

    /**
     * Starts the request, unless it was already requested
     */
    public RxLoader2<A, B, T> start(A arg1, B arg2) {
        if (isStarted()) {
            return this;
        }
        try {
            startRequest(mFunction.apply(arg1, arg2));
        } catch (Throwable cause) {
            notifyError(cause);
        }
        return this;
    }

    public RxLoader2<A, B, T> restart(A arg1, B arg2) {
        try {
            restartRequest(mFunction.apply(arg1, arg2));
        } catch (Throwable cause) {
            notifyError(cause);
        }
        return this;
    }
}
