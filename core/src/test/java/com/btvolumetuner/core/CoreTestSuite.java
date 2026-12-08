package com.btvolumetuner.core;

import java.util.ArrayList;
import java.util.List;

/** Zero-dependency test runner for core tests. */
public final class CoreTestSuite {
    @FunctionalInterface
    private interface TestBody {
        void run() throws Throwable;
    }

    private static final class TestCase {
        private final String name;
        private final TestBody body;

        private TestCase(String name, TestBody body) {
            this.name = name;
            this.body = body;
        }
    }

    private CoreTestSuite() {
    }

    public static void main(String[] args) {
        List<TestCase> tests = new ArrayList<>();
        tests.add(new TestCase("assertTrue accepts true", () -> TestAssert.assertTrue(true)));
        tests.add(new TestCase("assertFalse accepts false", () -> TestAssert.assertFalse(false)));
        tests.add(new TestCase("assertEquals compares values", () -> TestAssert.assertEquals("core", "core")));
        tests.add(new TestCase("assertThrows returns expected exception", () -> {
            IllegalArgumentException exception = TestAssert.assertThrows(
                    IllegalArgumentException.class,
                    () -> { throw new IllegalArgumentException("expected"); });
            TestAssert.assertEquals("expected", exception.getMessage());
        }));

        int failures = 0;
        for (TestCase test : tests) {
            try {
                test.body.run();
                System.out.println("[PASS] " + test.name);
            } catch (Throwable failure) {
                failures++;
                System.err.println("[FAIL] " + test.name + ": " + failure);
                failure.printStackTrace(System.err);
            }
        }

        System.out.println("Core tests: " + (tests.size() - failures) + " passed, " + failures + " failed");
        if (failures != 0) {
            System.exit(1);
        }
    }
}
