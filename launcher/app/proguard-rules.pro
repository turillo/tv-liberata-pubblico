# Shrink and optimise, but keep class and method names: the size win comes from dropping unused
# AndroidX code, not from renaming, and readable stack traces matter more in a sideloaded app
# where crash reports arrive as screenshots.
-dontobfuscate

# 1.3.0: Wg drives wireguard-go through GoBackend's private natives (by reflection): keep them and their names.
-keep class com.wireguard.android.backend.GoBackend {
    private static native <methods>;
}
