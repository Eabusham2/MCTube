package dev.eyad.mctube.core;

/** An angular sky position using Minecraft camera degrees. The camera's translation is irrelevant. */
public final class SkyAnchor {
    public static final double VIDEO_HEIGHT_TO_WIDTH = 9.0 / 16.0;

    public record Direction(double yaw, double pitch) {
        public Direction {
            if (!Double.isFinite(yaw) || !Double.isFinite(pitch)) {
                throw new IllegalArgumentException("Camera angles must be finite.");
            }
            yaw %= 360.0;
            if (yaw >= 180.0) {
                yaw -= 360.0;
            } else if (yaw < -180.0) {
                yaw += 360.0;
            }
            pitch = Math.clamp(pitch, -90.0, 90.0);
        }
    }

    private Direction anchored;

    /** The furthest the horizon can sit below eye level when the ground is far below. */
    public static final double MAX_DIP = 30;

    /** Keep the bottom edge of the upright video plane at or above eye level. */
    public static Direction aboveHorizon(double yaw, double pitch, double angularWidth) {
        return aboveHorizon(yaw, pitch, angularWidth, 0);
    }

    /**
     * Keep the bottom edge of the video plane at or above a horizon that sits {@code dip} degrees
     * below eye level. A dip of zero is the level horizon used on the ground.
     */
    public static Direction aboveHorizon(double yaw, double pitch, double angularWidth, double dip) {
        if (!(angularWidth > 0 && angularWidth < 180)) {
            throw new IllegalArgumentException("Angular width must be between 0 and 180 degrees.");
        }
        Direction view = new Direction(yaw, pitch);
        double halfHeight = Math.tan(Math.toRadians(angularWidth / 2)) * VIDEO_HEIGHT_TO_WIDTH;
        // Minecraft pitch increases downward. The center sits a vertical half-angle above the horizon.
        double horizonPitch = clampDip(dip) - Math.toDegrees(Math.atan(halfHeight));
        return view.pitch() <= horizonPitch ? view : new Direction(view.yaw(), horizonPitch);
    }

    public static double clampDip(double dip) {
        return Double.isFinite(dip) ? Math.clamp(dip, 0, MAX_DIP) : 0;
    }

    public void center(double cameraYaw, double cameraPitch) {
        anchored = new Direction(cameraYaw, cameraPitch);
    }

    /** Following updates the saved position, so switching it off locks the last displayed location. */
    public Direction direction(double cameraYaw, double cameraPitch, boolean followView) {
        if (followView || anchored == null) {
            center(cameraYaw, cameraPitch);
        }
        return anchored;
    }
}
