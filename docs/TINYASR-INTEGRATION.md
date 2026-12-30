# TinyASR voice input integration

ChobKhat integrates the upstream TinyASR engine under GPL-3.0-or-later.

## Model assets

The first implementation targets Persian only and downloads these official upstream artifacts on first use:

- `models/fa.tzf.gz` — Persian recognizer.
- `models/silero_vad.onnx.gz` — voice activity detection model.

The installer verifies the SHA-256 of each compressed upstream file before extracting it into the app-private `noBackupFilesDir/tinyasr` directory. After installation, recognition is offline. Model files are not bundled in the APK.

## Native API

The Android bridge calls the current upstream C API in `include/tinyasr.h`. The current API requires exactly one language per session; the Persian session uses `fa`. Do not copy older Telegram JNI signatures without adapting them to the current header.

Audio passed to the bridge is mono PCM16 little-endian at 16 kHz. The bridge converts it to float samples in [-1, 1] before calling TinyASR.

## License and source offer

TinyASR source: https://github.com/dkaraush/tinyasr

TinyASR model repository: https://huggingface.co/TelegramMessenger/TinyASR

Both the engine and the ASR model artifacts are distributed under GPL-3.0-or-later. ChobKhat must retain the applicable license notices and provide the corresponding source and build instructions when distributing binaries containing this engine. The Silero VAD artifact is included in the upstream model repository; retain its upstream notices as well.
