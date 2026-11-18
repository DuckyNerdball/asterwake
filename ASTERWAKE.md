# Asterwake

Asterwake is an Android player fork of [Banana Native v0.3.43](https://git.eden-emu.dev/moceure/BananaNative). This build includes the Ocarina of Time profile. Its tuned hardware target is the Snapdragon 8 Gen 2 AYN Thor with Adreno 740. It installs alongside upstream as `dev.asterwake.android` and keeps its own saves and caches.

## First launch

Install the signed APK, select **Add game**, and pick your own Ocarina of Time dump. Android’s single-file picker can read a supported .nup in place. For the tested game update v131072, the app creates its working files, rewrites the game code, and prepares selected shaders on the device. Keep the app installed to retain the results. The preparation screen shows progress and supports pause and resume.

On the tested Thor, the player selects the included Turnip driver and uses a native 30 FPS cap with SGSR1 upscaling. The field preset renders at 960 × 540 for 1280 × 720 output. The app can keep the second screen quiet during play. The launcher’s game settings still allow manual driver and display choices.

The initial library selection names 4,939 shader keys. The renderer has 4,293 starter pipeline recipes and 47 optimized shader transformations. It verifies the original and resulting module digests before applying an edit. New shaders and pipeline combinations can still appear as play progresses. The driver compiles its own cache for this device. Scene streaming and expensive draws can still cause slow frames.

The Thor profile prewarms known pipelines in the background. If the game needs a pipeline before it is ready, the default waits so that terrain, characters and hit effects are drawn. A first visit can pause while the driver compiles an unfamiliar effect. An explicit change to the game's Background pipelines setting takes precedence.

## Build

Use the upstream launcher’s [Android build prerequisites](android/README.md). Build the native preparation stage with `android/ondevice/build.sh /path/to/work all`. The stage contains Python for Android, the shader translator, validator, and packer. The release build checks that the translator matches the source tree.

Set `NX_PACK_STAGE` to the stage directory and `NX_THOR_DRIVER` to the [tested Turnip release zip](https://github.com/The412Banner/Banners-Turnip/releases/tag/v27.0.0-20261117-r3). Gradle checks the driver’s SHA-256 before packaging it. The zip is The412Banner’s build of Mesa Turnip at Mesa commit `01638af`. See the [Mesa licensing information](https://docs.mesa3d.org/license.html).

Set `NX_SIGN_STORE`, `NX_SIGN_ALIAS`, and `NX_SIGN_PASS` in the build environment. Keep the release keystore and password outside the repository and maintain a protected backup. Official builds verify that the signing certificate matches the first published APK. Its public SHA-256 fingerprint is `86c2e8eda842acc227dd09b954921f5f6fdd52f66935470636e8d0b2d280f6b0`. Keep the package ID and signer across releases so Android can update the app in place.

```sh
cd android/app
./gradlew -PnxGames=0400486024DEC000 -PnxLive=true -PnxLsfg=false \
  -PnxVersion=0.3.43-aw4 -PnxVersionCode=4 apk
```

The APK appears in `android/app/out`. Increment the Android version code for each update. Asterwake does not offer upstream APKs as player updates.

## Maintain the fork

The upstream base is `af1ed5967cfdca16b6908bb738503c6d8b0d101f`. Keep the private repository as `origin` and add the original project as `upstream`. Integrate upstream updates on a separate branch and check the Android build, shader translator compatibility, cold import, and gameplay before updating the player branch. The bundled pipeline recipes describe observed draw states. Keep game dumps, saved games, translated shader libraries, device driver caches, and signing keys outside Git.
