package dev.eyad.mctube.client;

import dev.eyad.mctube.core.LocalChatCommand;
import dev.eyad.mctube.core.PlaybackController;
import dev.eyad.mctube.core.SpeedBoostKey;
import dev.eyad.mctube.core.YouTubeSource;
import dev.eyad.mctube.web.WebPlayerServer;
import dev.eyad.mctube.web.YouTubeAccount;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MCTubeClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("MCTube");
    private static MCTubeClient instance;
    private static final double[] RATES = {0.25, 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2};
    private static final Set<String> COMMANDS_REQUIRING_READY_PLAYER = Set.of("seek", "seekBy", "next", "prev", "liveEdge");
    private final Path configDir = configDirectory();
    private final Path configFile = configDir.resolve("settings.json");
    private final PlaybackController playback = new PlaybackController();
    private final SpeedBoostKey speedBoostKey = new SpeedBoostKey();
    private ModConfig config;
    private SkyVideoRenderer renderer;
    private SurfaceVideoRenderer surfaceRenderer;
    private BrowserSurface surface;
    private WebPlayerServer server;
    private YouTubeAccount account;
    private PlaybackController.State sentState;
    private boolean worldLoaded;
    private YouTubeSource loadedSource;
    private long sourceCommand;
    private long selectionCommand;
    private String sentProvider;
    private Boolean sentShuffle;
    private boolean sentSpeedBoost;
    private long manualCommand;
    private long lastTransportNanos;
    private long nextRateBridgeNanos;
    private boolean inferredLive;
    private String message = "";
    private long messageUntil;
    private KeyMapping menu, pause, rewind, skipAd, lock, toggle, toggleIndividual, faster, slower, speedBoost;

    private static Path configDirectory() {
        Path root = FabricLoader.getInstance().getConfigDir();
        Path modern = root.resolve("mctube"), legacy = root.resolve("skytube");
        // Saved vault entries are tied to the account file's absolute path. Leave upgrades in place.
        return !Files.exists(modern) && Files.isDirectory(legacy) ? legacy : modern;
    }

    @Override public void onInitializeClient() {
        instance = this;
        try { config = ModConfig.load(configFile); }
        catch (IOException problem) {
            LOGGER.warn("Could not read preferences; using defaults", problem);
            config = new ModConfig();
        }
        playback.setVisibilityThreshold(config.visibilityThreshold);
        playback.setPauseWhenNotVisible(config.pauseWhenNotVisible);
        renderer = new SkyVideoRenderer(this);
        surfaceRenderer = new SurfaceVideoRenderer(this);
        account = new YouTubeAccount(configDir, uri -> Util.getPlatform().openUri(uri));
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("mctube", "controls"));
        menu = key("menu", GLFW.GLFW_KEY_Y, category);
        pause = key("pause", GLFW.GLFW_KEY_U, category);
        rewind = key("rewind", GLFW.GLFW_KEY_J, category);
        skipAd = key("skip_ad", GLFW.GLFW_KEY_N, category);
        lock = key("lock", GLFW.GLFW_KEY_H, category);
        toggle = key("toggle", GLFW.GLFW_KEY_V, category);
        toggleIndividual = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.mctube.toggle_screen", GLFW.GLFW_KEY_B, category));
        faster = key("faster", GLFW.GLFW_KEY_RIGHT_BRACKET, category);
        slower = key("slower", GLFW.GLFW_KEY_LEFT_BRACKET, category);
        speedBoost = key("speed_boost", GLFW.GLFW_KEY_G, category);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
            String prefix = config.chatPrefix;
            if (LocalChatCommand.matches(command, prefix)) {
                String text = command.substring(prefix.length()).strip();
                if (text.isEmpty()) notifyUser("Use /" + prefix + " your message to send YouTube live chat.");
                else sendChat(text);
                return false;
            }
            return true;
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            releaseMedia();
            renderer.close();
            surfaceRenderer.close();
            account.close();
        });
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        // Keep existing IDs so Minecraft retains users' custom key assignments across the rename.
        return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.skytube." + name, code, category));
    }

    private void tick(Minecraft client) {
        if (client.level == null) {
            updateSpeedBoost(client);
            if (worldLoaded) releaseMedia();
            worldLoaded = false;
            return;
        }
        if (!worldLoaded) {
            worldLoaded = true;
            if (!config.source.isBlank()) load(config.source, false);
        }
        while (menu.consumeClick()) if (client.screen == null) client.setScreen(new ControlScreen(this, 0));
        while (pause.consumeClick()) toggleManualPause();
        while (rewind.consumeClick()) rewind();
        while (skipAd.consumeClick()) skipAd();
        while (lock.consumeClick()) toggleTargetLock();
        while (toggle.consumeClick()) toggleScreen();
        while (toggleIndividual.consumeClick()) toggleIndividualScreen();
        while (faster.consumeClick()) changeRate(1);
        while (slower.consumeClick()) changeRate(-1);
        updateSpeedBoost(client);
        if (server == null) return;
        long nowNanos = System.nanoTime();
        if (surface != null && surface.browser() != null && nowNanos >= nextRateBridgeNanos) {
            nextRateBridgeNanos = nowNanos + 1_000_000_000L;
            PlaybackRateBridge.install(surface.browser());
        }
        var status = server.status();
        // A native Pause and an iframe Play can both happen between two browser reports.
        if (status.appliedCommand() >= manualCommand) playback.setManualPaused(status.userPaused());
        boolean interacting = client.screen instanceof InteractionScreen;
        double visible = interacting ? 1 : visibleFraction();
        boolean enabled = screensEnabled() && loadedSource != null && client.isWindowActive()
                && (client.screen == null || client.screen instanceof ChatScreen || interacting);
        PlaybackController.State desired = playback.tick(enabled, visible, System.nanoTime() / 1_000_000);
        if (sentState == null || desired.muted() != sentState.muted()) server.command("mute", desired.muted());
        boolean escapedPause = !desired.playing() && (status.state() == 1 || status.state() == 3)
                && System.nanoTime() - lastTransportNanos > 500_000_000L;
        if (sentState == null || desired.playing() != sentState.playing() || escapedPause) {
            if (escapedPause && desired.muted()) server.command("mute", true);
            server.command(desired.playing() ? "play" : "pause", null);
            lastTransportNanos = System.nanoTime();
        }
        sentState = desired;
    }

    private void updateSpeedBoost(Minecraft client) {
        int presses = 0;
        while (speedBoost.consumeClick()) presses++;
        boolean wasLatched = speedBoostKey.latched();
        speedBoostKey.setToggleAllowed(!config.live);
        boolean enabled = client.level != null && server != null && loadedSource != null
                && screensEnabled() && client.isWindowActive() && client.screen == null;
        boolean boosted = speedBoostKey.tick(speedBoost.isDown(), presses, enabled, System.nanoTime() / 1_000_000);
        if (boosted != sentSpeedBoost) {
            sentSpeedBoost = boosted;
            if (server != null) server.command("speedBoost", boosted);
        }
        if (wasLatched != speedBoostKey.latched()) {
            notifyUser("1.75× speed boost " + (speedBoostKey.latched() ? "locked on. Double-tap the speed key to turn it off."
                    : "off."));
        }
    }

    public void load(String url) { load(url, true); }
    private void load(String url, boolean userRequested) {
        YouTubeSource source;
        try { source = YouTubeSource.parse(url); }
        catch (IllegalArgumentException invalid) { notifyUser(invalid.getMessage()); return; }
        try {
            if (server == null) server = WebPlayerServer.start();
            if (surface == null) surface = new BrowserSurface();
            config.source = url.strip();
            if (userRequested) config.screenOn = true;
            boolean liveLink = config.source.matches("(?i)(?:https?://)?(?:www\\.|m\\.|music\\.)?(?:youtube\\.com|yout-ube\\.com)/live/.*");
            if (userRequested) {
                if (liveLink) config.live = true;
                else if (inferredLive) config.live = false;
            }
            inferredLive = liveLink;
            playback.newSource();
            sentState = null;
            surface.chat(config.showChat);
            surface.start(server.pageUrl());
            Map<String, Object> request = new LinkedHashMap<>();
            if (source.videoId() != null) request.put("videoId", source.videoId());
            if (source.playlistId() != null) request.put("playlistId", source.playlistId());
            if (source.index() != null) request.put("index", source.index());
            request.put("startSeconds", source.startSeconds());
            request.put("live", config.live);
            request.put("autoplay", false);
            server.command("provider", config.provider);
            sentProvider = config.provider;
            sourceCommand = server.command("load", request);
            selectionCommand = sourceCommand;
            manualCommand = sourceCommand;
            loadedSource = source;
            sentShuffle = null;
            syncPreferences();
            save();
            notifyUser(config.pauseWhenNotVisible ? "Loaded. Close the menu and look at the screen to play."
                    : "Loaded. Close the menu to play.");
        } catch (IOException failure) {
            notifyUser("Could not start local video player. Check latest.log.");
            LOGGER.error("Player server failed", failure);
        }
    }

    public void settingsChanged() {
        config.normalize();
        playback.setVisibilityThreshold(config.visibilityThreshold);
        playback.setPauseWhenNotVisible(config.pauseWhenNotVisible);
        if (surface != null) surface.chat(config.showChat);
        syncPreferences();
        save();
    }
    private void syncPreferences() {
        if (server == null) return;
        updateSpeedBoost(Minecraft.getInstance());
        if (!config.provider.equals(sentProvider)) {
            sourceCommand = server.command("provider", config.provider);
            selectionCommand = Math.max(selectionCommand, sourceCommand);
            sentProvider = config.provider;
        }
        server.command("rate", config.playbackRate);
        server.command("speedBoost", sentSpeedBoost);
        server.command("volume", Math.round(config.volume * 100));
        if (sentShuffle == null || sentShuffle != config.shuffle) {
            selectionCommand = Math.max(selectionCommand, server.command("shuffle", config.shuffle));
            sentShuffle = config.shuffle;
        }
        server.command("chat", config.showChat);
        server.command("lowLatency", config.lowLatency);
        server.command("live", config.live);
    }
    private void save() {
        try { config.save(configFile); }
        catch (IOException failure) { LOGGER.warn("Could not save preferences", failure); notifyUser("Could not save settings. Check folder permissions."); }
    }

    public void toggleManualPause() {
        boolean paused = !playback.state().manualPaused();
        playback.setManualPaused(paused);
        if (server != null) manualCommand = server.command("manualPause", paused);
        sentState = null;
    }
    public void rewind() { command("seekBy", -config.rewindSeconds); }
    public void next() { command("next", null); }
    public void previous() { command("prev", null); }
    public void liveEdge() { command("liveEdge", null); }
    public void skipAd() {
        if (surface == null || surface.browser() == null) { notifyUser("Load a video first."); return; }
        if (AdSkip.skip(surface.browser())) notifyUser("Skip requested. It works when YouTube offers a Skip button.");
        else notifyUser("The YouTube player is still loading; use Interact to check it.");
    }
    public void toggleScreen() { config.screenOn = !config.screenOn; settingsChanged(); }
    public void toggleIndividualScreen() {
        if (lookingAtSurface()) {
            config.surfaceScreenOn = !config.surfaceScreenOn;
            notifyUser("Surface screen " + (config.surfaceScreenOn ? "on." : "off."));
        } else {
            config.skyScreenOn = !config.skyScreenOn;
            notifyUser("Sky screen " + (config.skyScreenOn ? "on." : "off."));
        }
        settingsChanged();
    }
    private boolean lookingAtSurface() {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        // The fallback also makes a hidden screen easy to enable: look down for surface, up for sky.
        return surfaceRenderer.targeted(camera) || camera.xRot() > 0;
    }
    public void toggleTargetLock() {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (config.surfaceScreenOn && (!config.skyScreenOn || lookingAtSurface()
                || surfaceRenderer.hasPlacementTarget(camera))) toggleSurfaceLock();
        else toggleLock();
    }
    public void toggleLock() {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        config.setFollowView(!config.followView, camera.yRot(), camera.xRot(), renderer.horizonDip());
        save();
    }
    public void toggleSurfaceLock() {
        if (!config.surfaceFollowView) {
            config.surfaceFollowView = true;
            surfaceRenderer.unlock();
        } else if (!surfaceRenderer.capturePlacement(Minecraft.getInstance().gameRenderer.getMainCamera())) {
            notifyUser("Look at a nearby floor or wall to lock the surface screen.");
            return;
        }
        settingsChanged();
    }
    public void resetSurfacePlacement() {
        config.surfaceFacingViewer = false;
        config.surfaceDistance = 1.5;
        config.surfaceWidthMultiplier = 1.4;
        config.surfaceFollowView = true;
        config.surfaceDimension = "";
        config.surfaceX = config.surfaceY = config.surfaceZ = 0;
        config.surfaceNormalX = config.surfaceNormalZ = config.surfaceYaw = 0;
        config.surfaceNormalY = 1;
        surfaceRenderer.unlock();
        settingsChanged();
    }
    private boolean screensEnabled() {
        return config.screenOn && (config.skyScreenOn || config.surfaceScreenOn);
    }
    public double visibleFraction() {
        if (!config.screenOn) return 0;
        // Topmost keeps the sky screen in front of everything, so the visibility pause doesn't apply.
        return Math.max(config.skyScreenOn ? (renderer.ignoresVisibility() ? 1 : renderer.visibleFraction()) : 0,
                config.surfaceScreenOn ? surfaceRenderer.visibleFraction() : 0);
    }
    public void changeRate(int direction) {
        double current = config.playbackRate;
        if (direction > 0) {
            for (double rate : RATES) if (rate > current + 0.001) { config.playbackRate = rate; break; }
        } else {
            for (int i = RATES.length - 1; i >= 0; i--) if (RATES[i] < current - 0.001) { config.playbackRate = RATES[i]; break; }
        }
        settingsChanged();
    }
    public void command(String action, Object value) {
        if (server == null) { notifyUser("Load a video or playlist first."); return; }
        if (COMMANDS_REQUIRING_READY_PLAYER.contains(action)) {
            var status = server.status();
            // A ready report can still belong to the previous source or provider.
            if (!status.ready() || status.appliedCommand() < sourceCommand) {
                notifyUser("The player is still loading. This control did not run. Try again when ready.");
                return;
            }
        }
        long id = server.command(action, value);
        if ("next".equals(action) || "prev".equals(action)) selectionCommand = id;
    }
    public void sendChat(String text) {
        if (text == null || text.isBlank()) { notifyUser("Enter a live chat message."); return; }
        String id = currentVideoId();
        if (id.isEmpty()) { notifyUser("Wait for the player to confirm the current video."); return; }
        report(account.sendChat(id, text));
    }
    public void report(CompletableFuture<String> result) {
        result.whenComplete((text, error) -> Minecraft.getInstance().execute(() -> {
            if (error == null) notifyUser(text);
            else { LOGGER.warn("YouTube account operation failed", error); notifyUser("YouTube request failed; check latest.log."); }
        }));
    }
    public void notifyUser(String text) {
        message = text == null ? "" : text;
        messageUntil = System.nanoTime() + 8_000_000_000L;
        if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.displayClientMessage(Component.literal("[MCTube] " + message), false);
    }
    public void openSetup() {
        try { Files.createDirectories(configDir); }
        catch (IOException failure) { LOGGER.warn("Could not create configuration folder", failure); }
        Util.getPlatform().openUri(URI.create("https://github.com/Eabusham2/MCTube/blob/main/docs/ACCOUNT_SETUP.md"));
        Util.getPlatform().openPath(configDir);
    }
    public String currentVideoId() {
        return server == null ? "" : server.status().accountTarget(loadedSource, selectionCommand, System.nanoTime());
    }
    public String status() {
        if (!message.isEmpty() && System.nanoTime() < messageUntil) return message;
        if (surface != null && !surface.status().isEmpty()) return surface.status();
        if (server == null) return "Paste a YouTube video or playlist link to begin.";
        if (!server.status().message().isEmpty()) return server.status().message();
        if (!server.status().ready()) return "Waiting for YouTube. Interact to handle consent or playback prompts.";
        String transportState = playback.state().manualPaused() ? "Manual pause" : playback.state().autoPaused()
                ? (config.pauseWhenNotVisible && !renderer.ignoresVisibility() ? "Waiting for visibility" : "Paused") : switch (server.status().state()) {
                    case 0 -> "Ended"; case 1 -> "Playing"; case 2 -> "Paused"; case 3 -> "Buffering"; default -> "Ready";
                };
        String threshold = renderer.ignoresVisibility() ? "Topmost, no visibility pause" : config.pauseWhenNotVisible
                ? String.format(Locale.ROOT, "%.0f%% required", config.visibilityThreshold * 100) : "Visibility auto-pause off";
        return String.format(Locale.ROOT, "%s · %.1f%% visible · %s · %.2f×", transportState,
                visibleFraction() * 100, threshold, server.status().playbackRate());
    }
    private void releaseMedia() {
        speedBoostKey.reset();
        sentSpeedBoost = false;
        nextRateBridgeNanos = 0;
        if (surface != null) { surface.close(); surface = null; }
        if (server != null) { server.close(); server = null; }
        loadedSource = null;
        sourceCommand = 0;
        sentProvider = null;
        sentShuffle = null;
        sentState = null;
        playback.newSource();
    }
    public static MCTubeClient get() { return instance; }
    public ModConfig config() { return config; }
    public SkyVideoRenderer renderer() { return renderer; }
    public SurfaceVideoRenderer surfaceRenderer() { return surfaceRenderer; }
    public BrowserSurface surface() { return surface; }
    public YouTubeAccount account() { return account; }
    public boolean manuallyPaused() { return playback.state().manualPaused(); }
}
