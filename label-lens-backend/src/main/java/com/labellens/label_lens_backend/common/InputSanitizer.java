package com.labellens.label_lens_backend.common;

import java.util.regex.Pattern;

/**
 * Normalises free text from users before it is stored or placed in an AI prompt:
 * removes control and zero-width characters, normalises line endings and trims.
 * Output escaping for HTML is handled by React; this is about data hygiene.
 */
public final class InputSanitizer {

    private static final Pattern CONTROL = Pattern.compile("[\\p{Cntrl}&&[^\\n\\t]]");
    private static final Pattern INVISIBLE = Pattern.compile("[\\u200B-\\u200F\\u2028\\u2029\\u202A-\\u202E\\u2060-\\u2064\\uFEFF]");

    private InputSanitizer() {
    }

    public static String clean(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replace("\r\n", "\n").replace('\r', '\n');
        cleaned = INVISIBLE.matcher(CONTROL.matcher(cleaned).replaceAll("")).replaceAll("");
        cleaned = cleaned.replaceAll("[ \\t]{2,}", " ").replaceAll("\n{3,}", "\n\n").strip();
        return cleaned.isEmpty() ? null : cleaned;
    }
}
