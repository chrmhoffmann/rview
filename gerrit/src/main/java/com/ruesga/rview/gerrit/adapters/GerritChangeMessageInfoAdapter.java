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
package com.ruesga.rview.gerrit.adapters;

import com.google.gson.Gson;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.ruesga.rview.gerrit.model.AccountInfo;
import com.ruesga.rview.gerrit.model.ChangeMessageInfo;

import java.io.IOException;

/**
 * Since 3.9, messages don't include account names, but a reference to the account
 * (<code>&lt;GERRIT_ACCOUNT_1000096&gt;</code>) which the client must resolve.
 */
public class GerritChangeMessageInfoAdapter implements TypeAdapterFactory {

    @Override
    @SuppressWarnings("unchecked")
    public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
        if (!ChangeMessageInfo.class.isAssignableFrom(type.getRawType())) {
            return null;
        }
        final TypeAdapter<ChangeMessageInfo> delegate =
                (TypeAdapter<ChangeMessageInfo>) gson.getDelegateAdapter(this, type);
        return (TypeAdapter<T>) new TypeAdapter<ChangeMessageInfo>() {
            @Override
            public void write(JsonWriter out, ChangeMessageInfo value) throws IOException {
                delegate.write(out, value);
            }

            @Override
            public ChangeMessageInfo read(JsonReader in) throws IOException {
                ChangeMessageInfo info = delegate.read(in);
                if (info == null) {
                    return null;
                }
                if (info.message != null && info.accountsInMessage != null) {
                    for (AccountInfo account : info.accountsInMessage) {
                        if (account == null) {
                            continue;
                        }
                        info.message = info.message.replace(
                                "<GERRIT_ACCOUNT_" + account.accountId + ">",
                                toDisplayName(account));
                    }
                }
                return info;
            }
        };
    }

    private static String toDisplayName(AccountInfo account) {
        if (!isEmpty(account.displayName)) {
            return account.displayName;
        }
        if (!isEmpty(account.name)) {
            return account.name;
        }
        if (!isEmpty(account.username)) {
            return account.username;
        }
        return !isEmpty(account.email) ? account.email : String.valueOf(account.accountId);
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }
}
