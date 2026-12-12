# Third-party components

- tinyasr and its distributed model bundle `en-ru-uk.tzf` and `silero_vad.onnx` are from commit `e4faba513ab85def7327b09df39feb0edb06e3d6`, distributed by tinyasr under GPL-3.0-or-later. See [tinyasr's license statement](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/README.md#license) and the accompanying license text. `scripts/prepare-tinyasr.ps1` fetches this revision; neither the sources nor the models are stored in this repository.
- The VAD originates from the [Silero Team](https://github.com/snakers4/silero-vad). Silero VAD is under the MIT License, Copyright (c) 2020-present Silero Team.
- Cargo dependencies: `native/Cargo.lock` lists only the tinyasr path dependency besides this project's own `wav-stand` crate.
- License texts packaged in the APK: `assets/tinyasr-LICENSE.txt` (copied from tinyasr's `LICENSE` by `scripts/prepare-tinyasr.ps1`) and `assets/silero-vad-LICENSE.txt` (from `app/src/main/assets/`).
