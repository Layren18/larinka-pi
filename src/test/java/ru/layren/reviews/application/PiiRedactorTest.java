package ru.layren.reviews.application;

import ru.layren.reviews.TestAssertions;

public final class PiiRedactorTest {
    private PiiRedactorTest() { }

    public static void run() {
        PiiRedactor redactor = new PiiRedactor();
        String rawText = "Свяжитесь с Иван, +7-999-123-45-67 или mail@example.com";

        String safeText = redactor.redact(rawText);

        TestAssertions.assertContains(safeText, "<NAME>", "Name should be masked");
        TestAssertions.assertContains(safeText, "<PHONE>", "Phone should be masked");
        TestAssertions.assertContains(safeText, "<EMAIL>", "Email should be masked");
        TestAssertions.assertNotContains(safeText, "Иван", "Raw name must not remain");
        TestAssertions.assertNotContains(safeText, "+7-999-123-45-67", "Raw phone must not remain");
        TestAssertions.assertNotContains(safeText, "mail@example.com", "Raw email must not remain");
    }
}
