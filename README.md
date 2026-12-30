# FYIWSS

Android app (`com.arslan.fyiwss`) that captures any screen, including `FLAG_SECURE` ones, **without the phone's screenshot**.

Apps learn about a screenshot only from the phone's own screenshot (SystemUI): `Activity.ScreenCaptureCallback` (Android 14+) and a new image in `Pictures/Screenshots`. FYIWSS does not use the phone's screenshot, so the callback never fires. It does save to `Pictures/Screenshots`, so an app with photo access that watches that folder can notice. It captures through a shell helper (`ScreenCaptureService`, `IWindowManager.captureDisplay` / `screenCapture`) and saves to `Pictures/Screenshots/FYI_*.png`.

## Triggers

- **adb**: `adb shell am broadcast -n com.arslan.fyiwss/.CaptureReceiver` (the receiver requires `DUMP`, which only the shell holds)
- **Power + Volume down** (on/off switch in the app). FYIWSS replaces the phone's own screenshot here.

A small helper (`ScreenshotButtonService`) in Shizuku holds the power and volume buttons with `EVIOCGRAB`. It swallows the combination and hands every other press back to Android. There is no accessibility service, foreground service or notification; the helper sleeps in the kernel until a button is pressed. If it stops for any reason, the kernel gives the buttons back to Android.

Screenshots started any other way (quick settings, gestures, assistant, other apps) still go through the phone's own screenshot, and apps are told about those.

## Requirements

Android 14+ for protected screens, plus Shizuku (started with its own Wireless debugging or root).

## Build

```bash
./gradlew assembleRelease
```

## License

The launcher icon's Android robot is modified from work created and shared by Google, used under [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).

GPL-3.0. Keep `LICENSE` and publish your source if you distribute the app.
