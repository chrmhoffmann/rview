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
package com.ruesga.rview.misc;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import okhttp3.HttpUrl;

import static org.junit.Assert.assertEquals;

public class RepositoryLogoHelperTest {

    private static final HttpUrl PAGE = HttpUrl.get("https://example.com/gerrit/");

    @Test
    public void testParseIcons() {
        final String html = "<html><head><LINK rel='stylesheet' href='style.css'>"
                + "<link rel=\"icon\" type=\"image/svg+xml\" href=\"/logo.svg\">"
                + "<link rel=\"shortcut icon\" href=\"favicon.ico\">"
                + "<link href=/touch.png?a=1&amp;b=2 rel=apple-touch-icon>"
                + "<link rel=\"mask-icon\" href=\"mask.png\"></head></html>";
        assertEquals(Arrays.asList(
                HttpUrl.get("https://example.com/touch.png?a=1&b=2"),
                HttpUrl.get("https://example.com/gerrit/favicon.ico")),
                RepositoryLogoHelper.parseIcons(PAGE, html));
    }

    @Test
    public void testParseIconsWithoutIcons() {
        assertEquals(Collections.emptyList(), RepositoryLogoHelper.parseIcons(PAGE,
                "<link rel=\"icon\"><link href=\"a.png\"><link rel=\"icon\" href=\"data:,\">"));
    }
}
