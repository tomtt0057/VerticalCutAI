# VerticalCut AI

A native Android video reframing app. Import a landscape clip, choose AI Follow, Center, or Manual framing, and export a full-screen vertical MP4.

## Current features
- Android video picker and in-app preview
- 9:16 crop with AI-assisted face positioning (samples frames and centers the crop around detected faces)
- Center and manual horizontal crop modes
- 1080 × 1920 or 720 × 1280 export
- Original audio stream copied when compatible
- Saves output to Movies/VerticalCut AI

## Build an APK
GitHub Actions builds a debug APK whenever a commit is pushed to main, or when the workflow is run manually.

1. Open the repository's **Actions** tab.
2. Select **Build VerticalCut AI APK**.
3. Open the latest successful run.
4. Under **Artifacts**, download **VerticalCutAI-debug-APK**.
5. Extract the ZIP and install `app-debug.apk` on your Android phone. If Android asks, allow installation from that source.

## Important limitations in this first build
AI Follow currently detects faces in sampled frames and uses their average horizontal position for one stable crop. It is not yet continuous frame-by-frame tracking, and it may not frame multiple people or non-face subjects correctly. The app requires Android 8.0 (API 26) or newer.

## Tech
Kotlin, Android SDK, ML Kit Face Detection, and FFmpegKit maintained fork.
