# Asterwake

An experimental fork of [Banana Native](https://git.eden-emu.dev/moceure/BananaNative) that runs Switch 2 games, and
since Preview 9 some Switch 1 games, from your own dumps on Android. It works on gameplay performance, frame pacing and
visual accuracy, and is developed and tested on the AYN Thor (Snapdragon 8 Gen 2, Adreno 740, 16 GB) with The Legend of
Zelda: Ocarina of Time and Kirby Air Riders.

**[Download Preview 9](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131)** (0.3.51-aw131, pre-release) ·
[Install and build](../ASTERWAKE.md) · [All releases](https://github.com/Link-248/asterwake/releases)

> [!NOTE]
> Unofficial and experimental. Not affiliated with Nintendo, Banana Native, nxnative or Eden. No game dumps, firmware,
> keys or complete translated shader libraries are included: use your own dump, made from your own console. Most of
> the code was written with an AI coding assistant (Claude) and tested by hand. [More](../docs/players/about.md).

## Where it stands

- **Newest release: [Preview 9](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131)**, 0.3.51-aw131,
  27 November 2026. Every Asterwake release so far is a pre-release.
- **Updates are manual.** Install each new APK from the [release page](https://github.com/Link-248/asterwake/releases)
  over the one you have; don't uninstall first. The app's **Check for updates** is still Banana Native's and does not
  see Asterwake releases. Android refuses an older version over a newer one.
- **Installs next to Banana Native.** The package is `dev.asterwake.android`, with its own games, saves and caches.
- **Ocarina of Time** plays with full foliage at about 22–25 fps in Castle Town; the goal is a steady 30. The long
  frames come from the game's own main-thread CPU work.
- **Next:** the work after Preview 9 is listed under [In development](#in-development).

## Games on the Thor

Preview 9 on the AYN Thor with the bundled Turnip driver (27.0.0-20261117-r3). Switch 1 results are short play
tests, not full playthroughs.

| Game | Profile | Status on the Thor |
|---|---|---|
| The Legend of Zelda: Ocarina of Time (`0400486024DEC000`) | Bundled | Plays with full foliage; about 22–25 fps in Castle Town against a goal of 30 ([notes](../dm/games/0400486024DEC000/README.md)) |
| Kirby Air Riders (`040077201BE50000`) | Bundled, experimental | Boot, menus, a race and back at 30 fps with the correct picture and no missing shaders; Preview 9 fixed the race slowdown, the track lighting and the pale menu video ([notes](../dm/games/040077201BE50000/README.md)) |
| DRAGON BALL: Sparking! ZERO (`010035F022078000`) | Switch 1, generated | Prepares on the phone; menus at 30 fps, main menu 59, battles 55–60 with characters, lighting and ground drawn. Qualcomm's own driver is not tested |
| STAR WARS: The Force Unleashed (`0100153014544000`) | Switch 1, generated | Opening crawl and about six minutes of Kashyyyk at 60 fps |
| Metroid Dread (`010093801237C000`) | Switch 1, generated | Title screen at 51 fps, paced by the host; nothing further tested |

The APK also carries Banana Native's game profiles: see [Banana Native's games](#games) and the full
[games table](../dm/games/README.md#games). Other games may start with a generated profile, untested.

## What Asterwake adds

Asterwake keeps Banana Native's runtime and adds what a Snapdragon handheld like the Thor needs to play well:

- **Thor integration.** A tested Turnip driver is bundled and chosen for Ocarina of Time and Kirby Air Riders on the
  Thor; you can pick another. Built-in controller labels, and **Quiet lower screen** keeps the second screen dark
  while you play.
- **Prepare before play.** Gameplay waits while known graphics pipelines are prepared, with a progress screen when it
  takes more than a moment. They come from bundled recipes (4,335 for Ocarina of Time, 3,805 for Kirby Air Riders)
  and the recipes your phone learns. Compatible driver caches are reused on later launches.
- **Shaders while playing.** The shaders a game asks for and lacks are translated while you play and published in
  small groups, compute shaders first. A game with a curated profile can start once its code is prepared; a Switch 1
  game needs its shader scan first.
- **Switch 1 games.** **Add game** accepts Switch 1 titles. A game without a curated profile gets a generated one,
  then the same Prepare.
- **Faster Prepare on the phone.** The code rewrite scans on up to four cores, the game's own Oodle decoder reads
  compressed Unreal archives, and the Prepare card shows the step, the elapsed time and, once the rate is steady, the
  time left. Prepare can be paused and resumed.
- **Encrypted NSP import.** Import your own console's `prod.keys` once, then decrypt a base-game NSP into a `.nup` on
  the phone. NCA3 base games and ordinary DLC; an update still has to be a complete plaintext copy
  ([details](../ASTERWAKE.md#import-an-encrypted-switch-nsp)).
- **Frame rate caps for games that pick their own rate** (experimental): 20, 30, 40, 45 or 60 fps, and 90 or 120 on
  screens that have them. A game whose logic counts frames then runs slower or faster.
- **Graphics fixes measured on the Thor.** Fewer vertex-shader memory lookups in Ocarina of Time, and texture-pool,
  buffer-texture and texel-buffer fixes shared by every game, and a render-target fix for Switch 1 games
  ([measured progress](#measured-progress)).
- **Launcher.** Controller focus and scrolling fixes; Stop always returns to Asterwake's Home, also for a game started
  from a frontend; quiet logs by default with a Settings › **Debug logs** switch; game icons looked up by title ID
  for games that have none (only the title ID is sent).

## In development

Being worked on after Preview 9; not in a release yet. The next preview's notes will say what was tested.

- **Pokémon Legends: Z-A** (`0100F43008C44000`, 1.0.0): a 60 fps mode, at full speed while the game holds 60 fps
  and slower when it falls short. Off by default; checks on the Thor are still open.
- **Transform feedback:** a subset of it on Vulkan, which games such as Z-A use to animate character geometry.
- **Prepare:** hardware AES when decrypting Unreal archives on the phone, and clearer logs when Android interrupts a
  Prepare.
- **Renderer:** texture-copy, texture-streaming and line and quad draw fixes, all off by default while they are
  measured.

## Releases

Each release's notes list its changes, what was measured and its known issues.

- **[Preview 9](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw131)** (0.3.51-aw131): Switch 1 games,
  Kirby Air Riders fixes, faster Prepare on the phone, encrypted NSP import, shaders while playing and frame rate caps
  for games that pick their own rate.
- **[Preview 8](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw82)** (0.3.51-aw82): Kirby Air Riders
  menu lighting, texture-pool handling and quiet logs.
- **[Preview 7](https://github.com/Link-248/asterwake/releases/tag/v0.3.51-aw52)** (0.3.51-aw52): Prepare before
  play, Ocarina vertex-shader work, Thor integration and Banana Native v0.3.51.
- Earlier previews (5 and 6, on Banana Native v0.3.43 and v0.3.44) are on the
  [release page](https://github.com/Link-248/asterwake/releases).

## Measured progress

Measurements on the Thor with Turnip 27.0.0-20261117-r3. The shader comparisons isolate single changes in development
builds whose optimizations are kept in aw52 and later. They are **not a stock Banana Native versus Asterwake
benchmark**, and the gains should not be added together.

| Comparison | Before | After | Scope |
|---|---:|---:|---|
| Ocarina shader edits disabled → enabled | 7.7 native FPS / 126.8 ms GPU | 19.4 native FPS / 49.3 ms GPU | Same aw40 build, stationary Castle Town market, 960 × 540, 12 seconds per state |
| Vertex-shader rewrite, paired libraries | 49.3 ms GPU | 39.6 ms GPU | About 20% less GPU time at the same market spawn; tested on aw43, kept since aw44 |
| Bundled Ocarina pipeline recipes | 3,456 | 4,335 | 879 more recipes than the original and v0.3.51 upstream bases; coverage, not an FPS measurement |

Castle Town walks with a warm cache, full model and foliage distance, SGSR1 and frame generation off:

| Build | Native FPS | p95 frame | Worst frame |
|---|---:|---:|---:|
| aw52 (Preview 7), 112 frames | 18.36 | 74.62 ms | 101.42 ms |
| Preview 9 tree, after the Switch 1 work | 22.36 | 48.3 ms | 57.8 ms, none over 66 ms |

These short captures are regression baselines, not a claim of a steady 30 fps. A warm launch of the Preview 7 APK
checked 4,568 locally learned recipes in 4.2 seconds; a first Prepare takes much longer. Banana Native and
[nxnative](https://github.com/seedds/nxnative) provide the runtime, the shader translation and much of the preparation
machinery; the Asterwake changes and their measurements are documented in the game notes.

## Install

**You need** an Android 13+ phone or handheld (64-bit ARM, Vulkan 1.3; a Snapdragon (Adreno) GPU for custom drivers
such as the bundled Turnip), and your own dump of the game.
Most games want 12 GB of RAM or more, Mario Kart World (`0400C3F00006E000`) a 16 GB device. Asterwake is tested on a
16 GB AYN Thor; Banana Native's own results come from other phones, such as a Snapdragon 8 Elite Gen 5 and an AYN Odin 3. A Windows PC or a Mac and a cooler
help.

A dump can be a folder (the console layout, or `base/` and `updates/<version>/` with `exefs/` and `romfs/`, plus
`dlc/`), a `.nup` file of one, or a plaintext NSP. With your own `prod.keys` the app can also
[import an encrypted NSP](../ASTERWAKE.md#import-an-encrypted-switch-nsp).

1. Install the [Asterwake APK](https://github.com/Link-248/asterwake/releases).
2. Tap **Add game**: the file picker opens at once. Pick a `.nup` or `.nsp`, which opens in place, or any file inside a
   dump folder to add that folder. For a folder the app needs All files access: it asks, or offers to copy the folder.
3. Tap **Prepare**. Each game is prepared once into a **pack**: its code rewritten for Android and its shaders
   translated for Vulkan. It runs in the background and can be paused; keep the phone on the charger. The code step
   takes minutes; the shaders take longer, and with **Shaders while playing** a game can start before they are done.
   Later Prepares reuse what is already there.

**On a PC or a Mac** ([guide](../docs/guides/pc-mac-packing.md)), which is much faster and recommended for Mario Kart
World: download this repository and double-click `scripts\bananative.bat` (Windows) or `scripts/bananative.command`
(Mac). The first time, it installs its tools (about 400 MB) into a folder you pick. Pick the game and click
**Prepare**, then copy the game folder to the phone with the pack next to it (`<title ID>-work/android-pack`) and add
the game. The game page's **Storage › Import pack…** takes a pack on its own. Mac is tested; Windows is not yet
tested on a real PC, so please report how it goes.

The guides below come from Banana Native: where they point to Banana Native's APK or releases, use Asterwake's.

## Problems

- Settings › Help › **Readiness check** says what your phone is missing, with shortcuts to the driver, file access and app settings.
- For a log worth sending, turn on Settings › **Debug logs**, play until the problem happens, then use the game's ⋯
  button › **Storage** › **Share log**.
- Report Asterwake problems in an [issue](https://github.com/Link-248/asterwake/issues/new/choose) with the app
  version, device, driver and log. More: [Troubleshooting](../docs/guides/troubleshooting.md).

> [!IMPORTANT]
> Download Asterwake only from its [release page](https://github.com/Link-248/asterwake/releases), and Banana Native
> from [its own](https://git.eden-emu.dev/moceure/BananaNative/releases). Nobody from either project will ask you for
> money, keys or game files.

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

<p align="center"><img src="../android/images/logo.svg" alt="Banana Native logo" width="128"></p>

## About Banana Native

Banana Native runs Switch 2 games from your own dumps on Android phones. Like Wine, it emulates no hardware: the
game's own ARM64 code runs on the phone's CPU, Banana Native supplies the system services it calls and translates its
graphics to Vulkan. It is an Android port of [nxnative](https://github.com/seedds/nxnative) by seedds.

## Games

Banana Native's own results on phones, as upstream reports them. Asterwake's results on the Thor are in
[Games on the Thor](#games-on-the-thor).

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

The app tells you if your dump is another version. Ocarina of Time: only version 2.0 is tested. Games with a
recommendation for your phone show it at the top of their ⋯ page: one tap applies it. Game language follows the phone
(Polish and Thai too, where the game has them) or can be set per game.
[Experimental games](../docs/guides/experimental-games.md) has their known problems and how to help.

## Contributing

Each game's note says what is known and what is open ([games table](../dm/games/README.md#games)); working on the code:
[docs/agents](../docs/agents/README.md), [android/README.md](../android/README.md), and [ASTERWAKE.md](../ASTERWAKE.md) for
building and maintaining the fork. Report problems and send pull requests on
[Asterwake's issues](https://github.com/Link-248/asterwake/issues); problems that also happen in Banana Native belong
on [its tracker](https://git.eden-emu.dev/moceure/BananaNative/issues).

## Contributors

Thank you to everyone whose pull requests are part of Banana Native:

<!-- contributors:start -->
[1982tito](https://git.eden-emu.dev/1982tito), [aidankinzett](https://git.eden-emu.dev/aidankinzett), [Amost-](https://github.com/Amost-), [blasteryui](https://git.eden-emu.dev/blasteryui), [casual-goon](https://git.eden-emu.dev/casual-goon), [Cer0-D](https://github.com/Cer0-D), [cr1stian](https://git.eden-emu.dev/cr1stian), [dopper](https://git.eden-emu.dev/dopper), [drew2388](https://git.eden-emu.dev/drew2388), [endSly](https://git.eden-emu.dev/endSly), [FrenklinFish](https://git.eden-emu.dev/FrenklinFish), [huahuahuahuahuahuahuahua](https://github.com/huahuahuahuahuahuahuahua), [iH8Ecchi](https://git.eden-emu.dev/iH8Ecchi), [inazuma2k8](https://git.eden-emu.dev/inazuma2k8), [ishtiaq156](https://github.com/ishtiaq156), [ligne12](https://github.com/ligne12), [loganrennick](https://git.eden-emu.dev/loganrennick), [lsmsmx](https://github.com/lsmsmx), [miol7s.h](https://git.eden-emu.dev/miol7s.h), [mleo2003](https://github.com/mleo2003), [MOHAMM3DX](https://git.eden-emu.dev/MOHAMM3DX), [nebadasSwifty](https://git.eden-emu.dev/nebadasSwifty), [nevercholt](https://git.eden-emu.dev/nevercholt), [Omnicrash](https://git.eden-emu.dev/Omnicrash), [P1R4N351](https://git.eden-emu.dev/P1R4N351), [parsifal295](https://github.com/parsifal295), [pyrodonkey](https://git.eden-emu.dev/pyrodonkey), [racerx](https://git.eden-emu.dev/racerx), [Raphix91](https://github.com/Raphix91), [sabogalc](https://git.eden-emu.dev/sabogalc), [ts-miller](https://git.eden-emu.dev/ts-miller), [v0lumehi](https://github.com/v0lumehi), [vscunha](https://git.eden-emu.dev/vscunha), [Wick3dPhant0m](https://git.eden-emu.dev/Wick3dPhant0m), [wraphs](https://git.eden-emu.dev/wraphs)
<!-- contributors:end -->

## Licence and credits

The Android app is **GPL-3.0-or-later** as a whole ([android/NOTICE.md](../android/NOTICE.md)), because it includes frame
generation ported from [Eden](https://git.eden-emu.dev/eden-emu/eden) / [lsfg-vk](https://github.com/PancakeTAS/lsfg-vk)
and task and mesh shader lowering from [switch2mac](https://github.com/azmasm/switch2mac) /
[Eglantine](https://github.com/djihads80/eglantine). Each release's source is tagged with its version (for example
`v0.3.51-aw131`). nxnative's own files keep their MIT licence ([LICENSE](../LICENSE)); third-party code keeps its own
([dm/third_party](../dm/third_party/README.md)), and the shader translator built from it is GPL-3.0-or-later
([dm/third_party/ryujinx](../dm/third_party/ryujinx/README.md)). A few shader translator fixes are adapted from
[nx2android](https://github.com/shirai91/nx2android) (MIT), credited in [android/NOTICE.md](../android/NOTICE.md). The
bundled driver is [The412Banner's Turnip build](https://github.com/The412Banner/Banners-Turnip/releases/tag/v27.0.0-20261117-r3).

Built on **[Banana Native](https://git.eden-emu.dev/moceure/BananaNative)** and its contributors, and
**[nxnative](https://github.com/seedds/nxnative)** by seedds (MIT) and everything it credits in its
[acknowledgements](../docs/nxnative.md#acknowledgements), among them [d2r-mobile](https://github.com/jhaizhou-ops/d2r-mobile)
and [Ryujinx](https://github.com/Ryujinx/Ryujinx)'s shader translator. Mario Kart World (`0400C3F00006E000`) findings
from [kartnative](https://github.com/pahorema/kartnative) (pahorema) and switch2mac (azmasm). Thanks to all of them and
to everyone who reported issues or sent pull requests.

Only use games you own. Don't ask for games, keys or dumps.
