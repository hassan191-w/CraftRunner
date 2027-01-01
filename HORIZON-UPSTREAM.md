# Horizon Android engine source

CraftRunner's `rust` tab now stages the Android port from:

- Repository: https://github.com/Con-Artist-1/horizon-android
- Pinned commit: `9d4c666b2e1ec7a49f7c3f773dc8c38f4cdcb73d`
- Engine game version stated by that source: **Minecraft Java Edition 26.4.1**
- Android host: NativeActivity with `libhorizon.so`, `libhorizonjava.so`, and `libhorizonjavac.so`

This replaces the earlier GameActivity-based port pinned to Horizon 26.3. The pinned Android port includes the native launcher, touch controls, Java runtime helper, and its own resource preparation flow. The build script stages the ARM64 libraries and the `horizon.zip` / `jre-25.zip` assets into CraftRunner before Gradle packages the APK.

The upstream Android port documents Android 10+ and Vulkan-capable hardware. CraftRunner keeps its own minimum Android version for the rest of the launcher; the Horizon screen blocks launch below Android 10. GPU compatibility still requires testing on each device.

This is an unofficial community integration, not an official Mojang/Microsoft product. See `HORIZON-LICENSE`, `HORIZON-MIT-LICENSE`, and `HORIZON-THIRD-PARTY-NOTICES.md` for source licensing and notices.
