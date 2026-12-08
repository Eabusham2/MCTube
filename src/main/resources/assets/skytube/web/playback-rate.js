/* Runs in the YouTube frame: parent-page JavaScript keeps normal origin isolation. */
(() => {
    "use strict";
    const origins = ["https://www.youtube.com", "https://youtube.com", "https://www.youtube-nocookie.com"];
    const parentOrigin = location.ancestorOrigins?.[0] || "";
    if (!origins.includes(location.origin) || !location.pathname.startsWith("/embed/") ||
            !/^http:\/\/127\.0\.0\.1:\d+$/.test(parentOrigin) || window.parent === window ||
            window.__skyTubePlaybackRateBridge) return;
    window.__skyTubePlaybackRateBridge = true;

    let requestedRate = null, restoreRate = 1, expires = 0, controlled = null;
    const validRate = rate => Number.isFinite(rate) && rate > 0 && rate <= 4;

    function release(isAd) {
        if (!controlled) return;
        try {
            controlled.video.playbackRate = isAd ? 1 : restoreRate;
            controlled.video.preservesPitch = controlled.preservesPitch;
        } catch { /* The old media element may already be detached. */ }
        controlled = null;
    }

    function update(report = true) {
        const video = document.querySelector("video.html5-main-video") || document.querySelector("video");
        const isAd = Boolean(document.querySelector(".html5-video-player.ad-showing, .html5-video-player.ad-interrupting"));
        if (controlled && controlled.video !== video) release(false);
        if (performance.now() >= expires) requestedRate = null;
        if (requestedRate === null || isAd) release(isAd);
        else if (video) {
            try {
                controlled ??= {video, preservesPitch: video.preservesPitch};
                if (video.playbackRate !== requestedRate) video.playbackRate = requestedRate;
                video.preservesPitch = true;
            } catch { release(false); }
        }
        if (!report || !video || !validRate(video.playbackRate) || !Number.isFinite(video.currentTime)) return;
        let liveGap = null, bufferAhead = 0;
        try {
            if (video.seekable.length) {
                const edge = video.seekable.end(video.seekable.length - 1);
                if (Number.isFinite(edge)) liveGap = Math.max(0, edge - video.currentTime);
            }
            for (let i = 0; i < video.buffered.length; i++) {
                const start = video.buffered.start(i), end = video.buffered.end(i);
                if (start <= video.currentTime && end >= video.currentTime && Number.isFinite(end)) {
                    bufferAhead = Math.max(bufferAhead, end - video.currentTime);
                }
            }
        } catch { /* Media ranges can change while a new stream is selected. */ }
        window.parent.postMessage({type: "skytube-media-state", playbackRate: video.playbackRate,
            liveGap, bufferAhead, paused: Boolean(video.paused), seeking: Boolean(video.seeking),
            buffering: !video.paused && !video.ended && video.readyState < 3, isAd}, parentOrigin);
    }

    window.addEventListener("message", event => {
        if (event.source !== window.parent || event.origin !== parentOrigin ||
                event.data?.type !== "skytube-playback-rate") return;
        const {rate, restoreRate: baseRate} = event.data;
        if ((rate !== null && !validRate(rate)) || !validRate(baseRate)) return;
        requestedRate = rate;
        restoreRate = baseRate;
        expires = performance.now() + 2000;
        update(false);
    });
    setInterval(update, 250);
    update();
})();
