package com.goodcontent.deathsdoor.client;

import com.goodcontent.deathsdoor.RevivalMod;
import com.goodcontent.deathsdoor.mixin.DeathCauseAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** The native respawn replaces the local player. Retain the recap, not the old player or screen. */
@Mod.EventBusSubscriber(modid = RevivalMod.MOD_ID, value = Dist.CLIENT)
public final class DeathSpectatorHud {
    private static String cause, key;
    private static String notice = "";
    private static boolean relocate;
    private static Vec3 impulse = Vec3.ZERO;
    private static Screen records;
    private DeathSpectatorHud() {}

    public static void prepare(DeathScreen screen) {
        var text = ((DeathCauseAccessor) screen).betterDeathsDoor$causeOfDeath();
        cause = (text == null ? screen.getTitle() : text).getString();
    }
    static boolean retainingRecap() { return cause != null || key != null; }
    public static void start(String binding, Vec3 push) {
        key = binding;
        relocate = false;
        notice = "";
        impulse = push;
    }
    public static void stop() {
        cause = key = null;
        relocate = false;
        notice = "";
        impulse = Vec3.ZERO;
        if (records != null && Minecraft.getInstance().screen == records) Minecraft.getInstance().setScreen(null);
        records = null;
    }
    public static void tick(boolean canRelocate, String message) {
        relocate = canRelocate;
        notice = message;
        var player = Minecraft.getInstance().player;
        if (player != null && player.isSpectator() && impulse != Vec3.ZERO) {
            // Vanilla spectator flight supplies drag. Never rotate or lock the camera.
            if (!InjuryClientConfig.REDUCED_MOTION.get()) player.setDeltaMovement(player.getDeltaMovement().add(impulse));
            impulse = Vec3.ZERO;
        }
    }
    @SubscribeEvent public static void key(InputEvent.Key event) {
        var mc = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_PRESS && mc.options.keyInventory.matches(event.getKey(), event.getScanCode())) openDetails(mc);
    }
    @SubscribeEvent public static void mouse(InputEvent.MouseButton.Pre event) {
        var mc = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_PRESS && mc.options.keyInventory.matchesMouse(event.getButton()) && openDetails(mc))
            event.setCanceled(true);
    }
    private static boolean openDetails(Minecraft mc) {
        if (key == null || mc.screen != null || mc.player == null || !mc.player.isSpectator() || ClientLifeRecords.latest() == null) return false;
        records = DeathRecapOverlay.spectatorRecords();
        mc.setScreen(records);
        return true;
    }
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void reserveHud(RenderGuiOverlayEvent.Pre event) {
        var player = Minecraft.getInstance().player;
        if (key == null || player == null || !player.isSpectator()) return;
        var id = event.getOverlay().id();
        if (id.equals(VanillaGuiOverlay.HOTBAR.id()) || id.equals(VanillaGuiOverlay.ITEM_NAME.id())
                || id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id()) || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
                || id.equals(VanillaGuiOverlay.FOOD_LEVEL.id()) || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())
                || id.equals(VanillaGuiOverlay.AIR_LEVEL.id())) event.setCanceled(true);
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (key == null || mc.player == null || !mc.player.isSpectator() || mc.options.hideGui || mc.screen != null) return;
        var g = event.getGuiGraphics();
        int mid = event.getWindow().getGuiScaledWidth() / 2, width = Math.min(360, mid * 2 - 24);
        String summary = DeathRecapOverlay.summary(ClientLifeRecords.latest());
        g.fill(mid - width / 2 - 4, 5, mid + width / 2 + 4, summary.isEmpty() ? 22 : 35, 0xB0101C18);
        g.drawCenteredString(mc.font, mc.font.plainSubstrByWidth(cause == null ? "Spectating" : cause, width), mid, 10, 0xFFF4E6C7);
        if (!summary.isEmpty()) g.drawCenteredString(mc.font, mc.font.plainSubstrByWidth(summary + "   ["
                + mc.options.keyInventory.getTranslatedKeyMessage().getString() + "] Details", width), mid, 22, 0xFFC4B99E);
        var normal = Component.literal("[" + key + "] Respawn at home").withStyle(net.minecraft.ChatFormatting.BOLD);
        String change = "[Shift + " + key + "] Scout a new home — cannot be undone\n"
                + "Retained gear goes to a public cache near your old home.";
        var main = mc.font.split(normal, width);
        String details = relocate ? change + (notice.isEmpty() ? "" : "\n" + notice) : notice;
        var warning = mc.font.split(Component.literal(details), width);
        int bottom = event.getWindow().getGuiScaledHeight() - 7;
        int y = bottom - 11 * (main.size() + 1 + warning.size()) - (warning.isEmpty() ? 3 : 12);
        int left = mid - width / 2 - 4, right = mid + width / 2 + 4;
        g.fill(left, y - 5, right, y + 11 * (main.size() + 1) + 3, 0xE016392C);
        for (var line : main) { g.drawCenteredString(mc.font, line, mid, y, 0xFFE2FFDB); y += 11; }
        g.drawCenteredString(mc.font, "Keep your retained gear", mid, y, 0xFFC4E5CA);
        if (warning.isEmpty()) return;
        y += 20;
        g.fill(left, y - 4, right, bottom, 0xE02B1B13);
        for (var line : warning) { g.drawCenteredString(mc.font, line, mid, y, 0xFFFFCC81); y += 11; }
    }
}
