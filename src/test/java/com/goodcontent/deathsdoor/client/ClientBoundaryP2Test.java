package com.goodcontent.deathsdoor.client;

import com.goodcontent.deathsdoor.network.BodyView;
import com.goodcontent.deathsdoor.state.MaimType;
import com.goodcontent.deathsdoor.state.Region;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

final class ClientBoundaryP2Test {
    @Test void firstRenderAtDeathPausesWithoutWaitingForBodyPacket() {
        assertTrue(InjuryToastClock.blocked(false, false, true));
        assertFalse(InjuryToastClock.blocked(false, false, false));
        var layout = DeathRecapLayout.fit(320, 156, 3, 1, 40, false);
        assertEquals(0, layout.viewportHeight());
        assertFalse(layout.hintIntersectsViewport(140, 40));
    }

    @Test void expiredBeatDoesNotCarryAcrossARearmButAnActiveRefreshKeepsTime() {
        var clock = new HeartbeatClock();
        clock.sync(true, 39);
        for (int i = 0; i < 39; i++) assertFalse(clock.tick(true, 40));
        clock.sync(true, 600);
        for (int i = 0; i < 39; i++) assertFalse(clock.tick(true, 40));
        assertTrue(clock.tick(true, 40));
        for (int i = 0; i < 30; i++) assertFalse(clock.tick(true, 40));
        clock.sync(true, 530);
        for (int i = 0; i < 9; i++) assertFalse(clock.tick(true, 40));
        assertTrue(clock.tick(true, 40));
    }

    @Test void initializedWidgetsCanBeClosedBeforeRenderAndResizeDoesNotRestartTheClock() {
        var now = new AtomicLong();
        var session = new DeathPresentationSession(now::get);
        var screen = new Object();
        session.initialize(screen);
        assertFalse(session.owns(screen));
        assertTrue(session.ownsWidgets(screen));
        session.clear();
        assertFalse(session.ownsWidgets(screen));
        session.initialize(screen);
        assertTrue(session.render(screen));
        now.set(200);
        session.initialize(screen);
        assertFalse(session.render(screen));
        assertEquals(200, session.elapsed());
    }

    @Test void resizedRespawnRetainsItsOwnNativeReadiness() {
        var readiness = new RespawnReadiness();
        var oldButton = new Object();
        assertFalse(readiness.update(oldButton, true, true));
        assertTrue(readiness.update(oldButton, false, false));
        assertFalse(readiness.update(oldButton, true, true));
        var resized = new Object();
        assertFalse(readiness.update(resized, false, true));
        assertFalse(readiness.update(resized, false, false));
        assertTrue(readiness.update(resized, true, false));
    }

    @Test void tinyRiskShowsTheFirstPaintedColumnAndMultiDigitMaimCountKeepsItsWidth() {
        assertEquals(0, InjuryHudMath.skullColumns(0));
        assertEquals(1, InjuryHudMath.skullColumns(.05));
        assertEquals(6, InjuryHudMath.skullColumns(1));
        int label = MendUi.injuryLabelBudget(64, 20);
        assertEquals(33, label);
        assertEquals(13, MendUi.injuryLabelBudget(64, 40));
    }

    @Test void reopeningInspectionUsesAFreshBaseline() {
        UUID subject = UUID.randomUUID();
        var observed = view(subject, 0);
        var wounded = view(subject, 1);
        assertTrue(ClientRevivalState.newlyObservedInjuries(observed, wounded));
        assertFalse(ClientRevivalState.newlyObservedInjuries(null, wounded));
        assertFalse(ClientRevivalState.newlyObservedInjuries(view(UUID.randomUUID(), 0), wounded));
    }

    @Test void helmetBoundaryVertexUsesTheIslandOfItsWholeTriangle() {
        assertFalse(MaimSurface.outerHelmetTriangle(.37f, .5f, .5f));
        assertEquals(.5f, MaimSurface.armorU(Region.HEAD, .5f, false));
        assertTrue(MaimSurface.outerHelmetTriangle(.5f, .5f, .63f));
        assertEquals(0f, MaimSurface.armorU(Region.HEAD, .5f, true));
        assertEquals(.5f, MaimSurface.armorU(Region.TORSO, .5f, true));
    }

    @Test void lastBodySupportSamplesCenterNotTheTallestDistantBox() {
        var shape = net.minecraft.world.phys.shapes.Shapes.or(
                net.minecraft.world.phys.shapes.Shapes.box(0, 0, 0, 1, .5, 1),
                net.minecraft.world.phys.shapes.Shapes.box(0, .5, 0, .25, 1, 1));
        assertEquals(.5, LastBodyRenderer.supportHeight(shape, .5, .5));
        assertEquals(1, LastBodyRenderer.supportHeight(shape, .125, .5));
        assertEquals(0, LastBodyRenderer.supportHeight(net.minecraft.world.phys.shapes.Shapes.empty(), .5, .5));
    }

    @Test void alternatedLastBodySitesReuseDeterministicAnglesUntilPruned() {
        var a = new LastBodyRenderer.Site(net.minecraft.resources.ResourceLocation.parse("minecraft:overworld"), new net.minecraft.core.BlockPos(2, 5, 9));
        var b = new LastBodyRenderer.Site(net.minecraft.resources.ResourceLocation.parse("minecraft:the_nether"), a.pos());
        var poses = new LastBodyRenderer.SitePoses();
        poses.local(a);
        poses.remote(java.util.Set.of(b));
        var local = poses.angles(a);
        var remote = poses.angles(b);
        assertSame(local, poses.angles(a));
        assertSame(remote, poses.angles(b));
        assertNotEquals(local, remote);
        poses.remote(java.util.Set.of());
        assertSame(local, poses.angles(a));
        poses.remote(java.util.Set.of(b));
        assertNotSame(remote, poses.angles(b));
        assertEquals(remote, poses.angles(b));
    }

    private static BodyView view(UUID id, int mark) {
        var rows = Arrays.stream(Region.values()).map(r -> new BodyView.RegionView(r,
                r == Region.HEAD ? Map.of(MaimType.OPENED, mark) : Map.<MaimType, Integer>of(), 0, Map.of())).toList();
        return new BodyView(id, "Patient", 20, 20, false, 0, 0, 0, 0, 0, 2, rows, false, 0);
    }
}
