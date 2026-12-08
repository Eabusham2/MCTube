package dev.eyad.mctube.test;

import dev.eyad.mctube.client.ControlScreen;
import dev.eyad.mctube.client.ModConfig;
import dev.eyad.mctube.client.MCTubeClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import org.lwjgl.glfw.GLFW;

/** Exercises the second screen with real block faces, the shared browser, and the playback bridge. */
final class SurfaceScreenChecks {
    private SurfaceScreenChecks() {}

    static void run(ClientGameTestContext context, TestSingleplayerContext world, MCTubeClient mod,
                    PlaybackBridgeProbe bridge) {
        var sharedBrowser = context.computeOnClient(mc -> mod.surface());
        boolean hiddenHud = context.computeOnClient(mc -> mc.options.hideGui);
        var defaults = new ModConfig();
        try {
            world.getServer().runCommand("gamemode creative @p");
            world.getServer().runCommand("item replace entity @p armor.chest with air");
            world.getServer().runCommand("fill 26 149 26 38 158 38 air");
            world.getServer().runCommand("fill 26 148 26 38 148 38 stone");
            world.getServer().runCommand("fill 26 149 36 38 155 36 stone");
            world.getServer().runCommand("tp @p 32.5 149 32.5 0 47");
            context.waitFor(mc -> mc.player.onGround() && Math.abs(mc.player.getY() - 149) < .01, 200);
            world.getClientWorld().waitForChunksRender();
            context.runOnClient(mc -> {
                mc.options.hideGui = true;
                mc.setWindowActive(true);
                mod.config().screenOn = true;
                mod.config().skyScreenOn = true;
                mod.config().surfaceScreenOn = false;
                mod.config().followView = true;
                mod.config().angularWidth = 18;
                mod.config().pauseWhenNotVisible = true;
                mod.config().visibilityThreshold = .2;
                mod.resetSurfacePlacement();
            });
            context.setScreen(() -> new ControlScreen(mod, 3));
            context.clickScreenButton("Sky: On");
            context.clickScreenButton("Surface: Off");
            context.clickScreenButton("Done");
            context.waitFor(mc -> !mod.config().skyScreenOn && mod.config().surfaceScreenOn
                    && mod.surfaceRenderer().visibleFraction() > .2, 200);
            bridge.expect("surface alone is visible", true, false);
            expectFixture(context, "surface-floor");

            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> !mod.config().surfaceFollowView && mod.config().hasSurfaceAnchor(), 100);
            if (!context.computeOnClient(mc -> Math.abs(mod.config().surfaceY - 149) < .01
                    && mod.config().surfaceNormalY > .99 && mod.config().followView)) {
                throw new AssertionError("H did not lock the real floor independently of the sky");
            }
            double lockedX = context.computeOnClient(mc -> mod.config().surfaceX);
            double lockedZ = context.computeOnClient(mc -> mod.config().surfaceZ);

            context.getInput().pressKey(GLFW.GLFW_KEY_B);
            context.waitFor(mc -> !mod.config().surfaceScreenOn, 100);
            bridge.expect("B hides only the floor screen", false, true);
            if (!context.computeOnClient(mc -> mod.config().screenOn && !mod.config().skyScreenOn)) {
                throw new AssertionError("B changed the master or the other screen");
            }
            context.getInput().pressKey(GLFW.GLFW_KEY_B);
            context.waitFor(mc -> mod.config().surfaceScreenOn, 100);
            bridge.expect("B restores the aimed floor screen", true, false);
            context.getInput().pressKey(GLFW.GLFW_KEY_V);
            context.waitFor(mc -> !mod.config().screenOn, 100);
            bridge.expect("V powers off both screen views", false, true);
            context.getInput().pressKey(GLFW.GLFW_KEY_V);
            context.waitFor(mc -> mod.config().screenOn, 100);
            bridge.expect("V restores the selected screen views", true, false);

            context.runOnClient(mc -> { mc.player.setYRot(180); mc.player.setXRot(-70); });
            context.waitFor(mc -> mod.surfaceRenderer().visibleFraction() == 0, 200);
            bridge.expect("turned away from the locked floor", false, true);
            if (!context.computeOnClient(mc -> mod.config().surfaceX == lockedX && mod.config().surfaceZ == lockedZ)) {
                throw new AssertionError("Looking away moved the locked surface anchor");
            }
            context.getInput().pressKey(GLFW.GLFW_KEY_B);
            context.waitFor(mc -> mod.config().skyScreenOn && mod.renderer().visibleFraction() > .2, 200);
            bridge.expect("visible sky keeps the shared video playing while the floor is hidden", true, false);
            if (!context.computeOnClient(mc -> mod.config().surfaceScreenOn && mod.surface() == sharedBrowser)) {
                throw new AssertionError("The screen views did not retain their independent state and shared browser");
            }

            context.runOnClient(mc -> {
                mc.player.setYRot(0);
                mc.player.setXRot(0);
                mod.config().skyScreenOn = true;
                mod.resetSurfacePlacement();
            });
            context.waitTicks(4);
            context.getInput().pressKey(GLFW.GLFW_KEY_H);
            context.waitFor(mc -> !mod.config().surfaceFollowView && mod.config().hasSurfaceAnchor(), 100);
            if (!context.computeOnClient(mc -> Math.abs(mod.config().surfaceZ - 36) < .01
                    && mod.config().surfaceNormalZ < -.99 && Math.abs(mod.config().surfaceNormalY) < .01
                    && mod.config().followView)) {
                throw new AssertionError("H did not capture the wall independently while both screens were on");
            }
            // Isolate the wall framebuffer so the sky cannot satisfy its texture assertion.
            context.runOnClient(mc -> { mod.config().skyScreenOn = false; mod.settingsChanged(); });
            context.waitFor(mc -> mod.surfaceRenderer().visibleFraction() > .2, 200);
            bridge.expect("wall screen is visible", true, false);
            expectFixture(context, "surface-wall");
            context.setScreen(() -> new ControlScreen(mod, 3));
            context.clickScreenButton("Unlock surface");
            context.waitFor(mc -> mod.config().surfaceFollowView, 100);
            context.clickScreenButton("Done");
        } finally {
            context.setScreen(() -> null);
            context.runOnClient(mc -> {
                mc.options.hideGui = hiddenHud;
                mod.config().screenOn = defaults.screenOn;
                mod.config().skyScreenOn = defaults.skyScreenOn;
                mod.config().surfaceScreenOn = defaults.surfaceScreenOn;
                mod.config().followView = defaults.followView;
                mod.config().angularWidth = defaults.angularWidth;
                mod.config().pauseWhenNotVisible = defaults.pauseWhenNotVisible;
                mod.config().visibilityThreshold = defaults.visibilityThreshold;
                mod.resetSurfacePlacement();
            });
        }
    }

    private static void expectFixture(ClientGameTestContext context, String name) {
        context.waitTicks(2);
        try {
            var image = ImageIO.read(context.takeScreenshot("mctube-" + name).toFile());
            int pink = 0, cyan = 0;
            for (int y = 0; y < image.getHeight(); y += 2) for (int x = 0; x < image.getWidth(); x += 2) {
                int rgb = image.getRGB(x, y), r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
                if (r > 205 && g < 55 && b > 205) pink++;
                if (r < 55 && g > 205 && b > 205) cyan++;
            }
            if (pink < 32 || cyan < 32) throw new AssertionError(name + " lost the shared browser texture: " + pink + "/" + cyan);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot read surface-screen framebuffer", failure);
        }
    }
}
