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
import io.reactivex.functions.Function;

public class RxLoader1<A, T> extends BaseRxLoader<T> {
    private final Function<A, Observable<T>> mFunction;

    RxLoader1(LoaderStore store, String tag, Function<A, Observable<T>> function,
            RxLoaderObserver<T> observer) {
        super(store, tag, observer);
        mFunction = function;
    }

    /**
     * Starts the request, unless it was already requested
     */
    public RxLoader1<A, T> start(A arg) {
        if (isStarted()) {
            return this;
        }
        try {
            startRequest(mFunction.apply(arg));
        } catch (Throwable cause) {
            notifyError(cause);
        }
        return this;
    }

    public RxLoader1<A, T> restart(A arg) {
        try {
            restartRequest(mFunction.apply(arg));
        } catch (Throwable cause) {
            notifyError(cause);
        }
        return this;
    }
}
