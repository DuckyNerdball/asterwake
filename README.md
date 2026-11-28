# Asterwake

An experimental fork of [Banana Native](https://git.eden-emu.dev/moceure/BananaNative) focused on gameplay performance, frame pacing and visual accuracy on Android. Development and device testing focus on the Snapdragon 8 Gen 2 AYN Thor with Adreno 740, using The Legend of Zelda: Ocarina of Time and Kirby Air Riders, and since Preview 9 some Switch 1 games.

**[Download Preview 9](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131)** · [Install and build](ASTERWAKE.md) · [All releases](https://github.com/Link-248/asterwake/releases)

## Preview 9

Preview 9 ships **0.3.51-aw131**, built from the tagged source. It keeps everything in Preview 8 and adds:

- **Switch 1 games.** **Add game** now accepts Switch 1 title IDs (`0100…`). A game without a curated profile gets a generated one, then Prepare and the generic host, and the run-time shader layer (**Shaders while playing**) covers Maxwell shaders. On the Thor, DRAGON BALL: Sparking! ZERO prepares on the phone and plays: menus at 30 fps, the main menu at 59 fps and CPU battles at 55–60 fps. STAR WARS: The Force Unleashed plays at 60 fps, and Metroid Dread reaches its title screen. See [Switch 1 games](#switch-1-games-asterwake) for what is still open.
- **Renderer fixes found on Switch 1, shared by every game.** Sampled buffer textures had been bound as empty views, which left characters and lit materials black. They are now bound as texel buffers, with offsets aligned as the device allows. Masked colour clears and depth-stencil (D24S8) texture-to-buffer copies are now supported. Shader key tables are never rewritten once published, which fixes an out-of-bounds read and a use-after-free that also reached Switch 2 games. For Switch 1 games, a render target that writes over a compressed texture's memory now updates that texture, which fixes Sparking! ZERO's black battle ground.
- **Kirby Air Riders.** The race slowdown, the track lighting and shadow problems and the pale menu video, still open in Preview 8, are fixed. Kirby stays marked experimental ([notes](dm/games/040077201BE50000/README.md)).
- **Faster Prepare.** The code rewrite's scan runs natively on up to four threads. On the Thor, Sparking! ZERO's main module took 140 s instead of 640 s, with byte-identical output. A private decoder service runs the game's own Oodle decoder, so Prepare can read Oodle-compressed Unreal archives. The Prepare card shows the step, elapsed time and, once the rate is steady, the time left.
- **Encrypted NSP import.** Tap the key icon on Home to import your own `prod.keys`, then pick a base-game NSP in **Add game** and tap **Decrypt NSP** ([details](ASTERWAKE.md#import-an-encrypted-switch-nsp)).
- **Live shader layer.** While a game runs, the layer publishes new shaders after each small group, compute shaders first, so missing effects fill in sooner. Draws that use a new layer shader can come a few frames late instead of stalling the frame. A tools update with unchanged output keeps the shaders a phone has already built.
- **Frame rate caps for games that pick their own rate.** When the host finds no limiter in a game, its caps pace the game: 30, 40, 45 and 60, plus 90 and 120 on screens that support them. After the in-game panel raised a cap, the limiter stopped waiting (Metroid Dread ran at 118 fps on a 120 Hz screen); it now starts a new schedule.
- **Upstream Banana Native fixes.** Five upstream changes are ported: default vertex attributes, present ordering with LSFG pacing from the game's frame time, frame-step stalls no longer counted as late, dropped frames counted as shown, and Ocarina's white cloud at the Kokiri Forest exit (NaN mist output written as 0). These had a code review only, with no phone check.
- **Launcher.** **Add game** opens the file picker at once. **Asterwake on GitHub** replaces the Player wiki link. A new Settings › **Debug logs** toggle starts games with every log group. Controller focus and scrolling are fixed in the lists and the in-game panel. Every game, including one started from a frontend, now ends on Home. All 11 translations are updated.
- **Game icons from the internet.** A game with no icon of its own gets one from tinfoil.media, looked up by title ID (Ocarina of Time uses a fixed cover). Only the title ID is sent, with a fixed User-Agent and no cookies. The icon is cached, and offline the game simply shows no icon.

The [release notes](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131) list every change, what was measured, and the known issues. Install and update from the Asterwake release page. This build still has the upstream in-app update checker.

## Preview 8

Preview 8 ships **0.3.51-aw82**, built from the tagged source. It keeps everything in Preview 7 and adds:

- **Kirby Air Riders menu lighting fixed.** The Air Ride menu bakes its lighting once per load from light-probe textures it reads through the bindless texture pool. Pool slots could still point at images that had already been released, and the first frames read probe textures that were not made yet, so the cards, the title sign or the preview came out white, cyan, grey or dark until a restart. Released slots are now rewritten, and the textures a compute pass reads through a handle table are made before the pass runs. On the Thor the menu came out correct after three fresh boots and eleven races; before, every boot broke within two races.
- **Texture-pool handling.** A texture ID the game gives to a different texture shows the new texture at once, and a GPU-drawn image is shared with a new texture object only while it is still being drawn. These mechanisms are shared by all games; Ocarina was played in the field with no regression.
- **Quiet logs by default.** Every log line now sits behind one switch table with log groups, and default play writes no informational log lines. Put `DM_LOG=all` in `env.txt` for the previous logs; the `logs` and `switches` control commands list and change groups and switches while a game runs.

Install and update from the Asterwake release page. This build still has the upstream in-app update checker.

## Preview 7

Preview 7 ships the tested **0.3.51-aw52** APK. It brings the accumulated Asterwake work forward from Preview 6 and incorporates Banana Native **v0.3.51**. The fork originally started from v0.3.43. Our goal is at least 30 native FPS with consistent frame pacing and an accurate picture; demanding scenes still fall short.

- **Prepare before play.** Known graphics pipelines are prepared behind a progress screen before gameplay advances. Compatible driver caches and learned recipes are reused on later launches. Ocarina includes 4,335 starter recipes, up from 3,456 in the upstream base. New effects can still need compilation during play.
- **Less Ocarina vertex-shader work.** The Vulkan shader-library pass reduces repeated memory-table lookups in eligible vertex shaders. The earlier shader edits apply only when the original module digest matches, including compatible older libraries. See the [Ocarina measurements](dm/games/0400486024DEC000/README.md#asterwake-on-adreno-740).
- **Thor integration.** A tested Turnip driver, per-game recommendations, built-in controller labels and second-screen handling are included. Your driver, display and game settings remain configurable.
- **Experimental Kirby Air Riders 1.3.3.** The Android profile includes 3,805 observed pipeline recipes, shader/material work and memory-management changes. Floria Fields reached the finish and results on the tested 16 GB Thor. Menu instability and lighting defects remain. See the [Kirby notes](dm/games/040077201BE50000/README.md).
- **On-device preparation.** Import and shader preparation use your own game dump, with optional compute-pipeline preparation after a shader-library import. No game dump or device-specific compiled cache is distributed.

The pipeline-preparation and cache mechanisms are shared across games. The vertex-shader pass targets eligible shader patterns; its measured gains here are from Ocarina. Starter recipes, shader-edit tables and game recommendations are title-specific. Other titles have not been shown to gain the same amount.

Install and update from the Asterwake release page. This frozen aw52 build still has the upstream in-app update checker.

## Measured progress

These are measurements on the Thor with Turnip 27.0.0-20261117-r3. The shader comparisons isolate individual changes in earlier development builds whose optimizations are retained in aw52. They are **not a stock Banana Native versus aw52 benchmark**, and the gains should not be added together.

| Comparison | Before | After | Scope |
|---|---:|---:|---|
| Ocarina shader edits disabled → enabled | 7.7 native FPS / 126.8 ms GPU | 19.4 native FPS / 49.3 ms GPU | Same aw40 build, stationary Castle Town market, 960 × 540, 12 seconds per state |
| Vertex-shader rewrite, paired libraries | 49.3 ms GPU | 39.6 ms GPU | About 20% less GPU time at the same market spawn; tested on aw43, integrated in aw44 and retained in aw52 |
| Bundled Ocarina pipeline recipes | 3,456 | 4,335 | 879 more recipes than the original and v0.3.51 upstream bases; coverage, not an FPS measurement |

The saved **aw52 test-build Castle Town walk** measured **18.36 native FPS**, **74.62 ms p95** and **101.42 ms worst frame** across 112 frames, with **zero pending-pipeline skips**. It used a warm cache, full model/foliage distance, SGSR1 and frame generation off. This short capture is a regression baseline, not a claim of steady 30 FPS. A separate warm launch of the signed player APK checked 4,568 locally learned recipes in 4.2 seconds; first-time preparation can take much longer.

The [release notes](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw52) describe the tested build and remaining limits. Banana Native and [nxnative](https://github.com/seedds/nxnative) provide the underlying runtime, shader translation and much of the preparation machinery. The pre-play hold adapts upstream work; the Asterwake-specific changes and their measurements are documented in the game notes.

<p align="center"><img src="android/images/logo.svg" alt="Banana Native logo" width="128"></p>

## About Banana Native

Banana Native runs Switch 2 games from your own dumps on Android phones. Like Wine, it emulates no hardware: the
game's own ARM64 code runs on the phone's CPU, Banana Native supplies the system services it calls and translates its
graphics to Vulkan. It is an Android port of [nxnative](https://github.com/seedds/nxnative) by seedds.

> [!NOTE]
> Unofficial and experimental. Not affiliated with Nintendo, nxnative or Eden. No game dumps, firmware, keys or complete
> translated shader libraries are included. Use your own dump, made from your own console. Most of the
> code was written with an AI coding assistant (Claude) and tested by hand. [More](docs/players/about.md).

## Games

This table describes upstream Banana Native compatibility. See the Asterwake preview release notes for results on the Thor.

| Game | Version | Status | Notes |
|---|---|---|---|
| Donkey Kong Bananza (`040074A01BF12000`) | update 458752 | Supported | 30 fps |
| Fire Emblem Fortune's Weave (`04007EF01F8AE000`) | update 131072 | Supported | 30 fps; native 4:3 option; on Adreno 740 pick Turnip |
| Mario Kart World (`0400C3F00006E000`) | 1.8.0 | Supported | a phone cooler is recommended |
| Pokémon Pokopia (`0400A3A01EE4C000`) | update 655360 (Ver. 2.0.1) | Supported | about 60 fps |
| The Legend of Zelda: Ocarina of Time (`0400486024DEC000`) | 2.0 | Experimental | plays on the system driver and Turnip, full foliage; about 30 fps in Kokiri Forest, 50 indoors |
| Star Fox (`0400E88025B1A000`) | update 131072 | Supported | played from start to finish by a player, who reported no problems; frame rate and memory not measured |
| Mario Tennis Fever (`0400D4201C6EA000`) | update 327680 (1.1.1) | Experimental | plays at 60 fps on Turnip on the tested phone; Qualcomm's own driver stalls and shows dark patches on the player intros; a long first Prepare (35,045 shaders) |
| Fast Fusion (`040041E0212AE000`) | update 262144 | Experimental | in bring-up: title, menus and races at about 60 fps on the system driver and Turnip on the tested phone; the game's own GRAPHICS modes have no effect yet |
| Hyrule Warriors: Age of Imprisonment (`04003F40232DE000`) | update 196608 | Experimental | in bring-up: menus, opening movie, cutscenes and the first field at 52-56 fps on Turnip on the tested 16 GB handheld; battles and the system driver are not tested yet |
| Super Mario Bros. Wonder - Nintendo Switch 2 Edition (`040015100B514001`) | update 327680 (1.2.1), program 1 | Experimental | reached a first course at 30 fps on Turnip on one phone; the system driver is not tested; needs a dump with the edition's own program |
| Splatoon Raiders (`0400380020056000`) | update 65536 | Experimental | boots and runs, but not playable yet (very low frame rate) |

The app tells you if your dump is another version. Splatoon Raiders is not playable yet: it boots and runs at a very low
frame rate, and ships so that people can test it and help. Ocarina of Time: only version 2.0 is
tested; the first starts are slow (minutes of loading, then low fps and black frames) until the GPU driver's pipeline cache fills.
Games with a recommendation for your phone show it at the top of their ⋯ page: one tap applies it. Game language follows the
phone (Polish and Thai too, where the game has them) or can be set per game. [Experimental games](docs/guides/experimental-games.md) has their known problems and how to help.

### Switch 1 games (Asterwake)

These Switch 1 games have been run on the Thor through generated profiles. None has a curated profile, and each was tested only as far as the notes say.

| Game | Status on the Thor |
|---|---|
| DRAGON BALL: Sparking! ZERO (`010035F022078000`) | Prepares on the phone; menus 30 fps, main menu 59 fps, CPU battles 55–60 fps with the battle ground drawn correctly. Qualcomm's own driver is not tested |
| STAR WARS: The Force Unleashed (`0100153014544000`) | Opening crawl and about 6 minutes of Kashyyyk at 60 fps |
| Metroid Dread (`010093801237C000`) | Title screen at 51 fps, paced by the host; the host's frame rate caps apply |

## What you need

- An Android 13+ phone with a Snapdragon (Adreno) GPU and at least 12 GB of RAM, 16 GB for Mario Kart World
  (`0400C3F00006E000`). Tested on a Snapdragon 8 Elite Gen 5 with 16 GB, with the phone's own Qualcomm (system) driver
  and Turnip.
- Your own dump of the game, as a folder (or a `.nup` file of one): `base/`, and `updates/<version>/` and `dlc/` if you
  have them, each with `exefs/` and `romfs/`. The Android app reads plaintext NSPs in place, and with your own `prod.keys` it can
  [import an encrypted Switch NSP](ASTERWAKE.md#import-an-encrypted-switch-nsp).
- Recommended: a Windows PC or a Mac, and a phone cooler.

## Setup

Each game is prepared once into a **pack** (its code rewritten for Android, its shaders translated for Vulkan). A
computer does this much faster than the phone.

Install the [Asterwake preview APK](https://github.com/Link-248/asterwake/releases) and use **Add game** to select your own dump: the file picker opens at once. Pick a `.nup` or `.nsp`, or any file inside a dump folder to add that folder. The single-file picker can open a supported .nup in place. Upstream APKs are available from [Banana Native Releases](https://git.eden-emu.dev/moceure/BananaNative/releases).

**PC (Windows) or Mac** ([guide](docs/guides/pc-mac-packing.md)). Mac: tested. Windows: new and not yet tested on a
real PC — please report how it goes.

1. Download this repository and double-click `scripts\bananative.bat` (Windows) or `scripts/bananative.command`
   (Mac). The first time, it installs its tools (about 400 MB) into a folder you pick.
2. Pick the game (its folder or `.nup` file) and click **Prepare**.
3. Copy the game folder to the phone, and the pack next to it: `<title ID>-work/android-pack`.
4. In the app, tap **Add game** and pick the game folder. It finds the pack. (Or use **Import pack…** with the pack
   folder.)

**Phone only** ([guide](docs/guides/getting-started.md)): copy the game folder to the phone, tap **Add game**, then
**Prepare**. It runs in the background and can be paused; keep the phone on the charger. The first Prepare takes
about 20–45 minutes (mostly translating shaders). Prepare is incremental: later runs reuse existing shaders and
only rewrite code when its key changes (a few minutes). A computer is recommended for Mario Kart World (`0400C3F00006E000`).

## Problems

- Settings › **Readiness check** says what your phone is missing and fixes most items.
- A game's ⋯ button › **Share log** shares its log.
- Report Asterwake problems in an [issue](https://github.com/Link-248/asterwake/issues/new/choose), including the app version, device, driver and log. More: [Troubleshooting](docs/guides/troubleshooting.md).

> [!IMPORTANT]
> Download Asterwake and Banana Native APKs from their respective release pages. Nobody from the project will ask you
> for money, keys or game files.

## Guides

[Getting started](docs/guides/getting-started.md) ·
[PC or Mac](docs/guides/pc-mac-packing.md) ·
[Storage access](docs/guides/storage-access.md) ·
[Saves](docs/guides/saves.md) ·
[Packs and app updates](docs/guides/packs-and-updates.md) ·
[GPU drivers](docs/guides/gpu-drivers.md) ·
[Troubleshooting](docs/guides/troubleshooting.md) ·
[Experimental games](docs/guides/experimental-games.md)

## More

[Features](docs/players/features.md) ·
[Performance](docs/players/performance.md) ·
[How it works](docs/players/how-it-works.md) ·
[About the project](docs/players/about.md) ·
[Videos and device reports](docs/players/videos.md) ·
[History](docs/players/history.md)

## Contributing

Each game's note says what is known and what is open ([games table](dm/games/README.md#games)); working on the code:
[docs/agents](docs/agents/README.md), [android/README.md](android/README.md). The experimental games need the
most help: see the issues marked
[help wanted](https://github.com/moceure/BananaNative/issues?q=is%3Aissue+is%3Aopen+label%3A%22help+wanted%22).

## Contributors

Thank you to everyone whose pull requests are part of Banana Native:

<!-- contributors:start -->
[1982tito](https://git.eden-emu.dev/1982tito), [aidankinzett](https://git.eden-emu.dev/aidankinzett), [Amost-](https://github.com/Amost-), [blasteryui](https://git.eden-emu.dev/blasteryui), [casual-goon](https://git.eden-emu.dev/casual-goon), [Cer0-D](https://github.com/Cer0-D), [cr1stian](https://git.eden-emu.dev/cr1stian), [dopper](https://git.eden-emu.dev/dopper), [drew2388](https://git.eden-emu.dev/drew2388), [endSly](https://git.eden-emu.dev/endSly), [FrenklinFish](https://git.eden-emu.dev/FrenklinFish), [huahuahuahuahuahuahuahua](https://github.com/huahuahuahuahuahuahuahua), [iH8Ecchi](https://git.eden-emu.dev/iH8Ecchi), [inazuma2k8](https://git.eden-emu.dev/inazuma2k8), [ishtiaq156](https://github.com/ishtiaq156), [ligne12](https://github.com/ligne12), [loganrennick](https://git.eden-emu.dev/loganrennick), [lsmsmx](https://github.com/lsmsmx), [miol7s.h](https://git.eden-emu.dev/miol7s.h), [mleo2003](https://github.com/mleo2003), [MOHAMM3DX](https://git.eden-emu.dev/MOHAMM3DX), [nebadasSwifty](https://git.eden-emu.dev/nebadasSwifty), [nevercholt](https://git.eden-emu.dev/nevercholt), [Omnicrash](https://git.eden-emu.dev/Omnicrash), [P1R4N351](https://git.eden-emu.dev/P1R4N351), [parsifal295](https://github.com/parsifal295), [pyrodonkey](https://git.eden-emu.dev/pyrodonkey), [racerx](https://git.eden-emu.dev/racerx), [Raphix91](https://github.com/Raphix91), [sabogalc](https://git.eden-emu.dev/sabogalc), [ts-miller](https://git.eden-emu.dev/ts-miller), [v0lumehi](https://github.com/v0lumehi), [vscunha](https://git.eden-emu.dev/vscunha), [Wick3dPhant0m](https://git.eden-emu.dev/Wick3dPhant0m), [wraphs](https://git.eden-emu.dev/wraphs)
<!-- contributors:end -->

## Licence and credits

The Android app is **GPL-3.0-or-later** as a whole ([android/NOTICE.md](android/NOTICE.md)), because it includes frame
generation ported from [Eden](https://git.eden-emu.dev/eden-emu/eden) / [lsfg-vk](https://github.com/PancakeTAS/lsfg-vk)
and task and mesh shader lowering from [switch2mac](https://github.com/azmasm/switch2mac) /
[Eglantine](https://github.com/djihads80/eglantine). Each release is built from its tagged commit. nxnative's own files
keep their MIT licence ([LICENSE](LICENSE)); third-party code keeps its own ([dm/third_party](dm/third_party/README.md)),
and the shader translator built from it is GPL-3.0-or-later ([dm/third_party/ryujinx](dm/third_party/ryujinx/README.md)).
A few shader translator fixes are adapted from [nx2android](https://github.com/shirai91/nx2android) (MIT), credited in
[android/NOTICE.md](android/NOTICE.md).

Built on **[nxnative](https://github.com/seedds/nxnative)** by seedds (MIT) and everything it credits in its
[acknowledgements](docs/nxnative.md#acknowledgements), among them [d2r-mobile](https://github.com/jhaizhou-ops/d2r-mobile)
and [Ryujinx](https://github.com/Ryujinx/Ryujinx)'s shader translator. Mario Kart World (`0400C3F00006E000`) findings
from [kartnative](https://github.com/pahorema/kartnative) (pahorema) and switch2mac (azmasm). Thanks to all of them and
to everyone who reported issues or sent pull requests.

Only use games you own. Don't ask for games, keys or dumps.
