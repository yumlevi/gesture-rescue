# Gesture Rescue

Gesture Rescue is a small Android AccessibilityService that provides fallback gesture navigation when the system gesture handler is unreliable.

It installs transparent touch zones that map simple swipes to Android global actions:

- left or right edge inward swipe: Back
- bottom swipe up: Home
- bottom swipe up and hold: Recents
- lower-right corner: reserved for system window resizing

The app does not use network access, does not collect data, and does not require root.

## Install

Install the prebuilt APK from:

```text
releases/gesture-rescue.apk
```

Then enable the service on the phone:

```text
Settings > Accessibility > Gesture Rescue
```

Android requires this permission because the app performs system Back, Home, and Recents actions.

## Build

Requirements:

- Android SDK with build-tools and a platform installed
- JDK 17 or newer
- PowerShell

Build:

```powershell
.\tools\build.ps1
```

The script discovers the SDK from `ANDROID_HOME`, `ANDROID_SDK_ROOT`, or the default Android Studio SDK location. You can also pass the SDK explicitly:

```powershell
.\tools\build.ps1 -Sdk "C:\path\to\Android\Sdk"
```

Output:

```text
build/gesture-rescue.apk
```

## Notes

This is a workaround for broken gesture navigation. It does not replace the system launcher, Quickstep, or OEM taskbar integrations.
