package dev.eyad.mctube.client;

import dev.eyad.mctube.core.SkyAnchor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Where the visible ground meets the sky, as degrees below eye level, so the sky screen's bottom
 * edge can rest on it. It reads the client's height maps across the screen's horizontal span, out
 * to where the render-distance fog starts; ground past that fades into the sky color. On level
 * ground the result is a fraction of a degree. High above the ground it grows, up to
 * {@link SkyAnchor#MAX_DIP}.
 */
final class GroundHorizon {
    private static final int RAYS = 11;
    private static final int NEAREST = 4;
    private static final int STEP = 4;

    private GroundHorizon() {}

    /**
     * @param yaw the screen's center yaw
     * @param left degrees from the center to the bottom-left corner
     * @param right degrees from the center to the bottom-right corner, including the chat panel
     * @return the dip that leaves no sky between the bottom edge and the ground behind it
     */
    static double dip(ClientLevel level, Vec3 eye, int renderDistanceChunks, double yaw, double left, double right) {
        // Vanilla fades terrain into the fog over the last tenth of the render distance (4 to 64 blocks).
        float renderBlocks = renderDistanceChunks * 16f;
        int farthest = Math.max(NEAREST, (int) (renderBlocks - Mth.clamp(renderBlocks / 10, 4, 64)));
        int minY = level.getMinY();
        double needed = 0;
        boolean anyGround = false;
        for (int ray = 0; ray < RAYS; ray++) {
            double offset = -left + (left + right) * ray / (RAYS - 1);
            double angle = Math.toRadians(yaw + offset);
            double dx = -Math.sin(angle), dz = Math.cos(angle);
            double highest = Double.NEGATIVE_INFINITY;
            for (int distance = NEAREST; distance <= farthest; distance += STEP) {
                int x = Mth.floor(eye.x + dx * distance), z = Mth.floor(eye.z + dz * distance);
                // Unloaded and empty columns report the bottom of the world and aren't ground.
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                if (top <= minY) continue;
                highest = Math.max(highest, (top - eye.y) / distance);
            }
            if (highest == Double.NEGATIVE_INFINITY) continue;
            anyGround = true;
            if (highest >= 0) continue;
            // The bottom edge is a level line, so its ends sit higher than its middle by cos(offset).
            needed = Math.max(needed, -highest / Math.cos(Math.toRadians(offset)));
        }
        return anyGround ? SkyAnchor.clampDip(Math.toDegrees(Math.atan(needed))) : SkyAnchor.MAX_DIP;
    }
}
