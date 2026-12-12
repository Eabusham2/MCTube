package dev.eyad.mctube.test;

import dev.eyad.mctube.client.ControlScreen;
import dev.eyad.mctube.client.ModConfig;
import dev.eyad.mctube.client.MCTubeClient;
import dev.eyad.mctube.core.SkyAnchor;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;

/** Checks the real sky framebuffer and playback bridge during an Elytra glide and on the ground. */
final class HorizonChecks {
    private HorizonChecks() {}

    static void run(ClientGameTestContext context, TestSingleplayerContext world, MCTubeClient mod,
                    PlaybackBridgeProbe bridge) {
        int originalFov = context.computeOnClient(mc -> mc.options.fov().get());
        double originalFovEffects = context.computeOnClient(mc -> mc.options.fovEffectScale().get());
        boolean originalHudHidden = context.computeOnClient(mc -> mc.options.hideGui);
        try {
            context.runOnClient(mc -> {
                mc.options.fov().set(90);
                mc.options.fovEffectScale().set(0.0);
                mc.options.hideGui = true;
                mod.config().angularWidth = new ModConfig().angularWidth;
                mod.settingsChanged();
            });
            world.getServer().runCommand("gamemode survival @p");
            world.getServer().runCommand("item replace entity @p armor.chest with minecraft:elytra");
            world.getServer().runCommand("tp @p 0.5 4096 0.5 0 0");
            context.waitFor(mc -> mc.player.getY() > 4000 && !mc.player.onGround(), 100);
            world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().getFirst().startFallFlying());
            context.waitFor(mc -> mc.player.isFallFlying(), 100);

            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> mod.config().followView && mod.renderer().visibleFraction() == 1, 200);
            // Thousands of blocks above the ground, the horizon sits as low as the screen allows.
            double dip = SkyAnchor.MAX_DIP;
            context.waitFor(mc -> mod.renderer().horizonDip() == dip, 100);
            double defaultHalf = halfAngle(54);
            checkBottomEdge(context, "elytra-level-default", 54, 0, defaultHalf, true);
            bridge.expect("level Elytra flight at default width", true, false);

            look(context, 35, 12);
            checkBottomEdge(context, "elytra-descending-default", 54, 12, 12 + defaultHalf, true);
            look(context, 35, 40);
            check(context, mod, "elytra-looking-lower", 1);
            checkBottomEdge(context, "elytra-looking-lower", 54, 40, dip, true);
            bridge.expect("looking lower in the air keeps the screen playing", true, false);
            checkThirdPerson(context, mod, bridge);
            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> !mod.config().followView, 20);
            if (!context.computeOnClient(mc -> Math.abs(mod.config().yaw - 35) < .01
                    && Math.abs(mod.config().pitch - (dip - defaultHalf)) < .01)) {
                throw new AssertionError("H did not capture the visible center below eye level");
            }
            look(context, -145, 40);
            context.waitFor(mc -> mod.renderer().visibleFraction() == 0, 200);
            bridge.expect("turned away from the locked horizon", false, true);
            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> mod.config().followView && mod.renderer().visibleFraction() == 1, 200);
            checkBottomEdge(context, "elytra-unlocked-new-heading", 54, 40, dip, true);
            bridge.expect("H resumes following at the new horizon heading", true, false);

            resize(context, mod, 15);
            checkBottomEdge(context, "elytra-minimum-width", 15, 40, dip, true);
            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> !mod.config().followView, 20);
            resize(context, mod, 110);
            checkBottomEdge(context, "elytra-lock-resized-maximum", 110, 40, dip, true);
            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> mod.config().followView, 20);
            context.runOnClient(mc -> {
                mod.config().angularWidth = new ModConfig().angularWidth;
                mod.settingsChanged();
            });
            look(context, -145, 80);
            context.waitFor(mc -> mod.renderer().visibleFraction() == 0, 200);
            BufferedImage frame = screenshot(context, "elytra-looking-down", true);
            for (int y = 0; y < frame.getHeight(); y++) {
                for (int x = 0; x < frame.getWidth(); x++) {
                    if (fixtureColor(frame.getRGB(x, y)) != 0) {
                        throw new AssertionError("Looking down still drew video at " + x + ", " + y);
                    }
                }
            }
            bridge.expect("looking down, 0% visible with auto-pause on", false, true);
            checkOffscreenPlayback(context, mod, bridge);
            checkGround(context, world, mod);
        } finally {
            context.runOnClient(mc -> {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.fov().set(originalFov);
                mc.options.fovEffectScale().set(originalFovEffects);
                mc.options.hideGui = originalHudHidden;
            });
        }
    }

    private static void checkOffscreenPlayback(ClientGameTestContext context, MCTubeClient mod,
                                               PlaybackBridgeProbe bridge) {
        context.setScreen(() -> new ControlScreen(mod, 1));
        context.clickScreenButton("Auto-pause by visibility: On");
        context.waitFor(mc -> !mod.config().pauseWhenNotVisible, 20);
        bridge.expect("disabled visibility auto-pause in a covering menu", false, true);
        context.clickScreenButton("Done");
        bridge.expect("0% visible with auto-pause off", true, false);
        context.getInput().pressKey(GLFW.GLFW_KEY_U);
        bridge.expect("manual pause with auto-pause off", false, false);
        context.getInput().pressKey(GLFW.GLFW_KEY_V);
        bridge.expect("powered off during manual pause", false, true);
        context.getInput().pressKey(GLFW.GLFW_KEY_V);
        bridge.expect("power restored while still manually paused", false, false);
        context.getInput().pressKey(GLFW.GLFW_KEY_U);
        bridge.expect("manual resume at 0% visible", true, false);
        context.getInput().pressKey(GLFW.GLFW_KEY_V);
        bridge.expect("powered off during offscreen playback", false, true);
        context.getInput().pressKey(GLFW.GLFW_KEY_V);
        bridge.expect("powered on at 0% visible", true, false);
        context.runOnClient(mc -> mc.setWindowActive(false));
        bridge.expect("focus lost during offscreen playback", false, true);
        context.runOnClient(mc -> mc.setWindowActive(true));
        bridge.expect("focus restored during offscreen playback", true, false);
        context.setScreen(() -> new ControlScreen(mod, 0));
        bridge.expect("covering menu opened during offscreen playback", false, true);
        context.clickScreenButton("Done");
        bridge.expect("offscreen playback before world exit", true, false);
        if (!context.computeOnClient(mc -> mc.player.isFallFlying() && mc.player.getY() > 320
                && mod.renderer().drawable() && mod.renderer().visibleFraction() == 0)) {
            throw new AssertionError("Expected an active Elytra glide with the powered screen outside the viewport");
        }
    }

    /** The player's own body and wings never count as cover in either third-person view. */
    private static void checkThirdPerson(ClientGameTestContext context, MCTubeClient mod, PlaybackBridgeProbe bridge) {
        for (CameraType view : new CameraType[]{CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT}) {
            context.runOnClient(mc -> mc.options.setCameraType(view));
            for (float pitch : new float[]{0, 40}) {
                look(context, 35, pitch);
                check(context, mod, "elytra-" + view + "-" + pitch, 1);
                bridge.expect("Elytra flight in " + view + " at pitch " + pitch, true, false);
            }
        }
        context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        look(context, 35, 40);
    }

    /** On wide level ground the horizon stays just below eye level, where the floor meets the sky. */
    private static void checkGround(ClientGameTestContext context, TestSingleplayerContext world, MCTubeClient mod) {
        world.getServer().runCommand("gamemode creative @p");
        world.getServer().runCommand("item replace entity @p armor.chest with air");
        world.getServer().runCommand("tp @p 0.5 302 0.5 0 0");
        world.getClientWorld().waitForChunksRender();
        // Covers every column the horizon reads in front of the player, out to where the fog starts.
        world.getServer().runCommand("fill -40 300 0 40 300 63 stone");
        context.waitFor(mc -> mc.level.getBlockState(new net.minecraft.core.BlockPos(40, 300, 63))
                .is(net.minecraft.world.level.block.Blocks.STONE), 200);
        world.getServer().runCommand("tp @p 0.5 301 0.5 0 40");
        context.waitFor(mc -> mc.player.onGround() && Math.abs(mc.player.getY() - 301) < .01, 200);
        world.getClientWorld().waitForChunksRender();
        context.runOnClient(mc -> { mod.config().pauseWhenNotVisible = true; mod.settingsChanged(); });
        look(context, 0, 40);
        context.waitFor(mc -> mod.config().followView && mod.renderer().drawable(), 200);
        // Let the eased horizon settle after the drop from 30°.
        context.waitTicks(60);
        // The floor's visible edge is about 57 blocks away and 1.62 blocks below the eye: under 2°.
        double dip = context.computeOnClient(mc -> mod.renderer().horizonDip());
        if (!(dip > 0 && dip < 3)) {
            throw new AssertionError("Level ground put the horizon " + dip + "° below eye level");
        }
        checkBottomEdge(context, "ground-looking-down", 54, 40, dip, false);
        world.getServer().runCommand("fill -40 300 0 40 300 63 air");
    }

    private static void check(ClientGameTestContext context, MCTubeClient mod, String name, double expected) {
        try {
            context.waitFor(mc -> mod.renderer().visibleFraction() == expected, 200);
        } catch (AssertionError timeout) {
            double fraction = context.computeOnClient(mc -> mod.renderer().visibleFraction());
            throw new AssertionError(name + ": expected visibility " + expected + ", measured " + fraction, timeout);
        }
    }

    private static double halfAngle(int width) {
        return Math.toDegrees(Math.atan(Math.tan(Math.toRadians(width / 2.0)) * 9 / 16));
    }

    private static void look(ClientGameTestContext context, float yaw, float pitch) {
        context.runOnClient(mc -> {
            mc.player.setYRot(yaw);
            mc.player.setXRot(pitch);
        });
        context.waitTicks(8);
    }

    private static void resize(ClientGameTestContext context, MCTubeClient mod, int width) {
        context.setScreen(() -> new ControlScreen(mod, 1));
        context.runOnClient(mc -> {
            var slider = mc.screen.children().stream().filter(AbstractSliderButton.class::isInstance)
                    .map(AbstractSliderButton.class::cast)
                    .filter(widget -> widget.getMessage().getString().startsWith("Screen width:"))
                    .findFirst().orElseThrow();
            int x = width == 15 ? slider.getX() + 1 : slider.getRight() - 1;
            var click = new MouseButtonEvent(x, slider.getY() + 10, new MouseButtonInfo(0, 0));
            if (!mc.screen.mouseClicked(click, false)) throw new AssertionError("Couldn't click screen width");
            mc.screen.mouseReleased(click);
            if (mod.config().angularWidth != width) throw new AssertionError("Width slider failed to set " + width);
        });
        context.clickScreenButton("Done");
        context.waitTicks(8);
    }

    /**
     * The bottom edge of the video is a level line, so it lands on one image row. {@code bottomPitch}
     * is the pitch of its middle: zero is eye level, larger values sit lower in the sky.
     */
    private static void checkBottomEdge(ClientGameTestContext context, String name, int width, int pitch,
                                        double bottomPitch, boolean gliding) {
        BufferedImage frame = screenshot(context, name, gliding);
        // With a 90° vertical FOV the focal length is half the frame height.
        double focal = frame.getHeight() / 2.0;
        double tilt = Math.toRadians(bottomPitch - pitch);
        int horizon = (int) Math.round(focal * (1 + Math.tan(tilt)));
        // The bottom midpoint lies a hypotenuse from the eye: the unit distance to the plane
        // center and down its face (half-height).
        double halfWidth = Math.tan(Math.toRadians(width / 2.0));
        double extent = focal * halfWidth / (Math.hypot(1, halfWidth * 9 / 16) * Math.cos(tilt));
        // On the ground the bottom corners meet the floor's fogged far edge, which can cover a pixel or two.
        int above = gliding ? 2 : 5;
        double margin = gliding ? 3 : 6;
        int center = frame.getWidth() / 2;
        int left = frame.getWidth(), right = -1;
        for (int x = 0; x < frame.getWidth(); x++) {
            int color = fixtureColor(frame.getRGB(x, horizon - above));
            if (color == 1) left = Math.min(left, x);
            if (color == 2) right = Math.max(right, x);
            // Skip the texture's filtered center seam and the one-pixel rasterized side borders.
            if (Math.abs(x - center) < extent - margin && Math.abs(x - center) > Math.max(2, extent / 25)
                    && color != (x < center ? 1 : 2)) {
                throw new AssertionError(name + ": gap in bottom edge at x=" + x + ", horizon=" + horizon);
            }
            for (int y = horizon + 2; y < frame.getHeight(); y++) {
                if (fixtureColor(frame.getRGB(x, y)) != 0) {
                    throw new AssertionError(name + ": video below the horizon at " + x + ", " + y);
                }
            }
        }
        if (Math.abs(left - (center - extent)) > margin + 1 || Math.abs(right - (center + extent)) > margin + 1) {
            throw new AssertionError(name + ": expected bottom corners at " + (center - extent) + " and "
                    + (center + extent) + ", found " + left + " and " + right);
        }
    }

    private static BufferedImage screenshot(ClientGameTestContext context, String name, boolean gliding) {
        if (gliding && !context.computeOnClient(mc -> mc.player.isFallFlying() && mc.player.getY() > 320)) {
            throw new AssertionError(name + ": player wasn't gliding above the terrain");
        }
        try {
            return ImageIO.read(context.takeScreenshot("mctube-" + name).toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + name + " screenshot", e);
        }
    }

    private static int fixtureColor(int rgb) {
        int red = (rgb >>> 16) & 255, green = (rgb >>> 8) & 255, blue = rgb & 255;
        if (blue > 200 && red > 200 && green < 55) return 1;
        if (blue > 200 && red < 55 && green > 200) return 2;
        return 0;
    }
}
