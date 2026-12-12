<img src="src/main/resources/assets/mctube/icon.png" alt="MCTube icon" width="128" align="right">

# MCTube

**YouTube in the sky, on the floor, or on a wall.** Client-side Fabric mod for **Minecraft Java 1.21.11**.

Paste a video, live stream or playlist and watch it on a screen in the sky, on a surface screen on the floor or a wall, or both. Both views share one player, playback position and audio. The sky screen follows your view and stops above the horizon when you look down, and the horizon drops when you're high above the ground. In dynamic mode it stays centered on your view at any angle, even over the ground. The surface screen follows the floor or locks to a nearby block face. Playback and audio pause when neither screen is at least **90% visible**. The threshold, automatic visibility pause and sky cloud opacity are configurable. MCTube was previously called SkyTube.

[Download releases](https://github.com/Eabusham2/MCTube/releases) · [Report an issue](https://github.com/Eabusham2/MCTube/issues) · [Account setup](docs/ACCOUNT_SETUP.md)

| The screen in the sky | Flying with an elytra |
|---|---|
| ![A video on the sky screen above the horizon](docs/images/screen-in-the-sky.png) | ![The sky screen while flying with an elytra](docs/images/flying-with-elytra.png) |
| **Player menu** | **Display menu** |
| ![The Player page of the MCTube menu](docs/images/player-menu.png) | ![The Display page of the MCTube menu](docs/images/display-menu.png) |
| **Dynamic mode** | **Screens menu** |
| ![A video on the dynamic screen, centered over the ground while looking down from high up](docs/images/dynamic-mode.png) | ![The Screens page of the MCTube menu with the sky mode and Topmost controls](docs/images/screens-menu.png) |

<sub>Video: Big Buck Bunny, © Blender Foundation, CC BY 3.0. The elytra view and the Player and Display menus are shown with a test pattern.</sub>

## Install

1. Install **Minecraft Java 1.21.11** with **Fabric Loader 0.19.3 or newer** and **Java 21**.
2. Add these separate dependencies to that instance's `mods` folder:
   - [Fabric API for 1.21.11](https://modrinth.com/mod/fabric-api/versions?g=1.21.11), **0.141.6+1.21.11 or newer**.
   - [MCEF Modern 0.3.3+mc1.21.11.jcef146.0.10](https://modrinth.com/mod/mcef-modern/version/NfheQM6w). Use **MCEF Modern**, not the legacy MCEF mod.
3. Download the normal `mctube-fabric-1.21.11-<version>.jar` from the [latest release](https://github.com/Eabusham2/MCTube/releases/latest) and put it in the same `mods` folder. The `-sources.jar` is for developers. The release workflow publishes only after the required checks pass.
4. Start the game and enter a world. Press **Y**.

The first video initializes MCEF asynchronously and may download its Chromium native bundle. MCTube displays initialization progress. The game and the browser need internet access. This is a client mod: a server does not need to install it, and other players do not see your screen or hear its audio.

### Upgrading from SkyTube

Replace the old `skytube-fabric-...jar` in your `mods` folder with the MCTube JAR. **Install only one of them**, along with the existing Fabric API and MCEF Modern dependencies.

Existing playback preferences, the saved master on/off state, sky placement and stored account connection are retained from the active folder selected below. Custom key assignments are preserved. New surface settings start with **Surface off**, so upgrading does not add a second visible screen automatically. The existing one-time placement migration for very old SkyTube settings remains unchanged.

MCTube chooses its settings and account folder as follows:

| Existing folders in the Minecraft instance | Folder MCTube uses |
| --- | --- |
| `config/mctube` exists | `config/mctube`, including when both folders exist |
| Only `config/skytube` exists | The existing `config/skytube` folder, in place |
| Neither exists | A new `config/mctube` folder |

The folders are not merged. Leave an existing account folder in place; **Y → Account → Account setup** opens the folder actually in use. Ordinary preferences remain in `settings.json` inside that folder.

## First video

1. Look toward the part of the sky where you want the video.
2. Press **Y**, paste a YouTube link, choose a provider if desired, and click **Load**.
3. Close the menu. The video starts when the configured fraction is visible.
4. New installations start with **Master screens on**, **Sky on**, and **Surface off**. The sky follows your view by default. Press **H** to lock its current direction; press **H** again to unlock and follow your view.
5. Use **Interact** in the Player page to click YouTube's own player, consent dialog, captions, controls and chat sidebar.
6. To try the second view, open **Y → Screens**, turn **Surface on**, close the menu and look at the floor ahead. Each screen has its own on/off setting and lock.

Supported inputs include ordinary watch links, `youtu.be`, Shorts, `/live/`, embed links, video IDs, playlist links and playlist IDs. Start times such as `?t=1m30s` are preserved. A link containing a video and playlist starts at that video when it belongs to the playlist.

## Keys and menu

Every key can be changed in **Options → Controls → Key Binds → MCTube**.

| Default | Action |
| --- | --- |
| **Y** | Open the popup menu |
| **U** | Manually pause / resume |
| **J** | Rewind, initially 10 seconds |
| **N** | Click YouTube's available **Skip Ad** button |
| **H** | With Surface enabled, lock / unlock a targeted surface screen or nearby floor/wall; otherwise use the sky lock |
| **V** | Master on/off for both screen views, preserving their individual on/off choices |
| **B** | Toggle the screen being looked at; look down for a hidden surface screen or up for a hidden sky screen |
| **[** / **]** | Decrease / increase playback speed |
| **G** | Hold for **1.75×** on videos or live streams; double-tap to toggle on regular videos only |

The popup has **Player**, **Display**, **Account**, and **Screens** pages. The original Player, Display and Account controls remain: Load, provider selection, play/pause, rewind, ad skip, previous/next, shuffle, speed, Go live, Interact, master screen toggle, volume, visibility threshold, automatic visibility pause, sky screen size, cloud opacity, sky lock, live mode and catch-up. The Screens page adds independent Sky/Surface switches, surface orientation, distance, width, lock and reset controls. Settings save automatically.

**V** changes master power without changing either screen's individual selection. **B** first targets a surface screen under the crosshair, even while hidden; otherwise looking down selects Surface and looking level or up selects Sky. With Surface enabled, **H** selects it when aimed at its screen or a floor/wall within **8 blocks**, when looking down, or when Surface is the only enabled view. This lets H capture a new wall while both views are on. Otherwise H keeps the original sky-lock behavior. The Display page's sky lock and Screens page's surface lock always operate their respective screen directly.

Hold the speed key for **1.75×** on both videos and live streams. On regular videos, two short taps within **300 ms** toggle the boost; a long hold stays momentary. Live streams use **hold only**: enabling **Live stream** clears an existing video toggle and disables double-tap toggling. Releasing a momentary boost restores the selected speed, or **1.4×** if live catch-up still needs it. Manual **1.75×** takes priority over automatic catch-up. Menus and loss of focus suspend the boost; an intentional video toggle resumes with gameplay and resets when leaving the world.

Rewind, Previous, Next and Go live require the chosen player to finish loading. If you press one of these controls too early, a message says the action did not run and asks you to retry when ready.

Manual pause is remembered while looking away and back. Automatic visibility changes do not cancel it. Disable **Auto-pause by visibility** on the Display page to keep playback and audio running when looking away or when terrain covers both screens, including at 0% visibility. Manual pause, a covering game menu, leaving the world, master power off, both individual screens off and losing window focus still inhibit playback. The interaction screen counts as visible because it shows the actual video. Chat input remains usable without stopping playback.

## Providers and advertisements

| Provider option | Behavior |
| --- | --- |
| **YouTube No-Cookie** (default) | Uses `www.youtube-nocookie.com` in the official IFrame Player. |
| **YouTube** | Uses `www.youtube.com` in the official IFrame Player. |
| **yout-ube (No-Cookie destination)** | Uses the No-Cookie destination to which `yout-ube.com` currently redirects. Retains MCTube's controls and playlist state without navigating through that intermediary. |

The provider dropdown is available when loading links and can also change an existing player. `yout-ube` links can be pasted directly. [yout-ube describes its service as a redirect to YouTube No-Cookie](https://www.yout-ube.com/), so its option uses the same embed host as No-Cookie.

**No-Cookie mode is not a guaranteed ad blocker.** [YouTube documents that privacy-enhanced embeds can still show non-personalized ads](https://support.google.com/youtube/answer/171780?hl=en). The **Skip Ad** hotkey clicks a visible, enabled Skip button in the actual player. Each press checks once; if Skip is not available yet, press again after the button appears. It does not fast-forward normal videos or bypass non-skippable ads. You can always open **Interact** to use the real controls. YouTube can change the Skip button's markup, so failures are reported rather than falsely presented as successful skips.

## Sky placement, visibility and clouds

The display is an actual perspective-projected sky plane, rendered before terrain (in dynamic mode or with Topmost ticked it's drawn after the world instead; see below). It follows your view by default, with its bottom edge held at or above the horizon: the far edge of the ground in front of you, where the fog begins. On the ground that's just below eye level. High above the ground, such as on a tower or flying with an elytra, the horizon drops, up to **30° below eye level**, so you can look further down and keep watching. When the screen stops moving down, its bottom edge rests on the ground with no sky showing underneath. It moves smoothly as you climb and descend. Looking down past the horizon stops the screen's vertical movement at that limit while it continues following your horizontal turns. Looking far enough down can move the screen out of view; the visibility rule still applies unless disabled.

**Y → Display → Screen width** adjusts its angular width from **15° to 110°**, with **54°** as the default. Height scales proportionally, and the horizon limit adapts to the selected size and your height above the ground. Hills, buildings and entities can still cover the video and affect its measured visibility. Your own character and anything you ride never count as cover, so **third person, freelook and elytra flight** keep playing.

When the sky is the target, **H** pins its currently displayed direction and a second press resumes following your view. The Display page has one matching sky button that changes between **Lock position** and **Unlock (follow)**. A locked sky screen still travels with you, so walking or flying does not leave it behind, and loading another video keeps its direction. A screen locked below eye level in the air rises to the horizon when you land and returns when you fly up again. To choose a new sky position, unlock, look where you want it and lock again. Settings from version 1.0.6 or earlier switch to following once during upgrade; later lock choices are saved normally. Surface locking is independent and uses a fixed world position instead.

Terrain and entities render naturally in front of the screen. The optional chat panel is appended on the right; the **video itself remains centered** until constrained by the horizon.

The visibility threshold uses the video's frustum-clipped projected area plus an occlusion sample grid. It samples **20 × 12 rays at most ten times per second**, using the current rendered terrain sections and entity bounds. Source and flowing lava count as opaque; transparent water does not. This includes overhead blocks beyond the horizontal render-distance radius and excludes loaded sections that are not drawn. The visibility slider saves the whole percentage shown in its label. Short debounce intervals avoid rapid play/pause flicker at the threshold. This is an estimate rather than pixel-perfect measurement of every transparent pixel, entity silhouette, particle or shader effect. HUD elements and the chosen cloud opacity are not subtracted from this estimate. The chat sidebar does not count toward the video's visibility percentage.

### Dynamic mode and Topmost

**Y → Screens → Mode** switches the sky screen between **Sky** (above) and **Dynamic**. Dynamic keeps the screen centered on your view at the same size whether you look up, straight ahead or down at the ground, wherever you are. It's drawn over the ground and anything else in the world, so it's never hidden behind terrain. **H** pins it exactly where you're looking, above or below the horizon, at that size. Its visibility counts only how much of it is inside your view, so a pinned dynamic screen pauses when you turn away from it.

The **Topmost** tick next to it applies to Sky mode only. When ticked, the sky screen keeps its normal placement but is drawn on top of everything, and the visibility pause is off, so playback keeps going wherever you look. Unticked, the sky screen works exactly as described above.

Cloud opacity is applied only inside the sky screen's projected area, including its chat sidebar. **0%** hides those cloud fragments; **100%** restores vanilla clouds. The cloud slider saves the whole percentage shown in its label. Clouds outside the sky display retain their normal appearance. The implementation handles vanilla Fast and Fancy cloud pipelines; render-replacing shader packs and other mods that replace cloud/world rendering require separate compatibility testing.

## Surface screen

Open **Y → Screens** to enable the surface view. It uses the same current video, playlist, playback controls and optional chat sidebar as the sky screen. Enabling both creates two views of one player, with one audio stream.

| Screens control | Default | Behavior |
| --- | --- | --- |
| Master screens | On | Powers the selected screen views together |
| Sky | On | Enables the original sky view |
| Mode | Sky | **Sky** keeps the screen above the horizon; **Dynamic** keeps it centered on your view at any angle, drawn over the ground |
| Topmost | Off | Sky mode only: draws the sky screen on top of everything and turns off the visibility pause |
| Surface | Off | Enables the floor or locked block-face view |
| Surface faces viewer | Off | Tilts a floor screen toward the viewer while keeping its bottom edge anchored |
| Surface distance | 1.5 blocks | Places the following floor screen this far horizontally ahead; adjustable from 0.25 to 8 blocks |
| Surface width | 1.4× | Multiplies the player's width; adjustable from 0.5× to 3× |
| Lock surface / Unlock surface | Following | Captures a world position or returns to following the floor |
| Reset surface | — | Clears the lock and restores flat orientation, 1.5-block distance and 1.4× width |

These are fresh-install defaults. An upgrade keeps its saved master power setting.

The following screen lies flat on the floor ahead by default and moves with the player. At the normal **0.6-block player width**, its default video width is about **0.84 blocks**, with a proportional 16:9 height. A supporting floor is required; the following screen is not drawn when no floor is found below its placement. **Surface faces viewer** tilts the floor screen toward you about its bottom edge so the lower half does not sink through the floor.

To place the screen on a wall, enable Surface, aim at a nearby wall and press **H** or use **Screens → Lock surface**. H can capture a new floor or wall with both screen views enabled. Locking checks the block face under the crosshair up to **8 blocks** away; if no face is hit, the explicit surface lock uses the current floor placement when available. The saved point, face normal, orientation and dimension hold the surface screen at that world location as you move or turn. A locked placement is displayed only in its saved dimension. **Unlock surface** returns it to following the floor and leaves the sky lock unchanged.

With **Surface faces viewer off**, the video projects onto the visible block faces around the placement. It can wrap across visible floor/wall edges and stepped surfaces. Only the faces reached by the projection receive video; holes and hidden backs are skipped. The screen uses world depth, so nearer blocks and entities can cover it. This surface projection remains separate from the original horizon-constrained sky plane.

### Visibility with two screens

Each enabled screen measures its own visibility. Shared playback uses the **higher** of those two percentages, with the existing **90%** default threshold and debounce. For example, a 95%-visible floor screen keeps playback running while the sky is hidden; two 50%-visible screens still fall below the threshold. Their percentages are not added. The chat sidebar is excluded from the video visibility measurement in both views. With **Topmost** ticked, the sky screen always counts as fully visible.

The Display page's **Auto-pause by visibility** switch controls this shared rule. Disabling it allows the selected views to keep playing when out of sight; master power, individual screen selection, manual pause, focus and menus continue to apply as described above.

## Playlists and live streams

Playlists have previous/next controls and shuffle on/off. Playlist playback is handled by YouTube; private, restricted, region-blocked or embedding-disabled items can be unavailable. Authentication for account actions does not unlock restricted content in the embedded player.

Enable **Live stream** for a live broadcast; `/live/` URLs enable it automatically. **Catch-up** uses the media player's available edge, with YouTube's reported duration as a fallback estimate. Small gaps above **2 seconds** use **1.4×** playback until about **1 second** from the available edge. Gaps above **8 seconds** retain the forward jump, limited to once every **15 seconds**; after it lands, any remaining gap above **1.25 seconds** uses **1.4×** until caught up. **Go live** also enables this final speed correction. A small margin near the edge avoids repeatedly switching speeds.

Temporary speeds are applied directly to the embedded media element so **1.4×** is not rounded to an IFrame API preset. The status shows the observed playback speed. Automatic catch-up backs off during buffering, seeking, pauses, ads, or an almost empty buffer, then resumes when playback can support it. A deliberate rewind suspends automatic catch-up until Go live or catch-up is enabled again. Catch-up cannot change the broadcaster's latency mode or remove upstream delay; the target is relative to the newest available video. DVR availability still depends on the stream.

Enable **Live chat** to show YouTube's chat beside the video. Use **Interact** for the sidebar. Reading the embedded chat does not require MCTube OAuth. Posting through the mod uses the optional account setup below. YouTube may disable chat or impose restrictions on a particular broadcast.

## Optional account controls

The Account page has Sign in, Sign out, Like, Dislike, Clear rating, Post comment and Send live chat. The local command is:

```text
/yt your live chat message
```

The prefix can be changed in the popup. Matching commands are consumed locally and **never sent to the Minecraft server**, even when sign-in is missing or a YouTube request fails. Matching drafts are also excluded from server command-completion requests. A comment or rating is sent only when you press its button; entering text alone does not post it. The Account page shows the confirmed current video ID and enables writes only while connected and outside playlist/provider transitions. Actions entered before sign-in completes are rejected immediately, so they cannot post later after consent. A button cannot silently act on a different item from the one it displayed.

Google account actions require a **Desktop OAuth client JSON** from your own Google Cloud project with YouTube Data API v3 enabled. See [the complete setup steps](docs/ACCOUNT_SETUP.md). Sign-in opens Google's authorization screen in your normal browser. MCTube does not ask for a Google password or try to sign into an embedded browser. This OAuth session authorizes API actions; it does not share your normal browser's YouTube cookies or Premium playback session with MCEF.

Refresh tokens use Windows DPAPI, macOS Keychain or Linux Secret Service when available; otherwise the connection lasts for the game session. Ordinary configuration is `settings.json` in the active `config/mctube` or retained `config/skytube` folder; see [upgrading](#upgrading-from-skytube). **Account setup** opens that exact folder. Do not share your OAuth file or account data.

## Build and verify

Use a JDK 21 installation:

```bash
./gradlew build
node --test tests/web/*.test.js
```

On Windows, use `gradlew.bat build`. Production and source JARs are written to `build/libs/`. The Gradle wrapper pins its distribution checksum. Exact dependency versions and upstream provenance are in [DEPENDENCIES.md](docs/DEPENDENCIES.md).

The single [**Build, test and release** workflow](.github/workflows/build.yml) runs Java and JavaScript tests and builds remapped JARs on **Linux and Windows**. It also runs the actual Minecraft/MCEF graphical fixture, cloud-shader pixel checks, and release-archive validation. See [TESTING.md](docs/TESTING.md) for commands and test scope.

To release, change `mod_version` in `gradle.properties` to a new version and push the commit to `main`. After every required job succeeds, that same workflow creates the matching `v<version>` tag and publishes the tested JAR, source JAR, and `SHA256SUMS.txt`. No separate tag push or release workflow is needed. Ordinary branch pushes and pull requests run the checks without publishing; a main commit with an already published version leaves that release unchanged.

Manual runs offer optional **macos** compilation/tests and a real **youtube** playback check with a selectable **video** ID. Both default to off. Enable **publish** on a manual `main` run to release after its checks, including any optional checks you selected. The release job verifies the tested commit and tag before publication and never replaces a published version with different files.

## Troubleshooting

- **Nothing happens after Load:** open Interact. A consent screen or browser autoplay restriction may require one click. Initialization progress and player errors are shown in the popup.
- **Error 101 / 150:** YouTube refused embedded playback. Open Interact to read its message; an embedding restriction or a YouTube verification requirement may apply.
- **YouTube asks you to confirm you are not a bot:** this is a YouTube challenge; complete it in Interact. It can also affect hosted CI runners, where the optional network playback check reports it as a failure, not a successful playback test.
- **Error 153:** YouTube did not accept the playback context. MCTube uses a real loopback HTTP page, iframe origin and referrer; check proxies or privacy filters that strip these headers.
- **Video is paused while the menu is open:** that menu covers the video. Close it or use Interact.
- **The surface screen is missing:** check Master screens and Surface on the Screens page. An unlocked screen needs a floor ahead; a locked screen needs its saved dimension. Reset surface restores the default following placement.
- **B or H chose the other screen:** aim directly at the visible surface, look down for Surface or up for Sky, or use the independent switches and lock buttons in the menu. H also captures a nearby floor/wall when Surface is enabled; the face must be within 8 blocks.
- **Clouds look wrong with a shader pack:** test the same scene with vanilla rendering and report the pack, mod list and game log.
- **Browser fails to initialize:** check MCEF Modern's platform/native requirements and `logs/latest.log`. This mod requires the exact 1.21.11 branch, not a 26.x build.
- **Chat, comment or rating is rejected:** connect the optional OAuth account, verify your project and test-user settings, and check the error. Quotas, disabled comments, members/subscriber-only chat and moderation rules are enforced by YouTube.

MCTube is not affiliated with Mojang, Microsoft, Google or YouTube. Its own code is MIT licensed. MCEF Modern and Chromium remain separate dependencies under their respective licenses.

The pinned MCEF release starts Chromium with web security disabled globally. MCTube keeps OAuth credentials and account actions outside that browser; see [the browser trust boundary](docs/SECURITY.md) before using it with other browser mods.

## Search keywords (ignore)

`mctube`, `minecraft`, `minecraft-java`, `minecraft-1-21-11`, `fabric`, `fabric-mod`,
`client-side`, `youtube`, `video-player`, `sky-screen`, `surface-screen`, `floor-screen`, `wall-screen`, `live-stream-playback`, `playlists`,
`live-chat`, `video-controls`, `visibility-pause`, `position-lock`, `cloud-opacity`, `playback-speed`,
`rewind`, `volume-control`, `mcef-modern`, `chromium`, `browser-player`, `youtube-iframe-api`,
`youtube-data-api`, `oauth`, `desktop-oauth`, `loopback-http`, `java`, `java-21`,
`javascript`, `gradle`, `fabric-api`, `captions`, `configurable-hotkeys`, `client-rendering`, `dynamic-screen`, `topmost`, `always-on-top`
