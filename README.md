# BT Volume Tuner

BT Volume Tuner is an Android app for reducing the volume of Bluetooth headphones below the phone's normal minimum. It applies an additional digital attenuation layer, so the Android media-volume slider can remain at a useful level while the headphone output becomes quieter.

## How it works

The app monitors Bluetooth audio routes and keeps a per-device attenuation profile. A connected Bluetooth device can use a target such as `-20 dB`, while the app automatically bypasses the extra attenuation when Bluetooth-only mode is enabled and the route returns to the phone speaker. The quick settings tile and foreground notification expose the most common controls without opening the app.

The audio layer selects the best available Android effect at runtime.

- **DynamicsProcessing** is preferred on Android 9 (API 28) and later. It applies gain to all input channels and supports attenuation down to `-60 dB`.
- **Equalizer fallback** is used when DynamicsProcessing is unavailable. It writes one flat level to every equalizer band and conservatively supports down to `-15 dB`.
- **Unavailable** leaves output at `0 dB` and reports the engine state in the UI.

Gain changes use a short linear-in-gain ramp to reduce audible clicks. The core module contains the platform-independent dB math, perceptual volume curve, presets, Bluetooth profile controller, and codec. The app module contains Android audio effects, route monitoring, the foreground service, notification, quick settings tile, and Material 3 UI.

## Build and install

### Android Studio

1. Open the repository directory in Android Studio.
2. Allow Android Studio to sync the Gradle project and install the requested Android SDK components for compile SDK 34.
3. Select the `app` run configuration and an attached Android 8.0 or later device or emulator.
4. Build with **Build > Make Project**, then run with **Run > Run 'app'**.
5. For a standalone APK, select **Build > Build Bundle(s) / APK(s) > Build APK(s)**. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The project uses JDK 17 and Gradle 8.7. The Gradle wrapper is the preferred local entry point once the wrapper launcher is available.

### GitHub Actions

Push a branch or open a pull request to run **Android CI**. The workflow installs JDK 17, configures Gradle, runs the core tests and Android-project verification, then executes `./gradlew check assembleDebug`. Download the `app-debug.apk` artifact from the completed workflow run and install it on an Android 8.0 or later device.

To install a locally built APK with Android Debug Bridge, enable USB debugging, connect the device, and run:

```text
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Local tests and simulator

The deterministic core test command compiles the dependency-free Java 17 core sources and runs `CoreTestSuite`.

```text
python scripts/run_core_tests.py
python scripts/verify_android_project.py --stage full
```

The simulator exercises the Bluetooth connect path, a `-20 dB` night-listening attenuation, speaker auto-bypass, and an effective-loudness table. It is non-interactive and produces the same report on every run. After compiling the core sources, invoke it with:

```text
java -cp <compiled-core-classes> com.btvolumetuner.core.CliSimulator --demo
```

`run_core_tests.py` also runs `CliSimulatorTests` through `CoreTestSuite`.

## Android setup for Bluetooth headphones

### Disable Absolute Volume

Android's absolute-volume feature can make the phone and headphones behave like one linked volume control. To expose separate controls:

1. Open **Settings > About phone**.
2. Tap **Build number** seven times. If it is not shown directly, open **Software information** first.
3. Return to **Settings** and open **System > Developer options**. Device manufacturers may place Developer options under another system section.
4. Turn on **Disable absolute volume**.
5. Turn Bluetooth off and on, or disconnect and reconnect the headphones.
6. Set the phone media volume and the headphone volume low, then adjust them separately.

### Battery optimization

Battery management can stop the background service after the screen turns off. Exempt the app from optimization:

1. Open **Settings > Apps > BT Volume Tuner > Battery**.
2. Choose **Unrestricted** or **Don't optimize**, depending on the Android version.
3. If the option is in a central list, open **Settings > Battery > Battery optimization**.
4. Switch the list to **All apps**.
5. Select **BT Volume Tuner** and choose **Don't optimize**.
6. Reconnect the headphones and test the volume after the screen turns off.

Menu names vary by manufacturer. The in-app Bluetooth tips dialog opens the relevant Developer options and battery settings when the device exposes those system intents.

## Project layout

- `app/` contains Android UI, services, notifications, the quick settings tile, Bluetooth route monitoring, persistence, and audio-engine adapters.
- `core/` contains deterministic Java-only audio math, controller logic, profile persistence format, presets, and tests.
- `scripts/` contains local verification entry points.
- `.github/workflows/android-ci.yml` builds and publishes the debug APK in GitHub Actions.
