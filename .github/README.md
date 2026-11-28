# Asterwake

An experimental fork of [Banana Native](https://git.eden-emu.dev/moceure/BananaNative) focused on gameplay performance, frame pacing and visual accuracy on Android. Development and device testing focus on the Snapdragon 8 Gen 2 AYN Thor with Adreno 740, using The Legend of Zelda: Ocarina of Time and Kirby Air Riders, and since Preview 9 some Switch 1 games.

**[Download Preview 9](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131)** · [Install and build](../ASTERWAKE.md) · [All releases](https://github.com/Link-248/asterwake/releases)

## What Asterwake adds

Asterwake keeps Banana Native's runtime and adds what a Snapdragon handheld like the AYN Thor needs to play well:

- **Thor integration.** A tested Turnip driver is bundled, with per-game recommendations, built-in controller labels and second-screen handling. Your driver, display and game settings stay configurable.
- **Prepare before play.** Known graphics pipelines are prepared behind a progress screen before gameplay advances, from bundled starter recipes (4,335 for Ocarina of Time, 3,805 for Kirby Air Riders) and the recipes your device learns. Compatible driver caches are reused on later launches.
- **Shaders while playing.** A game without a translated shader library can start at once: a run-time layer translates the shaders it asks for and publishes them in small groups while you play, compute shaders first.
- **Switch 1 games.** **Add game** accepts Switch 1 titles. A game without a curated profile gets a generated one, then the same Prepare.
- **Prepare on the phone.** The code rewrite scans on several cores, the game's own Oodle decoder reads compressed Unreal archives, and the Prepare card shows the step, elapsed time and time left. Prepare can be paused and resumed.
- **Encrypted NSP import.** Import your own console's `prod.keys` once, then decrypt your base-game NSP into a `.nup` on the device ([details](../ASTERWAKE.md#import-an-encrypted-switch-nsp)).
- **Frame rate caps for every game.** Even a game that picks its own rate can be capped at 30, 40, 45 or 60, and at 90 or 120 on screens that support them.
- **Graphics fixes measured on the Thor.** Fewer vertex-shader memory lookups in Ocarina, and texture-pool, buffer-texture and render-target fixes shared by every game ([measured progress](#measured-progress)).
- **Launcher.** Controller navigation throughout, quiet logs by default with a Settings › **Debug logs** switch, and game icons looked up by title ID for games that have none (only the title ID is sent).

## Games on the Thor

Results on the AYN Thor (Snapdragon 8 Gen 2, Adreno 740, 16 GB) with the bundled Turnip driver. Upstream compatibility on phones is in [About Banana Native](#games).

| Game | Status on the Thor |
|---|---|
| The Legend of Zelda: Ocarina of Time (`0400486024DEC000`) | Plays with full foliage; about 22–25 fps in Castle Town against a goal of 30 ([notes](../dm/games/0400486024DEC000/README.md)) |
| Kirby Air Riders (`040077201BE50000`) | Experimental; menus and races at 30 fps ([notes](../dm/games/040077201BE50000/README.md)) |
| DRAGON BALL: Sparking! ZERO (`010035F022078000`) | Switch 1, generated profile; menus 30 fps, main menu 59 fps, battles 55–60 fps; Qualcomm's own driver not tested |
| STAR WARS: The Force Unleashed (`0100153014544000`) | Switch 1, generated profile; opening crawl and about 6 minutes of Kashyyyk at 60 fps |
| Metroid Dread (`010093801237C000`) | Switch 1, generated profile; title screen at 51 fps, paced by the host |

## Releases

Each release's notes list its changes, what was measured and its known issues. Install and update from the [release page](https://github.com/Link-248/asterwake/releases); the app's in-app update checker is still upstream's.

- **[Preview 9](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131)** (0.3.51-aw131, latest): Switch 1 games, Kirby Air Riders fixes, faster Prepare on the phone, encrypted NSP import, the live shader layer and frame rate caps for every game.
- **[Preview 8](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw82)** (0.3.51-aw82): Kirby Air Riders menu lighting, texture-pool handling and quiet logs.
- **[Preview 7](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw52)** (0.3.51-aw52): Prepare before play, Ocarina vertex-shader work, Thor integration and Banana Native v0.3.51.

## Measured progress

These are measurements on the Thor with Turnip 27.0.0-20261117-r3. The shader comparisons isolate individual changes in earlier development builds whose optimizations are retained in aw52 and later builds. They are **not a stock Banana Native versus aw52 benchmark**, and the gains should not be added together.

| Comparison | Before | After | Scope |
|---|---:|---:|---|
| Ocarina shader edits disabled → enabled | 7.7 native FPS / 126.8 ms GPU | 19.4 native FPS / 49.3 ms GPU | Same aw40 build, stationary Castle Town market, 960 × 540, 12 seconds per state |
| Vertex-shader rewrite, paired libraries | 49.3 ms GPU | 39.6 ms GPU | About 20% less GPU time at the same market spawn; tested on aw43, integrated in aw44 and retained in aw52 |
| Bundled Ocarina pipeline recipes | 3,456 | 4,335 | 879 more recipes than the original and v0.3.51 upstream bases; coverage, not an FPS measurement |

The saved **aw52 test-build Castle Town walk** measured **18.36 native FPS**, **74.62 ms p95** and **101.42 ms worst frame** across 112 frames, with **zero pending-pipeline skips**. It used a warm cache, full model/foliage distance, SGSR1 and frame generation off. This short capture is a regression baseline, not a claim of steady 30 FPS. A separate warm launch of the signed player APK checked 4,568 locally learned recipes in 4.2 seconds; first-time preparation can take much longer. A later Castle Town walk on the Preview 9 tree (aw85, after the Switch 1 work) measured **22.36 native FPS**, **48.3 ms p95** and **57.8 ms worst frame**, with no frame over 66 ms.

The [release notes](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw52) describe the tested build and remaining limits. Banana Native and [nxnative](https://github.com/seedds/nxnative) provide the underlying runtime, shader translation and much of the preparation machinery. The pre-play hold adapts upstream work; the Asterwake-specific changes and their measurements are documented in the game notes.

<p align="center"><img src="../android/images/logo.svg" alt="Banana Native logo" width="128"></p>

## About Banana Native

Banana Native runs Switch 2 games from your own dumps on Android phones. Like Wine, it emulates no hardware: the
game's own ARM64 code runs on the phone's CPU, Banana Native supplies the system services it calls and translates its
graphics to Vulkan. It is an Android port of [nxnative](https://github.com/seedds/nxnative) by seedds.

> [!NOTE]
> Unofficial and experimental. Not affiliated with Nintendo, nxnative or Eden. No game dumps, firmware, keys or complete
> translated shader libraries are included. Use your own dump, made from your own console. Most of the
> code was written with an AI coding assistant (Claude) and tested by hand. [More](../docs/players/about.md).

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
phone (Polish and Thai too, where the game has them) or can be set per game. [Experimental games](../docs/guides/experimental-games.md) has their known problems and how to help.

## What you need

- An Android 13+ phone with a Snapdragon (Adreno) GPU and at least 12 GB of RAM, 16 GB for Mario Kart World
  (`0400C3F00006E000`). Tested on a Snapdragon 8 Elite Gen 5 with 16 GB, with the phone's own Qualcomm (system) driver
  and Turnip.
- Your own dump of the game, as a folder (or a `.nup` file of one): `base/`, and `updates/<version>/` and `dlc/` if you
  have them, each with `exefs/` and `romfs/`. The Android app reads plaintext NSPs in place, and with your own `prod.keys` it can
  [import an encrypted Switch NSP](../ASTERWAKE.md#import-an-encrypted-switch-nsp).
- Recommended: a Windows PC or a Mac, and a phone cooler.

## Setup

Each game is prepared once into a **pack** (its code rewritten for Android, its shaders translated for Vulkan). A
computer does this much faster than the phone.

Install the [Asterwake preview APK](https://github.com/Link-248/asterwake/releases) and use **Add game** to select your own dump: the file picker opens at once. Pick a `.nup` or `.nsp`, or any file inside a dump folder to add that folder. The single-file picker can open a supported .nup in place. Upstream APKs are available from [Banana Native Releases](https://git.eden-emu.dev/moceure/BananaNative/releases).

**PC (Windows) or Mac** ([guide](../docs/guides/pc-mac-packing.md)). Mac: tested. Windows: new and not yet tested on a
real PC — please report how it goes.

1. Download this repository and double-click `scripts\bananative.bat` (Windows) or `scripts/bananative.command`
   (Mac). The first time, it installs its tools (about 400 MB) into a folder you pick.
2. Pick the game (its folder or `.nup` file) and click **Prepare**.
3. Copy the game folder to the phone, and the pack next to it: `<title ID>-work/android-pack`.
4. In the app, tap **Add game** and pick the game folder. It finds the pack. (Or use **Import pack…** with the pack
   folder.)

**Phone only** ([guide](../docs/guides/getting-started.md)): copy the game folder to the phone, tap **Add game**, then
**Prepare**. It runs in the background and can be paused; keep the phone on the charger. The first Prepare takes
about 20–45 minutes (mostly translating shaders). Prepare is incremental: later runs reuse existing shaders and
only rewrite code when its key changes (a few minutes). A computer is recommended for Mario Kart World (`0400C3F00006E000`).

## Problems

- Settings › **Readiness check** says what your phone is missing and fixes most items.
- A game's ⋯ button › **Storage** › **Share log** shares its log.
- Report Asterwake problems in an [issue](https://github.com/Link-248/asterwake/issues/new/choose), including the app version, device, driver and log. More: [Troubleshooting](../docs/guides/troubleshooting.md).

> [!IMPORTANT]
> Download Asterwake and Banana Native APKs from their respective release pages. Nobody from the project will ask you
> for money, keys or game files.

## Guides

[Getting started](../docs/guides/getting-started.md) ·
[PC or Mac](../docs/guides/pc-mac-packing.md) ·
[Storage access](../docs/guides/storage-access.md) ·
[Saves](../docs/guides/saves.md) ·
[Packs and app updates](../docs/guides/packs-and-updates.md) ·
[GPU drivers](../docs/guides/gpu-drivers.md) ·
[Troubleshooting](../docs/guides/troubleshooting.md) ·
[Experimental games](../docs/guides/experimental-games.md)

## More

[Features](../docs/players/features.md) ·
[Performance](../docs/players/performance.md) ·
[How it works](../docs/players/how-it-works.md) ·
[About the project](../docs/players/about.md) ·
[Videos and device reports](../docs/players/videos.md) ·
[History](../docs/players/history.md)

## Contributing

Each game's note says what is known and what is open ([games table](../dm/games/README.md#games)); working on the code:
[docs/agents](../docs/agents/README.md), [android/README.md](../android/README.md). The experimental games need the
most help: see the issues marked
[help wanted](https://git.eden-emu.dev/moceure/BananaNative/issues?state=open&labels=help+wanted).

## Licence and credits

The Android app is **GPL-3.0-or-later** as a whole; nxnative's own files keep their MIT licence. See [android/NOTICE.md](../android/NOTICE.md) and the [credits](../README.md#licence-and-credits).

Use games you own. Please don't ask for games, keys or dumps.
