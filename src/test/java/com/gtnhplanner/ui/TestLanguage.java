package com.gtnhplanner.ui;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import net.minecraft.util.StringTranslate;

public final class TestLanguage {

    private TestLanguage() {}

    public static void loadEnglish() throws IOException {
        final String path = "/assets/gtnhplanner/lang/en_US.lang";
        try (InputStream lang = TestLanguage.class.getResourceAsStream(path)) {
            StringTranslate.inject(Objects.requireNonNull(lang, path));
        }
    }
}
