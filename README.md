# HyperScan 0.1.11

**A fast alternative to the stock HyperOS QR reader, made for `FIDO:/` passkey QR handoff.**
HyperScan adds its own rootless Quick Settings tile on Android 11+ and scans entirely on-device.
A supported passkey QR opens a compatible installed authentication app only after you tap the button; HyperScan does not authenticate by itself. It does not replace Xiaomi's system tile. Actual cross-device authentication on the Xiaomi 17T Pro is not yet verified.

The camera opens directly into HyperScan. The scan view has one prominent
light control and a larger viewfinder. A rounded bottom sheet groups language
and the Quick Settings tile, and explains the optional Google scanner before
it opens. The language picker uses the same sheet. The result panel distinguishes web
links, plain text and passkeys. Plain text can be opened in full and explicitly
copied; passkey payloads are not shown or copied. System default, Japanese and
English are under Scanner options → Language.

## Optional Google Code Scanner preview
The Google flavor keeps Google Code Scanner under **Scanner options → Google
Scanner · comparison**. The Play services UI may show its notice each time;
the documented API does not provide a suppression or UI-language override.
The normal scan never uses this Google UI. No private Activity is launched.
Raw text from the documented result API goes through the existing link/passkey
confirmation screen. There is no automatic launch or payload logging. A decoded
FIDO URI still needs a compatible installed handler; the public scanner API
does not implement the Pixel system passkey flow for HyperScan.
The Google build is an independent app ID (`jp.poteto.hyperscan.googlepreview2`),
so it can coexist with an earlier preview. The offline build excludes Google
dependencies and the comparison menu item.

To compare in the same lighting, use the same printed QR at a fixed distance.
Measure tap-to-result time on the same phone, then separately after the Google
module is downloaded. Use an ordinary URL for speed runs. Keep the contents
of any real passkey QR private.

Official API: https://developers.google.com/ml-kit/vision/barcode-scanning/code-scanner

## Lightweight release

- Offline design APK (0.1.10): **83,489 bytes** (81.5 KiB), down from 292,385 bytes
  (285.5 KiB) for version 0.1.9 with the same layout. This is APK size,
  not installed storage or a speed measurement.
- Uses ZXing's dedicated QR reader instead of its multi-format dispatcher,
  and R8 removes unreachable code. Inverted retries, frame cadence, gray
  sampling, and low-light/perspective recovery remain in place.
- Compared with the 0.1.9 reader on **1,080 synthetic frames** at 640×480
  and 1280×720: identical decoded text or miss on every frame. Includes
  inverted, dark, angled, dense, and no-code scenes. See
  [the recorded check](tests/qr-only-equivalence.txt). Device startup and
  passkey completion still need an Android phone test.

For the optional standalone offline build script, add official R8 8.10.24
(`R8_JAR`, defaults to `$SDK/r8.jar`) to the SDK and your own signing inputs.
The APK does not include signing secrets, build tools, or the Java tests.

## Earlier camera and sampling changes
- Read the newest available frame, with a 30 ms minimum decode interval instead of 95 ms. These are scheduling limits, not measured camera frame rates or latency.
- Decode the central crop first. If that fails, try the full frame immediately on the first attempt and then every third attempt. The full-frame recovery pass handles inverted QR codes and expands finder search. Copies contiguous Y buffers in one bulk read; respects row and pixel padding.
- No camera resolution or hardware autofocus behavior changed here. On the first successful scan of each camera session, `adb logcat -s HyperScanPerf` exposes the time from camera request to the first processed frame and from that frame to the result. No QR contents are logged. For comparable runs, point the phone at an already-visible printed QR before opening from the tile, then repeat in identical light and distance. Try centered, near-edge, inverted and a denser QR. The timer includes any time spent aiming after launch.

## Build and tests
Open this directory in Android Studio, install Android SDK 36, use JDK 17+ and Gradle 8.11.1, then run `gradle :app:assembleDesignDebug` for the independent offline preview, `gradle :app:assembleOfflineDebug` for the standard offline app or `gradle :app:assembleGoogleDebug` for the comparison flavor. The supplied Design APK has a separate app ID (`jp.poteto.hyperscan.designpreview`), so previous versions can remain installed. Dependency: ZXing core 3.5.4 using Maven Central. A debug-signed APK made locally cannot update an existing install signed by the original preview key; keep the key private.

With Bash, a JDK and a ZXing core jar:
```sh
SRC=app/src/main/java/jp/poteto/hyperscan
javac -d host-build -cp /path/to/core-3.5.4.jar \
  "$SRC"/{FramePolicy,ScanRoutes,QrDecode,QuickCrop,WideThreshold,Rectify,QrRecovery,StartupTrace}.java \
  tests/{FrameSmoke,FastSmoke,Smoke,StartupSmoke}.java
java -cp host-build jp.poteto.hyperscan.FrameSmoke
java -cp host-build:/path/to/core-3.5.4.jar jp.poteto.hyperscan.Smoke
java -cp host-build:/path/to/core-3.5.4.jar jp.poteto.hyperscan.FastSmoke
java -cp host-build jp.poteto.hyperscan.StartupSmoke
```
To run only the frame tests, compile FramePolicy.java and FrameSmoke.java without external dependencies.

Verified: signed offline Android APK, 35 host smoke checks, and synthetic decoder equivalence. Xiaomi camera behavior, actual scan latency, and language UI on hardware remain untested.

## Privacy and native island
The offline and design flavors declare no Internet or notification permissions. No flavor adds a background scanner, QR history, or overlay. Web URLs and FIDO requests are only handed off after a user tap; private QR payloads never appear in diagnostic logs. No ROM changes. Xiaomi's native HyperIsland uses the official Focus Notification path, with scenario approval/permission from Xiaomi. Not included in this preview. Android Live Updates should not be used as a persistent app shortcut; use the existing Quick Settings tile.

## 0.1.2 performance preview
- Half-resolution full-frame QR pass (2×2 average, local threshold), then the existing full-resolution center / every-third-frame wide + inverted fallback.
- Remove the 30 ms callback gate. The decoder pulls the latest image; no queue of decoded frames is accumulated.
- Camera configuration and focus settings are unchanged. HyperScanPerf logs resume/camera-to-first-analysis and first-analysis-to-result, with no QR data.
- JVM fixtures at 1280×720 are not camera tests. Send only timing lines if reporting a slow scan; do not send passkey QRs.
- This preview is signed with a new certificate. Android will require removal of differently signed previews before installation.
- Signed build: use Android Build Tools 36, platform 36, ZXing core 3.5.4, JDK 21. Set SDK to a directory with android-16/, android-36/, zxing.jar, and set KEYSTORE and KEY_PASS_FILE to your own signing files; run ./build-apk.sh. No private key included.
- Benchmark after the build:
  ```sh
  java com.sun.tools.javac.Main -source 17 -target 17 -cp ../out/classes:../sdk/zxing.jar -d ../out/classes-test tests/DecodeBench.java tests/baseline/OldQrDecode.java
  java -Xmx384m -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.DecodeBench
  ```

## 0.1.3 low-light preview
No automatic flashlight. On a failed native recovery pass, a low-contrast frame
may receive a small noise filter and bounded contrast boost. Other frames may
get a 2× horizontal or vertical expansion (alternating) to compensate for
foreshortening. Only an additional fallback pass is attempted; normal success
path is unchanged. If the camera advertises the exact 15–30 fps range, request
it for standard AE; otherwise keep the template default. See Android's
https://developer.android.com/reference/android/hardware/camera2/CaptureRequest#CONTROL_AE_TARGET_FPS_RANGE .
This is not the restricted camera low-light-boost AE mode.

See tests/stress-0.1.3.txt for synthetic comparison against the exact 0.1.2
decoder. It is not an Android camera benchmark. Steep/dense perspective cases
can still fail. The new preview certificate may require removing the old build.
After build, reproduce the comparison from this project directory:
```sh
java com.sun.tools.javac.Main -source 17 -target 17 -cp ../out/classes:../sdk/zxing.jar -d ../out/classes-test tests/Stress.java tests/baseline/PrevQrDecode.java
java -Xmx384m -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Stress
```

## 0.1.4 perspective recovery
Keeps the fast normal scan identical. On every sixth eligible frame (including
the first), if standard decode and the existing fallback both fail, the app can
attempt a QR-specific projective correction. It finds connected finder rings,
fits candidate projective maps from 12 points, and samples the reconstructed
module grid before handing it to the existing ZXing error-correcting decoder.
It never returns geometry-only detections or launches any result by itself.
The pass is bounded to 1.2 MP, at most five candidate rings in the fit, and six
best fits, and is never run for a successful basic scan. Camera settings,
offline decoding and the manual flashlight control are unchanged.

The benchmark files compare against 0.1.3 on generated luma frames, not on a
camera. "First 0" indicates no decode. The enhanced attempt intentionally runs
on a subset of frames, so frame counts are not device-level success rates.
Tiny, dense codes with pronounced tilt and low light can still fail.
The signed 0.1.4 preview uses the same certificate as 0.1.3. Builds older than
0.1.3 use earlier certificates and can't be upgraded in place.

To rerun after building:
```sh
java com.sun.tools.javac.Main -source 17 -target 17 -cp ../out/classes:../sdk/zxing.jar -d ../out/classes-test tests/Stress.java tests/baseline/LowQrDecode.java
java -Xmx512m -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Stress
java -Xmx512m -Dscan.w=1280 -Dscan.h=720 -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Stress
```

## 0.1.5 fast preview
- Sample the center 75% by 50% at a 4× pixel step directly from the camera's Y
  plane. Use the ordinary ZXing QR decoder after inexpensive global thresholding.
  If the pass does not decode the code, all of 0.1.4's paths still run on the
  same frame, including the perspective and low-light recoveries.
- The launcher icon now uses adaptive foreground/background and an Android
  themed monochrome resource. The Quick Settings icon remains monochrome.
- The distributed Preview is a separate Android application ID
  (`jp.poteto.hyperscan.preview`), signed with a separate key because the old
  preview signing credential was not available. It can coexist with 0.1.4;
  there is no need to remove the old install. The tile is named HyperScan Preview.
- Host decoder timings are not device timings. 720 padded direct-buffer frames
  for a bright, centered 216px QR: 0.904 → 0.050 ms median and 1.412 → 0.088 ms
  p95. The off-centre fixture stayed around 0.9 ms median. Not a claim for every
  QR, reflected light, camera startup, or actual Xiaomi hardware. The preview
  logs a successful decode time and path, but never the QR content.

For host tests, include QuickCrop.java, QrRecovery.java and Rectify.java with
the scanner sources; see build-apk.sh for classpath and individual test files.
For comparison with v0.1.4:
```sh
java com.sun.tools.javac.Main -source 17 -target 17 -cp ../out/classes:../sdk/zxing.jar -d ../out/classes-test \
  tests/Speed014.java tests/Stress.java tests/Stress014.java tests/baseline/{V014QrDecode,LowQrDecode}.java
java -Xmx512m -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Speed014
java -Xmx512m -Dscan.w=1280 -Dscan.h=720 -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Stress014
```

## 0.1.6: wider fast scan and startup timing

HyperScan is an Android alternative to the stock HyperOS QR reader, with
explicit `FIDO:/` handoff. It adds a separate Quick Settings tile; it does not
replace the Xiaomi system tile or make any ROM changes.

**Passkey QR codes:** when another device shows a cross-device authentication
QR, open HyperScan from its tile, scan the QR, and tap **Open authentication**.
HyperScan sends a valid `fido:/` URI to an installed compatible Android app via
the system chooser. It does not perform the authentication itself or store
the payload. A system/private handler that is not accessible to another app
will not work; this is reported instead of opening the payload in a browser.
On those devices use the phone's stock/system passkey scanning flow, if
available. Completion on the Xiaomi 17T Pro remains unverified.
See [FIDO cross-device authentication](https://fidoalliance.org/passkeys/) and
[Android intents](https://developer.android.com/guide/components/intents-filters).

**Read speed:** retain the 0.1.5 first pass, then scan across the image with
a 3:1 sample and a high-contrast threshold derived from the whole sample.
Every miss keeps the 0.1.5 fallbacks (including inverted, dark, and slanted
codes). This costs extra work on textured frames where the fast route fails.

**Camera startup:** invoke the asynchronous camera open before constructing the
analysis reader; prepare the decoder on its worker while the camera and surface
start. Start the capture session once both are ready and the preview buffer
has the requested dimensions. Pause still releases all active camera resources.
No forced frame rate change, background camera, OEM API, or extra permission.
On the first YUV frame, `adb logcat -s HyperScanPerf` reports camera open,
surface wait, session configuration, and capture-to-analysis timings. Tile
launches also report elapsed time from the tap when it was recent. No QR
contents are logged. These timings do not measure the first displayed pixel.
See [Android CameraManager.openCamera](https://developer.android.com/reference/android/hardware/camera2/CameraManager#openCamera(java.lang.String,android.hardware.camera2.CameraDevice.StateCallback,android.os.Handler)).

On host JVM, synthetic direct padded 720p images: median roughly 0.95 to
0.32 ms off-center, 0.91 to 0.31 ms far left, 0.92 to 0.29 ms far top; centered
0.05 ms. 720 repetitions per condition. The stress comparison kept identical
number of successful reads and first-success frame in all 16 cases tested.
Some fallback-only cases run slightly slower due to the extra attempt. These
are not HyperOS device timings.

The 0.1.6 distributed Preview shares package ID and signing certificate with
0.1.5 Preview. It supports upgrading that app without reinstalling. It
continues to coexist with the older 0.1.4 app.

Benchmark reproduction (after build):
```sh
java com.sun.tools.javac.Main -cp ../out/classes:../sdk/zxing.jar -d ../out/classes-test \
  tests/{Speed015,Stress,Stress015}.java tests/baseline/{V015QrDecode,LowQrDecode}.java
java -Xmx512m -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Speed015
java -Xmx512m -Dscan.w=1280 -Dscan.h=720 -cp ../out/classes:../out/classes-test:../sdk/zxing.jar jp.poteto.hyperscan.Stress015
```

## 0.1.7: a clearer scanner
- Scan view takes its colors from the graphite/mint icon and keeps camera
  content unobstructed inside the reticle. The reticle adjusts to the vertical
  space between the header and the controls.
- Passkey results put the authentication button first, with a short explanation
  and Scan again below. Web links show the hostname and a separate open button.
  Invalid or unsupported FIDO results never show the payload or launch a browser.
- Japanese and English labels, 48 dp minimum button heights, scrollable result
  content and non-color status labels. No blur, animation, or new dependency.
- Scanner timing, cryptographic handoff, and camera settings are unchanged.
  Build, manifest, string resources and host QR tests verified; no screenshot or
  runtime claim on physical HyperOS hardware for this release.
