# SignVocal Phase 6 — Offline Gesture Model Training

Trains a compact 1D-CNN gesture classifier from the CSV exported in the SignVocal **Dataset** tab and exports `model.tflite` and `model_meta.json` for on-device recognition.

## Setup

```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r ml/requirements.txt
```

## 1. Inspect Your Exported CSV

```bash
python3 ml/train_signvocal.py path/to/signvocal_dataset.csv --inspect-only
```

This checks the 26 SignVocal CSV columns, counts gesture repetitions, and reports quality distribution (`good`, `warn`, `poor`). By default, `poor` recordings are excluded.

## 2. Train & Export for Android

```bash
python3 ml/train_signvocal.py path/to/signvocal_dataset.csv --out-dir ml/exported_model
```

Options:
- `--hands both|left|right` (default `both`, 26 channels; `left`/`right`, 13 channels)
- `--target-hz 50` (resampling rate matching BLE collection rate)
- `--window-length 50 --stride 12` (1.0 s sliding window at 50 Hz)
- `--min-quality good` (strictly exclude `warn` and `poor` recordings)
- `--unknown-threshold 0.80` (confidence cutoff saved into `model_meta.json`)

## Output Artifacts

`ml/exported_model/` will contain:
- `model.tflite` — TensorFlow Lite model expecting `[1, windowLength, numChannels]` float32 normalized inputs.
- `model_meta.json` — Labels, `windowLength`, `samplingHz`, `handsMode`, `channelOrder`, training `channelMeans`/`channelStds`, `unknownThreshold`, and evaluation metrics.
