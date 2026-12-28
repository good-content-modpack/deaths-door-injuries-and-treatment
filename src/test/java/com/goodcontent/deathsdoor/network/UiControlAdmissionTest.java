package com.goodcontent.deathsdoor.network;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiControlAdmissionTest {
    @Test void remoteReviewSideEffectsRequirePositiveLocalConsent() {
        for (String op : new String[]{"capture", "presentation"}) {
            assertFalse(UiControlPacket.allowDispatch(op, () -> null));
            assertFalse(UiControlPacket.allowDispatch(op, () -> "false"));
            assertFalse(UiControlPacket.allowDispatch(op, () -> { throw new SecurityException(); }));
            assertTrue(UiControlPacket.allowDispatch(op, () -> "true"));
        }
        assertTrue(UiControlPacket.allowDispatch("close-body", () -> fail("Gameplay did not need review setting")));
        assertTrue(UiControlPacket.allowDispatch("failed-proc", () -> fail("Gameplay did not need review setting")));
    }
}
