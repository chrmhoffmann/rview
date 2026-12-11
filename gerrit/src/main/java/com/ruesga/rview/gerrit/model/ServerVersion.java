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
package com.ruesga.rview.gerrit.model;

import com.ruesga.rview.gerrit.GerritApi;

import java.util.Locale;

/**
 * Server version [mayor.minor.build]
 */
public class ServerVersion {
    public int major;
    public int minor;
    public String build;

    public ServerVersion(String version) {
        if (isEmpty(version)) {
            return;
        }
        int dash = version.indexOf('-');
        String base = dash >= 0 ? version.substring(0, dash) : version;
        String suffix = dash >= 0 ? version.substring(dash + 1) : null;
        String[] v = base.split("\\.");
        if (v.length > 1) {
            major = readSafeValue(v[0]);
            minor = readSafeValue(v[1]);
            if (v.length > 2) {
                int secondDot = base.indexOf('.', base.indexOf('.') + 1);
                build = version.substring(secondDot + 1);
            } else {
                build = suffix;
            }
        } else {
            build = version;
        }
    }

    private ServerVersion(int major, int minor, String build) {
        this.major = major;
        this.minor = minor;
        this.build = build;
    }

    /**
     * Returns a comparable representation of the version. The minor number always takes two
     * decimal digits, so 3.2 is 3.02 and 3.15 is 3.15 (otherwise 3.15 would be lower than 3.2).
     * Any version expressed as a double (including the ones in {@code @Since} and {@code @Until}
     * annotations) must use this same notation.
     */
    public double getVersion() {
        return (major * 100 + minor) / 100d;
    }

    public boolean isDevelopmentVersion() {
        return major == 0 && minor == 0 && !isEmpty(build);
    }

    public ServerVersion createDevelopmentVersion() {
        // Assume that development versions support everything we know about
        int devMajor = (int) GerritApi.API_VERSION;
        int devMinor = (int) Math.round((GerritApi.API_VERSION - devMajor) * 100);
        return new ServerVersion(devMajor, devMinor, build);
    }

    private static int readSafeValue(String v) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException nfe) {
            return 0;
        }
    }

    @Override
    public String toString() {
        if (isEmpty(build)) {
            return String.format(Locale.US, "%d.%d", major, minor);
        }
        return String.format(Locale.US, "%d.%d.%s", major, minor, build);
    }

    private static boolean isEmpty(String src) {
        return src == null || src.length() == 0;
    }
}
