# FaceRecognitionApp

A CameraX + ML Kit + TFLite Android app for on‑device face detection, embedding, and recognition with a local SQLite database. Includes enrollment, live recognition overlay, photo capture + gallery, optional biometric protection, and adjustable match threshold.

## Features

- Live face detection via ML Kit; overlay with boxes and names
- Embeddings via MobileFaceNet (TFLite), L2 distance matching
- Enrollment flow to add new identities and thumbnail
- Photo capture to internal storage with optional name
- Gallery with search, rename, delete, and multi‑select delete
- Auto‑match new captures to known identities
- Optional biometric lock (at launch and/or on background)
- Adjustable recognition threshold in Settings

## Requirements

- JDK 17 (set `JAVA_HOME`), Android Studio (Electric Eel+)
- Android SDK: compile/target SDK 36, min SDK 24
- MobileFaceNet TFLite model placed at `app/src/main/assets/mobile_facenet.tflite`
  - Input: 112x112 RGB float; Preprocess: `(x-127.5)/128.0`
  - Output: 128‑D float embedding (L2 normalized)

## Project Structure

- `app/src/main/java/com/shay/facerecognition/` — application code
  - `MainActivity.kt` — camera preview, analysis, recognition, capture
  - `ml/FaceEmbedder.kt` — TFLite MobileFaceNet wrapper
  - `ml/EmbeddingMatcher.kt` — L2 matching with threshold
  - `vision/FaceAnalyzer.kt` — ML Kit detector + sampling
  - `data/DatabaseHelper.kt` — SQLite schema (person, embedding, thumbnail, capture, settings)
  - `data/FaceRepository.kt` — data access and settings helpers
  - `ui/IdentitiesActivity.kt` — manage people
  - `ui/SettingsActivity.kt` — threshold + biometric toggles
  - `ui/CapturesActivity.kt` — gallery with search/rename/delete/multi‑select
  - `util/BiometricAuth.kt` — BiometricPrompt helper
- `app/src/main/res/layout/` — UI layouts (camera, settings, gallery)
- `app/src/main/AndroidManifest.xml` — activities and permissions
- `gradle/libs.versions.toml` — dependency versions

## Setup

1) Clone and open in Android Studio.
2) Place your model at `app/src/main/assets/mobile_facenet.tflite`.
3) Ensure JDK 17 is configured (Android Studio embedded JDK works).
4) Sync Gradle and Run on a device (camera permission required).

## Usage

- Camera screen
  - Bottom‑left: Capture photo (prompts to name, auto‑matches to known person)
  - Bottom‑center: Gallery
  - Bottom‑right: Enroll — captures next frame, prompts for person name, saves embedding + thumbnail
  - Top banner shows current best match and score
- Menu
  - Identities — list, rename, delete people
  - Settings — adjust threshold; enable biometric at launch; enable auto‑lock on background
  - Captures — browse/search/rename/delete photos; tap for actions; long‑press or Select for multi‑select
  - Lock — immediately locks the app; biometric unlock required

### Screenshots

Camera preview with overlay and top match:

![Camera](docs/screens/camera.png)

Gallery with names and multi‑select:

![Captures](docs/screens/captures.png)

Settings with threshold and biometric toggles:

![Settings](docs/screens/settings.png)

Identities management:

![Identities](docs/screens/identities.png)

### Demo GIF

Short end‑to‑end demo:

![Demo](docs/screens/demo.gif)

## Recognition Tuning

- Threshold (default 1.00). Typical range 0.9–1.2 for MobileFaceNet
- Enroll multiple clear, frontal images for best results
- Good lighting and face size in frame improve embedding stability

## Biometric Security

- Uses `androidx.biometric` with device credential fallback
- Toggles: Settings → Require biometric at launch; Auto‑lock on background

## Troubleshooting

- Build fails with Java: set `JAVA_HOME` to JDK 17
- No recognition: ensure model file exists at `app/src/main/assets/mobile_facenet.tflite`
- Poor matches: lower threshold or re‑enroll clearer images
- Camera not binding: verify camera permission granted

## Scripts/Commands

- Build (Windows): `gradlew.bat :app:assembleDebug --stacktrace`
- Build (macOS/Linux): `./gradlew :app:assembleDebug --stacktrace`

## Notes

- All face data stays on‑device in a local SQLite DB
- Model file is user‑provided and not checked into the repo

## Capturing Screenshots/GIF

Place exported media under `docs/screens/` using the filenames above (or update links).

- Android Studio: use Layout Inspector / Device Manager screenshot and screen record.
- ADB examples (device must be connected):
  - Screenshot: `adb exec-out screencap -p > camera.png`
  - Record: `adb shell screenrecord /sdcard/demo.mp4` (Ctrl+C to stop), then `adb pull /sdcard/demo.mp4 docs/screens/` and convert to GIF with your preferred tool.
