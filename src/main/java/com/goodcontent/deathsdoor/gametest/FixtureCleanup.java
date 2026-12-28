package com.goodcontent.deathsdoor.gametest;

/** Execute every owned cleanup action without masking the original test result. */
final class FixtureCleanup {
    private FixtureCleanup() {}

    static Throwable attempt(Throwable first, Runnable... actions) {
        for (Runnable action : actions) {
            try { action.run(); }
            catch (RuntimeException | Error failure) {
                if (first == null) first = failure;
                else if (first != failure) first.addSuppressed(failure);
            }
        }
        return first;
    }

    static void report(net.minecraft.gametest.framework.GameTestHelper helper, Throwable failure) {
        if (failure == null) helper.succeed();
        else {
            failure.printStackTrace();
            helper.fail(failure.toString());
        }
    }
}
