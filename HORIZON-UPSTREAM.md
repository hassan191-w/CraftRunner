# Horizon Android engines

CraftRunner packages two separately compiled Horizon Android engines:

| Minecraft Java version | Upstream repository | Pinned source commit | Android library |
|---|---|---|---|
| 26.4.1 | https://github.com/Con-Artist-1/horizon-android | `9d4c666b2e1ec7a49f7c3f773dc8c38f4cdcb73d` | `libhorizon264.so` |
| 26.3 | https://github.com/MocLG/horizon-android | `a7e7101547ba5aa778ce791e3ac004584bc7759e` | `libhorizon263.so` |

Each engine has its own NativeActivity entry point, preparation bundle, Minecraft files directory, Horizon data directory and game/save directory. The Java 25 helper runtime is shared.

## Downloads and accounts

`RustGameDownloader.kt` is CraftRunner's independent Kotlin implementation. It reads Mojang's official version manifest, accepts only the pinned metadata for these two versions, downloads the client, server, libraries and assets, verifies SHA-1 values, resumes partial files and stores each version separately. It does not copy Starling's downloader or account code.

A Microsoft account that owns Minecraft: Java Edition is required for a new official game-file download. Once the files are present, a local/offline CraftRunner account can open the corresponding Horizon engine. This build launches Horizon in offline single-player mode; it does not pass a Microsoft multiplayer session into the native engine.

## Android requirements

The upstream Android ports document Android 10+ and Vulkan-capable hardware. CraftRunner retains its own minimum Android version for the rest of the launcher; the Rust screen checks Android 10+, ARM64 and Vulkan 1.1 before opening an engine. GPU compatibility still requires testing on each device.

This is an unofficial community integration, not an official Mojang/Microsoft product. See `HORIZON-LICENSE`, `HORIZON-MIT-LICENSE`, and `HORIZON-THIRD-PARTY-NOTICES.md` for source licensing and notices. The build scripts record the source pins and the small Android-specific staging changes used to produce each library.
