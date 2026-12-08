package com.btvolumetuner.core;

import java.util.Objects;

/** Small assertion helpers for the zero-dependency core test runner. */
public final class TestAssert {
    private TestAssert() {
    }

    @FunctionalInterface
    public interface ThrowingRunnable {
        void run() throws Throwable;
    }

    public static void fail(String message) {
        throw new AssertionError(message == null ? "Assertion failed" : message);
    }

    public static void assertTrue(boolean condition) {
        assertTrue(condition, "Expected condition to be true");
    }

    public static void assertTrue(boolean condition, String message) {
        if (!condition) {
            fail(message);
        }
    }

    public static void assertFalse(boolean condition) {
        assertFalse(condition, "Expected condition to be false");
    }

    public static void assertFalse(boolean condition, String message) {
        if (condition) {
            fail(message);
        }
    }

    public static void assertEquals(Object expected, Object actual) {
        assertEquals(expected, actual, null);
    }

    public static void assertEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            fail(formatEqualityMessage(expected, actual, message));
        }
    }

    public static void assertEquals(long expected, long actual) {
        if (expected != actual) {
            fail("Expected <" + expected + "> but was <" + actual + ">");
        }
    }

    public static void assertEquals(double expected, double actual, double delta) {
        if (Double.compare(expected, actual) != 0
                && !(Math.abs(expected - actual) <= delta)) {
            fail("Expected <" + expected + "> but was <" + actual + "> (delta <" + delta + ">)");
        }
    }

    public static void assertNotNull(Object value) {
        if (value == null) {
            fail("Expected a non-null value");
        }
    }

    public static <T extends Throwable> T assertThrows(Class<T> expectedType, ThrowingRunnable action) {
        Objects.requireNonNull(expectedType, "expectedType");
        Objects.requireNonNull(action, "action");
        try {
            action.run();
        } catch (Throwable actual) {
            if (expectedType.isInstance(actual)) {
                return expectedType.cast(actual);
            }
            throw new AssertionError(
                    "Expected " + expectedType.getName() + " but caught " + actual.getClass().getName(),
                    actual);
        }
        throw new AssertionError("Expected " + expectedType.getName() + " to be thrown");
    }

    private static String formatEqualityMessage(Object expected, Object actual, String message) {
        String detail = "Expected <" + expected + "> but was <" + actual + ">";
        return message == null || message.isEmpty() ? detail : message + ": " + detail;
    }
}
