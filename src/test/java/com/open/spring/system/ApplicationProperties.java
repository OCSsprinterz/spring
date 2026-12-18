package com.open.spring.system;

import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mock.env.MockEnvironment;

/** Settings as application.properties ships them, so tests use its defaults instead of copying them. */
public final class ApplicationProperties {
    private ApplicationProperties() {}

    /** The value of key, with each placeholder's default rather than this machine's environment. */
    public static String get(String key) {
        var environment = new MockEnvironment();
        try {
            environment.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return environment.getRequiredProperty(key);
    }
}
