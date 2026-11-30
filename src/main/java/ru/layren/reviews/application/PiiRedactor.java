package ru.layren.reviews.application;

import java.util.regex.Pattern;

public final class PiiRedactor {
    private static final Pattern EMAIL = Pattern.compile("(?i)[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<!\\p{L})(?:\\+?\\d[\\d() .-]{7,}\\d)(?!\\p{L})");
    private static final Pattern NAME_BEFORE_COMMA = Pattern.compile(
            "(?<!\\p{L})\\p{Lu}[\\p{L}]{1,30}(?=\\s*,)", Pattern.UNICODE_CHARACTER_CLASS);

    public String redact(String text) {
        String withoutEmails = EMAIL.matcher(text).replaceAll("<EMAIL>");
        String withoutPhones = PHONE.matcher(withoutEmails).replaceAll("<PHONE>");
        return NAME_BEFORE_COMMA.matcher(withoutPhones).replaceAll("<NAME>");
    }
}
