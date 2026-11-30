package ru.layren.reviews;

public final class TestAssertions {
    private TestAssertions() { }

    public static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(message + ": expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void assertContains(String text, String expectedPart, String message) {
        assertTrue(text.contains(expectedPart), message + ": missing <" + expectedPart + ">");
    }

    public static void assertNotContains(String text, String forbiddenPart, String message) {
        assertTrue(!text.contains(forbiddenPart), message + ": unexpected <" + forbiddenPart + ">");
    }

    public static <T extends Throwable> T assertThrows(Class<T> expectedType,
            ThrowingRunnable action, String message) {
        try {
            action.run();
        } catch (Throwable actual) {
            if (expectedType.isInstance(actual)) {
                return expectedType.cast(actual);
            }
            throw new AssertionError(message + ": expected " + expectedType.getSimpleName()
                    + " but got " + actual.getClass().getSimpleName(), actual);
        }
        throw new AssertionError(message + ": expected " + expectedType.getSimpleName());
    }

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Exception;
    }
}
