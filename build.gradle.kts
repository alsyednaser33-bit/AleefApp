// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
}

/** Enable host mic passthrough on the connected emulator (Extended controls equivalent). Run after boot if mic is still off. */
tasks.register<Exec>("enableEmulatorHostMic") {
    group = "emulator"
    description = "Runs: adb emu avd hostmicon (requires one emulator + adb in ANDROID_HOME or default SDK path)"
    val sdkRoot =
        System.getenv("ANDROID_HOME")
            ?: System.getenv("ANDROID_SDK_ROOT")
            ?: "${System.getProperty("user.home")}/Library/Android/sdk"
    commandLine("$sdkRoot/platform-tools/adb", "emu", "avd", "hostmicon")
    isIgnoreExitValue = true
}