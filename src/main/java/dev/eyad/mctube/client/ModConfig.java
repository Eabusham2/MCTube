package dev.eyad.mctube.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.eyad.mctube.core.SkyAnchor;
import dev.eyad.mctube.core.SkySettings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;

/** Small, versioned preferences file. OAuth material is owned by the separate account store. */
public final class ModConfig {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int CURRENT_SCHEMA = 2;
    public int schemaVersion = CURRENT_SCHEMA;
    public String source = "";
    public String provider = "nocookie";
    public double visibilityThreshold = 0.90;
    public double cloudOpacity = 0;
    public double angularWidth = 54;
    public double playbackRate = 1;
    public double volume = 1;
    public int rewindSeconds = 10;
    public boolean screenOn = true;
    public boolean skyScreenOn = true;
    /** Dynamic mode keeps the sky screen centered on your view at every angle, drawn over the ground. */
    public boolean dynamicSky = false;
    /** Sky mode only: draws the screen over everything and turns off the visibility pause. */
    public boolean topmost = false;
    public boolean surfaceScreenOn = false;
    public boolean surfaceFacingViewer = false;
    public double surfaceDistance = 1.5;
    public double surfaceWidthMultiplier = 1.4;
    public boolean surfaceFollowView = true;
    public double surfaceX = 0;
    public double surfaceY = 0;
    public double surfaceZ = 0;
    public double surfaceNormalX = 0;
    public double surfaceNormalY = 1;
    public double surfaceNormalZ = 0;
    public double surfaceYaw = 0;
    public String surfaceDimension = "";
    public boolean followView = true;
    public boolean pauseWhenNotVisible = true;
    public boolean shuffle = false;
    public boolean live = false;
    public boolean lowLatency = true;
    public boolean showChat = false;
    public String chatPrefix = "yt";
    public double yaw = 0;
    public double pitch = -25;

    public void captureView(double cameraYaw, double cameraPitch) {
        captureView(cameraYaw, cameraPitch, 0);
    }

    /** Lock where the screen is shown now, with the horizon {@code horizonDip} degrees below eye level. */
    public void captureView(double cameraYaw, double cameraPitch, double horizonDip) {
        double safeYaw = Double.isFinite(cameraYaw) ? cameraYaw : 0;
        double safePitch = Double.isFinite(cameraPitch) ? cameraPitch : -25;
        // Dynamic mode pins exactly where you look, above or below the horizon.
        var direction = dynamicSky ? new SkyAnchor.Direction(safeYaw, safePitch)
                : SkyAnchor.aboveHorizon(safeYaw, safePitch, angularWidth, horizonDip);
        yaw = direction.yaw();
        pitch = direction.pitch();
    }

    public void setFollowView(boolean enabled, double cameraYaw, double cameraPitch) {
        setFollowView(enabled, cameraYaw, cameraPitch, 0);
    }

    /** True when the sky screen is in sky mode with Topmost ticked. */
    public boolean skyTopmost() {
        return topmost && !dynamicSky;
    }

    public void setFollowView(boolean enabled, double cameraYaw, double cameraPitch, double horizonDip) {
        if (followView && !enabled) captureView(cameraYaw, cameraPitch, horizonDip);
        followView = enabled;
    }

    public boolean hasSurfaceAnchor() {
        double length = Math.hypot(Math.hypot(surfaceNormalX, surfaceNormalY), surfaceNormalZ);
        return surfaceDimension != null && surfaceDimension.length() <= 256
                && surfaceDimension.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")
                && coordinate(surfaceX) && coordinate(surfaceY) && coordinate(surfaceZ)
                && Double.isFinite(length) && length > 1e-6 && Double.isFinite(surfaceYaw);
    }

    public void captureSurface(double x, double y, double z, double normalX, double normalY, double normalZ,
                               double cameraYaw, String dimension) {
        surfaceX = x;
        surfaceY = y;
        surfaceZ = z;
        surfaceNormalX = normalX;
        surfaceNormalY = normalY;
        surfaceNormalZ = normalZ;
        surfaceYaw = cameraYaw;
        surfaceDimension = dimension;
        surfaceFollowView = false;
        normalizeSurface();
    }

    private void normalizeSurface() {
        surfaceDistance = finite(surfaceDistance, 0.25, 8, 1.5);
        surfaceWidthMultiplier = finite(surfaceWidthMultiplier, 0.5, 3, 1.4);
        if (!hasSurfaceAnchor()) {
            surfaceFollowView = true;
            surfaceDimension = "";
            surfaceX = surfaceY = surfaceZ = surfaceNormalX = surfaceNormalZ = surfaceYaw = 0;
            surfaceNormalY = 1;
            return;
        }
        double length = Math.hypot(Math.hypot(surfaceNormalX, surfaceNormalY), surfaceNormalZ);
        surfaceNormalX /= length;
        surfaceNormalY /= length;
        surfaceNormalZ /= length;
        surfaceYaw = Math.IEEEremainder(surfaceYaw, 360);
    }

    private static boolean coordinate(double value) {
        return Double.isFinite(value) && Math.abs(value) <= 30_000_000;
    }

    public void normalize() {
        SkySettings settings = new SkySettings(visibilityThreshold, cloudOpacity, followView,
                rewindSeconds, playbackRate, shuffle, volume);
        visibilityThreshold = settings.visibilityThreshold();
        cloudOpacity = settings.cloudOpacity();
        rewindSeconds = settings.rewindSeconds();
        playbackRate = settings.playbackRate();
        volume = settings.volume();
        angularWidth = finite(angularWidth, 15, 110, 54);
        // A screen locked high in the air keeps its lower position. Rendering raises it to the
        // horizon measured at the time, so it never sinks into the ground after landing.
        captureView(yaw, pitch, SkyAnchor.MAX_DIP);
        normalizeSurface();
        if (source == null || source.length() > 4096) source = "";
        if (provider == null || !Set.of("nocookie", "youtube", "yout-ube").contains(provider)) provider = "nocookie";
        if (chatPrefix == null || !chatPrefix.matches("[a-z][a-z0-9_]{0,15}")) chatPrefix = "yt";
    }

    public static ModConfig load(Path path) throws IOException {
        if (!Files.exists(path)) return new ModConfig();
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonObject stored = JSON.fromJson(reader, JsonObject.class);
            if (stored == null) return new ModConfig();
            ModConfig config = JSON.fromJson(stored, ModConfig.class);
            // The old format saved followView=false even when placement had never been changed.
            if (!stored.has("schemaVersion") || config.schemaVersion < CURRENT_SCHEMA) {
                config.followView = true;
                config.schemaVersion = CURRENT_SCHEMA;
            }
            config.normalize();
            return config;
        } catch (RuntimeException malformed) {
            // Retain the damaged file for recovery instead of silently overwriting it.
            Files.copy(path, path.resolveSibling(path.getFileName() + ".invalid"), StandardCopyOption.REPLACE_EXISTING);
            return new ModConfig();
        }
    }

    public void save(Path path) throws IOException {
        normalize();
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), "mctube-", ".tmp");
        try {
            Files.writeString(temp, JSON.toJson(this), StandardCharsets.UTF_8);
            try { Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temp); }
    }

    private static double finite(double v, double lo, double hi, double fallback) {
        return Double.isFinite(v) ? Math.clamp(v, lo, hi) : fallback;
    }
}
