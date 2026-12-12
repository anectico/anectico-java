package com.anectico;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Properties;

final class Version {
    static final String SDK_NAME = "anectico-java";
    static final String LANGUAGE = "java";
    static final String VERSION = load();
    static final String USER_AGENT = SDK_NAME + "/" + VERSION;
    static final Map<String, String> HEADERS = Map.of(
        "User-Agent", USER_AGENT,
        "X-Anectico-SDK-Name", SDK_NAME,
        "X-Anectico-SDK-Version", VERSION,
        "X-Anectico-SDK-Language", LANGUAGE);

    private Version() {
    }

    private static String load() {
        try (InputStream stream = Version.class.getResourceAsStream("sdk.properties")) {
            if (stream == null) {
                throw new IllegalStateException("anectico: sdk.properties is missing from the package");
            }
            Properties properties = new Properties();
            properties.load(stream);
            String value = properties.getProperty("version", "").trim();
            if (value.isEmpty() || value.startsWith("$") || value.startsWith("v")) {
                throw new IllegalStateException("anectico: the package version was not stamped at build time");
            }
            return value;
        } catch (IOException exception) {
            throw new IllegalStateException("anectico: sdk.properties cannot be read", exception);
        }
    }
}
