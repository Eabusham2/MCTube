"use strict";
const assert = require("node:assert/strict");
const test = require("node:test");
const vm = require("node:vm");
const {readFileSync} = require("node:fs");
const path = require("node:path");
const script = readFileSync(path.resolve(__dirname, "../../src/main/resources/assets/skytube/web/playback-rate.js"), "utf8");
const ranges = values => ({length: values.length, start: i => values[i][0], end: i => values[i][1]});

function media(initialRate = 1.25) {
    let rate = initialRate;
    return {writes: [], currentTime: 100, preservesPitch: false, paused: false, seeking: false, ended: false, readyState: 4,
        seekable: ranges([[40, 112]]), buffered: ranges([[90, 106], [110, 112]]),
        get playbackRate() { return rate; }, set playbackRate(value) { rate = value; this.writes.push(value); }};
}

function frame(options = {}) {
    let clock = 0, current = media(), ad = false;
    const messages = [], timers = [], listeners = [];
    const parent = {postMessage(data, origin) { messages.push({data, origin}); }};
    const origin = "http://127.0.0.1:34567";
    const ctx = vm.createContext({
        location: {origin: "https://www.youtube.com", pathname: "/embed/M7lc1UVf-VE", ancestorOrigins: [origin], ...options},
        parent, performance: {now: () => clock},
        document: {querySelector: selector => selector.startsWith(".html5-video-player") ? (ad ? {} : null) : current},
        addEventListener(type, fn) { if (type === "message") listeners.push(fn); },
        setInterval(fn, ms) { timers.push({fn, ms}); return timers.length; }
    });
    ctx.window = ctx;
    const install = () => vm.runInContext(script, ctx);
    install();
    return {ctx, messages, timers, listeners, install, video: () => current,
        replace: value => { current = value; }, ad: value => { ad = value; }, now: value => { clock = value; },
        tick: () => timers.forEach(timer => timer.fn()),
        send: (rate, restoreRate = 1.25, changes = {}) => listeners.forEach(fn => fn({origin, source: parent,
            data: {type: "skytube-playback-rate", rate, restoreRate}, ...changes}))};
}

test("bridge installs once and ignores untrusted commands without changing normal playback", () => {
    const f = frame(), v = f.video();
    f.install();
    assert.equal(f.timers.length, 1);
    assert.equal(f.timers[0].ms, 250);
    assert.equal(f.listeners.length, 1);
    f.send(null);
    f.send(1.4, 1, {origin: "http://127.0.0.1:9999"});
    f.send(1.4, 1, {source: {}});
    f.send("1.4");
    f.send(1.4, NaN);
    f.tick();
    assert.deepEqual(v.writes, []);
    assert.equal(v.preservesPitch, false);
    assert.equal(frame({ancestorOrigins: ["https://example.com"]}).timers.length, 0);
    assert.equal(frame({pathname: "/live_chat"}).timers.length, 0);
    assert.equal(frame({origin: "https://youtube.com.evil.test"}).timers.length, 0);
});

test("fractional overrides preserve pitch, release to the selected rate, and expire when commands stop", () => {
    const f = frame(), v = f.video();
    f.send(1.4);
    assert.equal(v.playbackRate, 1.4);
    assert.equal(v.preservesPitch, true);
    f.send(1.75);
    f.tick();
    assert.equal(f.messages.at(-1).data.playbackRate, 1.75);
    f.send(null, 1.5);
    assert.equal(v.playbackRate, 1.5);
    assert.equal(v.preservesPitch, false);
    const writes = v.writes.length;
    f.send(null, 2);
    assert.equal(v.writes.length, writes, "an idle bridge must not force a normal playback rate");
    f.send(1.4, 1);
    f.now(1900); f.send(1.4, 1);
    f.now(2100); f.tick();
    assert.equal(v.playbackRate, 1.4, "fresh commands renew the lease");
    f.now(3900); f.tick();
    assert.equal(v.playbackRate, 1);
    assert.equal(v.preservesPitch, false);
});

test("ads do not receive overrides and replacing the media element releases the old one", () => {
    const f = frame(), original = f.video();
    f.ad(true); f.send(1.4);
    assert.deepEqual(original.writes, []);
    f.ad(false); f.tick();
    assert.equal(original.playbackRate, 1.4);
    f.ad(true); f.tick();
    assert.equal(original.playbackRate, 1);
    assert.equal(f.messages.at(-1).data.isAd, true);
    f.send(1.75); f.tick();
    assert.equal(original.playbackRate, 1);
    f.ad(false); f.tick();
    assert.equal(original.playbackRate, 1.75);
    const next = media(1);
    f.replace(next); f.tick();
    assert.equal(original.playbackRate, 1.25);
    assert.equal(original.preservesPitch, false);
    assert.equal(next.playbackRate, 1.75);
    f.send(null, 1);
    assert.equal(next.playbackRate, 1);
});

test("telemetry measures the seekable edge and only the buffer range containing playback", () => {
    const f = frame(), v = f.video();
    assert.deepEqual({...f.messages.at(-1).data}, {type: "skytube-media-state", playbackRate: 1.25,
        liveGap: 12, bufferAhead: 6, paused: false, seeking: false, buffering: false, isAd: false});
    assert.equal(f.messages.at(-1).origin, "http://127.0.0.1:34567");
    v.currentTime = 107; v.readyState = 2; v.seeking = true;
    f.tick();
    assert.equal(f.messages.at(-1).data.bufferAhead, 0);
    assert.equal(f.messages.at(-1).data.buffering, true);
    v.seekable = ranges([]); v.paused = true;
    f.tick();
    assert.equal(f.messages.at(-1).data.liveGap, null);
    assert.equal(f.messages.at(-1).data.buffering, false);
});
