package dev.eyad.skytube.client;

import net.dimaskama.mcef.api.MCEFBrowser;
import org.cef.browser.CefFrame;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Installs exact-rate control inside the player frame without relaxing browser security. */
public final class PlaybackRateBridge {
    private static final Set<String> HOSTS = Set.of("youtube.com", "www.youtube.com", "www.youtube-nocookie.com");
    private static final String SCRIPT = loadScript();

    private PlaybackRateBridge() {}

    public static void install(MCEFBrowser browser) {
        if (browser == null || SCRIPT.isEmpty()) return;
        try {
            var cef = browser.getCefBrowser();
            if (cef == null) return;
            var ids = cef.getFrameIdentifiers();
            if (ids == null) return;
            for (String id : ids) {
                CefFrame frame = cef.getFrameByIdentifier(id);
                if (frame == null || !frame.isValid()) continue;
                String url = frame.getURL();
                if (isPlayerFrame(url)) frame.executeJavaScript(SCRIPT, url, 1);
            }
        } catch (RuntimeException ignored) { /* Frames can disappear while Chromium navigates or closes. */ }
    }

    private static boolean isPlayerFrame(String url) {
        if (url == null) return false;
        try {
            URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && HOSTS.contains(uri.getHost())
                    && uri.getUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                    && uri.getPath() != null && uri.getPath().startsWith("/embed/");
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static String loadScript() {
        try (var in = PlaybackRateBridge.class.getResourceAsStream("/assets/skytube/web/playback-rate.js")) {
            return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ignored) { return ""; }
    }
}
