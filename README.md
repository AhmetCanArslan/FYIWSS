# FYIWSS

**F@ck You, I Want to Screenshot**

Take screenshots of any app, including ones that block it, **without the app being told**. Apps with access to your photos can still notice the new file.

<p align="center"><img src="screenshots/main.png" width="300" alt="FYIWSS with the system screenshot preview"></p>

## How it works

Apps set `FLAG_SECURE` to keep their windows out of screenshots and screen recordings; those windows come out black. The flag is applied when the screen is composed for a capture, so FYIWSS does not remove it. It asks for a capture that includes secure windows:

1. Shizuku starts a small FYIWSS helper with the same rights as `adb shell`. A normal app cannot make this request.
2. The helper sets `captureSecureLayers` on the capture request and sends it to Android's window manager, using hidden system APIs.
3. The window manager, part of the system itself, takes the capture. SurfaceFlinger (which composes the screen) accepts secure layers from it.
4. The image is passed back to the app as a JPEG and saved.

The other app is not modified, and root is not required. It is not told either, because Android only reports screenshots taken with the phone's own screenshot tool.

For **Power + Volume down**, a second helper takes over those buttons, keeps the combination for itself and passes every other press on to Android.

## Usage

Press **Power + Volume down**. The screenshot is saved to `Pictures/Screenshots`.

To get the phone's own screenshot preview, FYIWSS shows the capture full screen for a moment and screenshots that. The app behind is paused for that moment. Turn **Show the system screenshot preview** off to save without it.

Or from shell:

```bash
adb shell am broadcast -n com.arslan.fyiwss/.CaptureReceiver
```

## Requirements

Android 14+ and Shizuku.

## Limitations

- If another app uses the power or volume buttons, turn that off first, then open FYIWSS again.
- DRM-protected video cannot be captured.
- Some phones (for example Xiaomi with HyperOS) block capturing protected screens.

## Links

- [GitHub](https://github.com/AhmetCanArslan/FYIWSS)
- [Buy me a coffee](https://buymeacoffee.com/ahmetcanarslan)

## Disclaimer

FYIWSS is an experimental project made for learning and testing. It comes with no warranty, and you use it at your own risk. You are responsible for following the law and the terms of the apps you use it with; do not capture or share content you have no right to. The developer is not liable for any damage or consequences, to the extent permitted by law. Not affiliated with Google or Shizuku.

## License

GPL-3.0. The launcher icon's Android robot is modified from work created and shared by Google, used under [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/).
