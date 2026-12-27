package com.goodcontent.deathsdoor;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TreatmentOwnershipContractTest {
    @Test void actualTickGuardsCopiedSessionAndContinuationAfterCallback() throws Exception {
        String manager = Files.readString(Path.of("src/main/java/com/goodcontent/deathsdoor/RevivalManager.java"));
        assertTrue(manager.contains("viewer.isAlive() && !viewer.isSpectator()"));
        int tick = manager.indexOf("private static void tickTreatment(");
        int guard = manager.indexOf("if (!currentTreatment(treatment)) return;", tick);
        int lookup = manager.indexOf("ServerPlayer healer =", tick);
        int cure = manager.indexOf(".cureExact(", tick);
        int callback = manager.indexOf("EVENT_BUS.post(new InjuryEvent.Treated(", tick);
        int recheck = manager.indexOf("if (!currentTreatment(treatment)) return;", callback);
        int retarget = manager.indexOf("Maim next = nextMaim(", callback);
        assertTrue(tick >= 0 && guard > tick && lookup > guard && cure > lookup);
        assertTrue(callback > cure && recheck > callback && retarget > recheck);
    }
}
