#!/usr/bin/env python3
"""
SignVocal Phase 6: Offline gesture dataset preparation, 1D-CNN training, and TFLite export.

Reads CSV files exported by SignVocal Phase 5 (Dataset tab -> Share/Save CSV),
resamples Left + Right BLE streams onto a shared uniform time axis, builds sliding
windows grouped by recording_id (preventing window leakage across splits), trains a
compact 1D-CNN classifier, and exports:
  - model.tflite
  - model_meta.json (compatible with SignVocal Android Phase 7/8 ModelMeta)

Usage:
  python3 ml/train_signvocal.py path/to/signvocal_dataset.csv --inspect-only
  python3 ml/train_signvocal.py path/to/signvocal_dataset.csv --out-dir ml/exported_model
"""

from __future__ import annotations

import argparse
import csv
import json
import math
import random
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, Iterable, List, Optional, Sequence, Tuple

REQUIRED_COLUMNS: Tuple[str, ...] = (
    "recording_id",
    "label",
    "repetition_index",
    "devices",
    "sampling_hz",
    "duration_ms",
    "quality_status",
    "cal_flags",
    "device_side",
    "sample_no",
    "seq",
    "device_t_ms",
    "phone_time_us",
    "flex_thumb",
    "flex_index",
    "flex_middle",
    "flex_ring",
    "flex_little",
    "pitch_deg",
    "roll_deg",
    "ax_g",
    "ay_g",
    "az_g",
    "gx_dps",
    "gy_dps",
    "gz_dps",
)

SENSOR_FIELDS: Tuple[str, ...] = (
    "flex_thumb",
    "flex_index",
    "flex_middle",
    "flex_ring",
    "flex_little",
    "pitch_deg",
    "roll_deg",
    "ax_g",
    "ay_g",
    "az_g",
    "gx_dps",
    "gy_dps",
    "gz_dps",
)

QUALITY_ORDER = {"good": 2, "warn": 1, "recorded": 1, "poor": 0}


@dataclass
class SampleRow:
    device_side: str
    sample_no: int
    phone_time_us: int
    values: List[float]


@dataclass
class RecordingData:
    recording_id: str
    label: str
    repetition_index: int
    devices: str
    sampling_hz: int
    duration_ms: int
    quality_status: str
    left_samples: List[SampleRow]
    right_samples: List[SampleRow]


def channel_order_for_hands(hands_mode: str) -> List[str]:
    mode = hands_mode.lower()
    if mode == "both":
        return [f"L_{c}" for c in SENSOR_FIELDS] + [f"R_{c}" for c in SENSOR_FIELDS]
    if mode == "left":
        return [f"L_{c}" for c in SENSOR_FIELDS]
    if mode == "right":
        return [f"R_{c}" for c in SENSOR_FIELDS]
    raise ValueError(f"Unsupported hands_mode '{hands_mode}'. Expected both, left, or right.")


def load_csv_recordings(
    csv_paths: Sequence[Path],
    min_quality: str = "warn",
) -> Tuple[List[RecordingData], Dict[str, int]]:
    """Load and validate CSV exports from SignVocal Phase 5."""
    min_rank = QUALITY_ORDER.get(min_quality.lower(), 1)
    grouped: Dict[str, Dict[str, object]] = {}
    skipped_quality = Counter()

    for path in csv_paths:
        if not path.exists():
            raise FileNotFoundError(f"CSV file not found: {path}")

        with path.open("r", encoding="utf-8", newline="") as handle:
            reader = csv.DictReader(handle)
            if reader.fieldnames is None:
                raise ValueError(f"CSV file is empty: {path}")
            missing = [col for col in REQUIRED_COLUMNS if col not in reader.fieldnames]
            if missing:
                raise ValueError(
                    f"CSV {path} is missing required SignVocal columns: {', '.join(missing)}"
                )

            for row in reader:
                rec_id = row["recording_id"].strip()
                quality = row["quality_status"].strip().lower()
                rank = QUALITY_ORDER.get(quality, 0)
                if rank < min_rank:
                    skipped_quality[quality] += 1
                    continue

                if rec_id not in grouped:
                    grouped[rec_id] = {
                        "label": row["label"].strip(),
                        "repetition_index": int(row["repetition_index"]),
                        "devices": row["devices"].strip(),
                        "sampling_hz": int(row["sampling_hz"]),
                        "duration_ms": int(row["duration_ms"]),
                        "quality_status": quality,
                        "left": [],
                        "right": [],
                    }

                side = row["device_side"].strip().upper()
                values = [float(row[col]) for col in SENSOR_FIELDS]
                sample = SampleRow(
                    device_side=side,
                    sample_no=int(row["sample_no"]),
                    phone_time_us=int(row["phone_time_us"]),
                    values=values,
                )
                if side == "L":
                    grouped[rec_id]["left"].append(sample)  # type: ignore[union-attr]
                elif side == "R":
                    grouped[rec_id]["right"].append(sample)  # type: ignore[union-attr]

    recordings: List[RecordingData] = []
    for rec_id, info in grouped.items():
        left = sorted(info["left"], key=lambda s: (s.phone_time_us, s.sample_no))  # type: ignore[arg-type]
        right = sorted(info["right"], key=lambda s: (s.phone_time_us, s.sample_no))  # type: ignore[arg-type]
        if not left and not right:
            continue
        recordings.append(
            RecordingData(
                recording_id=rec_id,
                label=str(info["label"]),
                repetition_index=int(info["repetition_index"]),  # type: ignore[arg-type]
                devices=str(info["devices"]),
                sampling_hz=int(info["sampling_hz"]),  # type: ignore[arg-type]
                duration_ms=int(info["duration_ms"]),  # type: ignore[arg-type]
                quality_status=str(info["quality_status"]),
                left_samples=left,
                right_samples=right,
            )
        )

    recordings.sort(key=lambda r: (r.label, r.repetition_index, r.recording_id))
    return recordings, dict(skipped_quality)


def _interpolate_side(
    samples: List[SampleRow],
    t0_us: int,
    grid_ms: List[float],
) -> List[List[float]]:
    """Linearly interpolate a single glove's 13 channels onto uniform grid_ms."""
    num_channels = len(SENSOR_FIELDS)
    if not samples:
        return [[0.0] * num_channels for _ in grid_ms]

    times_ms = [(s.phone_time_us - t0_us) / 1000.0 for s in samples]
    if len(samples) == 1:
        single = list(samples[0].values)
        return [list(single) for _ in grid_ms]

    result: List[List[float]] = []
    idx = 0
    last = len(samples) - 1
    for t in grid_ms:
        if t <= times_ms[0]:
            result.append(list(samples[0].values))
            continue
        if t >= times_ms[last]:
            result.append(list(samples[last].values))
            continue
        while idx < last - 1 and times_ms[idx + 1] < t:
            idx += 1
        t_a = times_ms[idx]
        t_b = times_ms[idx + 1]
        if t_b <= t_a:
            result.append(list(samples[idx].values))
        else:
            alpha = (t - t_a) / (t_b - t_a)
            v_a = samples[idx].values
            v_b = samples[idx + 1].values
            result.append([v_a[c] + alpha * (v_b[c] - v_a[c]) for c in range(num_channels)])
    return result


def resample_recording(
    rec: RecordingData,
    target_hz: int = 50,
    hands_mode: str = "both",
) -> List[List[float]]:
    """Align Left & Right samples from a recording onto one uniform time grid."""
    all_times = [s.phone_time_us for s in rec.left_samples] + [
        s.phone_time_us for s in rec.right_samples
    ]
    if not all_times:
        return []

    t0_us = min(all_times)
    t_max_ms = max(all_times) - t0_us
    span_ms = max(float(rec.duration_ms), t_max_ms / 1000.0)
    step_ms = 1000.0 / float(target_hz)
    num_steps = max(1, int(math.floor(span_ms / step_ms)) + 1)
    grid_ms = [i * step_ms for i in range(num_steps)]

    mode = hands_mode.lower()
    if mode == "left":
        return _interpolate_side(rec.left_samples, t0_us, grid_ms)
    if mode == "right":
        return _interpolate_side(rec.right_samples, t0_us, grid_ms)
    if mode == "both":
        left_grid = _interpolate_side(rec.left_samples, t0_us, grid_ms)
        right_grid = _interpolate_side(rec.right_samples, t0_us, grid_ms)
        return [left_grid[i] + right_grid[i] for i in range(num_steps)]
    raise ValueError(f"Unsupported hands_mode '{hands_mode}'")


def build_sliding_windows(
    sequence: List[List[float]],
    window_length: int,
    stride: int,
    min_frames: int = 15,
) -> List[List[List[float]]]:
    """Slice a resampled recording into fixed-length windows (edge-padding short valid clips)."""
    n = len(sequence)
    if n < min_frames:
        return []
    if n < window_length:
        padded = list(sequence) + [list(sequence[-1]) for _ in range(window_length - n)]
        return [padded]

    windows: List[List[List[float]]] = []
    start = 0
    while start + window_length <= n:
        windows.append(sequence[start : start + window_length])
        start += stride
    # Ensure tail frames are represented if stride didn't land at exact end
    if start < n and (n - window_length) % stride != 0:
        windows.append(sequence[n - window_length : n])
    return windows


def split_recordings_stratified(
    recordings: Sequence[RecordingData],
    val_ratio: float = 0.15,
    test_ratio: float = 0.15,
    seed: int = 42,
) -> Tuple[List[RecordingData], List[RecordingData], List[RecordingData]]:
    """
    Split by recording_id (never splitting windows from one recording across splits).
    Guarantees every gesture label with >=1 recording appears in train.
    """
    rng = random.Random(seed)
    by_label: Dict[str, List[RecordingData]] = defaultdict(list)
    for rec in recordings:
        by_label[rec.label].append(rec)

    train_recs: List[RecordingData] = []
    val_recs: List[RecordingData] = []
    test_recs: List[RecordingData] = []

    for label in sorted(by_label.keys()):
        items = list(by_label[label])
        rng.shuffle(items)
        n = len(items)
        if n == 1:
            train_recs.extend(items)
        elif n == 2:
            train_recs.append(items[0])
            val_recs.append(items[1])
        else:
            n_test = max(1, int(round(n * test_ratio)))
            n_val = max(1, int(round(n * val_ratio)))
            while n_test + n_val >= n:
                if n_test > 1:
                    n_test -= 1
                elif n_val > 1:
                    n_val -= 1
                else:
                    n_test = 0
                    break
            test_recs.extend(items[:n_test])
            val_recs.extend(items[n_test : n_test + n_val])
            train_recs.extend(items[n_test + n_val :])

    return train_recs, val_recs, test_recs


def compute_channel_stats(
    windows: Sequence[List[List[float]]],
    num_channels: int,
    min_std: float = 1e-4,
) -> Tuple[List[float], List[float]]:
    """Compute per-channel mean and std strictly across training windows."""
    if not windows:
        return [0.0] * num_channels, [1.0] * num_channels

    sums = [0.0] * num_channels
    sq_sums = [0.0] * num_channels
    total_frames = 0

    for win in windows:
        for frame in win:
            total_frames += 1
            for c in range(num_channels):
                val = frame[c]
                sums[c] += val
                sq_sums[c] += val * val

    means = [s / total_frames for s in sums]
    stds: List[float] = []
    for c in range(num_channels):
        variance = max(0.0, (sq_sums[c] / total_frames) - (means[c] * means[c]))
        stds.append(max(min_std, math.sqrt(variance)))
    return means, stds


def normalize_windows(
    windows: Sequence[List[List[float]]],
    means: Sequence[float],
    stds: Sequence[float],
) -> List[List[List[float]]]:
    num_channels = len(means)
    out: List[List[List[float]]] = []
    for win in windows:
        out.append([
            [(frame[c] - means[c]) / stds[c] for c in range(num_channels)]
            for frame in win
        ])
    return out


def summarize_dataset(recordings: Sequence[RecordingData], skipped_quality: Dict[str, int]) -> str:
    label_counts = Counter(r.label for r in recordings)
    quality_counts = Counter(r.quality_status for r in recordings)
    device_counts = Counter(r.devices for r in recordings)
    lines = [
        f"Recordings loaded: {len(recordings)} across {len(label_counts)} gesture labels",
        f"Quality distribution (included): {dict(quality_counts)}",
        f"Quality rows skipped: {skipped_quality or 'none'}",
        f"Hands/devices modes: {dict(device_counts)}",
        "Per-label repetition counts:",
    ]
    for label in sorted(label_counts.keys()):
        lines.append(f"  - {label}: {label_counts[label]} reps")
    return "\n".join(lines)


def build_model_meta(
    labels: List[str],
    window_length: int,
    stride: int,
    target_hz: int,
    hands_mode: str,
    channel_order: List[str],
    means: List[float],
    stds: List[float],
    unknown_threshold: float,
    metrics: Dict[str, object],
) -> Dict[str, object]:
    return {
        "version": "1.0",
        "modelType": "sequence_cnn_v1",
        "labels": labels,
        "windowLength": window_length,
        "stride": stride,
        "samplingHz": target_hz,
        "handsMode": hands_mode,
        "channelOrder": channel_order,
        "featureNames": channel_order,
        "inputShape": [1, window_length, len(channel_order)],
        "channelMeans": [round(float(x), 6) for x in means],
        "channelStds": [round(float(x), 6) for x in stds],
        "unknownThreshold": float(unknown_threshold),
        "trainingMetrics": metrics,
    }


def _extract_windows_for_recordings(
    recs: Sequence[RecordingData],
    label_to_idx: Dict[str, int],
    target_hz: int,
    hands_mode: str,
    window_length: int,
    stride: int,
    min_frames: int,
) -> Tuple[List[List[List[float]]], List[int]]:
    xs: List[List[List[float]]] = []
    ys: List[int] = []
    for rec in recs:
        seq = resample_recording(rec, target_hz=target_hz, hands_mode=hands_mode)
        wins = build_sliding_windows(
            seq, window_length=window_length, stride=stride, min_frames=min_frames
        )
        cls_idx = label_to_idx[rec.label]
        for w in wins:
            xs.append(w)
            ys.append(cls_idx)
    return xs, ys


def train_and_export(args: argparse.Namespace) -> None:
    recordings, skipped = load_csv_recordings(
        [Path(p) for p in args.csv_files],
        min_quality=args.min_quality,
    )
    print(summarize_dataset(recordings, skipped))

    if not recordings:
        raise SystemExit("No usable recordings found after quality filtering.")

    if args.inspect_only:
        return

    try:
        import numpy as np
        import tensorflow as tf
        from sklearn.metrics import classification_report, confusion_matrix
    except ImportError as exc:
        raise SystemExit(
            f"Missing ML training dependencies ({exc}). Install them with:\n"
            "  pip install -r ml/requirements.txt"
        ) from exc

    tf.keras.utils.set_random_seed(args.seed)

    labels = sorted({r.label for r in recordings})
    if len(labels) < 2:
        raise SystemExit(
            f"Need at least 2 distinct gesture labels to train a classifier (found: {labels})."
        )

    label_to_idx = {label: i for i, label in enumerate(labels)}
    channel_order = channel_order_for_hands(args.hands)
    num_channels = len(channel_order)

    train_recs, val_recs, test_recs = split_recordings_stratified(
        recordings, val_ratio=args.val_ratio, test_ratio=args.test_ratio, seed=args.seed
    )
    print(
        f"Split recordings (grouped by recording_id): "
        f"train={len(train_recs)}, val={len(val_recs)}, test={len(test_recs)}"
    )

    x_train_raw, y_train_list = _extract_windows_for_recordings(
        train_recs, label_to_idx, args.target_hz, args.hands, args.window_length, args.stride, args.min_frames
    )
    x_val_raw, y_val_list = _extract_windows_for_recordings(
        val_recs, label_to_idx, args.target_hz, args.hands, args.window_length, args.stride, args.min_frames
    )
    x_test_raw, y_test_list = _extract_windows_for_recordings(
        test_recs, label_to_idx, args.target_hz, args.hands, args.window_length, args.stride, args.min_frames
    )

    if not x_train_raw:
        raise SystemExit("No training windows produced. Try reducing --window-length or recording longer gestures.")

    means, stds = compute_channel_stats(x_train_raw, num_channels=num_channels)

    x_train = np.asarray(normalize_windows(x_train_raw, means, stds), dtype=np.float32)
    y_train = np.asarray(y_train_list, dtype=np.int32)

    x_val = (
        np.asarray(normalize_windows(x_val_raw, means, stds), dtype=np.float32)
        if x_val_raw
        else None
    )
    y_val = np.asarray(y_val_list, dtype=np.int32) if y_val_list else None

    x_test = (
        np.asarray(normalize_windows(x_test_raw, means, stds), dtype=np.float32)
        if x_test_raw
        else None
    )
    y_test = np.asarray(y_test_list, dtype=np.int32) if y_test_list else None

    model = tf.keras.Sequential([
        tf.keras.layers.Input(shape=(args.window_length, num_channels), name="sensor_window"),
        tf.keras.layers.Conv1D(32, kernel_size=5, padding="same", activation="relu"),
        tf.keras.layers.BatchNormalization(),
        tf.keras.layers.MaxPooling1D(pool_size=2),
        tf.keras.layers.Conv1D(64, kernel_size=3, padding="same", activation="relu"),
        tf.keras.layers.BatchNormalization(),
        tf.keras.layers.GlobalAveragePooling1D(),
        tf.keras.layers.Dropout(0.25),
        tf.keras.layers.Dense(32, activation="relu"),
        tf.keras.layers.Dense(len(labels), activation="softmax", name="probabilities"),
    ])

    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=args.lr),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )

    callbacks = []
    if x_val is not None:
        callbacks.append(
            tf.keras.callbacks.EarlyStopping(
                monitor="val_loss", patience=10, restore_best_weights=True
            )
        )

    fit_kwargs = {
        "x": x_train,
        "y": y_train,
        "epochs": args.epochs,
        "batch_size": min(args.batch_size, max(1, len(x_train))),
        "callbacks": callbacks,
        "verbose": 1,
    }
    if x_val is not None and y_val is not None:
        fit_kwargs["validation_data"] = (x_val, y_val)

    history = model.fit(**fit_kwargs)

    val_acc: Optional[float] = None
    if x_val is not None and y_val is not None:
        _, val_acc = model.evaluate(x_val, y_val, verbose=0)
        print(f"Validation accuracy: {val_acc:.4f} ({len(x_val)} windows)")

    test_acc: Optional[float] = None
    if x_test is not None and y_test is not None:
        _, test_acc = model.evaluate(x_test, y_test, verbose=0)
        preds = np.argmax(model.predict(x_test, verbose=0), axis=1)
        print(f"Test accuracy: {test_acc:.4f} ({len(x_test)} windows)")
        print("Confusion matrix:")
        print(confusion_matrix(y_test, preds, labels=list(range(len(labels)))))
        print(
            classification_report(
                y_test,
                preds,
                labels=list(range(len(labels))),
                target_names=labels,
                zero_division=0,
            )
        )

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    tflite_path = out_dir / "model.tflite"
    meta_path = out_dir / "model_meta.json"

    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    if args.quantize:
        converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite_bytes = converter.convert()
    tflite_path.write_bytes(tflite_bytes)

    # Verify TFLite interpreter parity against Keras
    interpreter = tf.lite.Interpreter(model_content=tflite_bytes)
    interpreter.allocate_tensors()
    in_det = interpreter.get_input_details()[0]
    out_det = interpreter.get_output_details()[0]
    sample_batch = x_test[:1] if x_test is not None else x_train[:1]
    interpreter.set_tensor(in_det["index"], sample_batch)
    interpreter.invoke()
    tflite_out = interpreter.get_tensor(out_det["index"])
    keras_out = model.predict(sample_batch, verbose=0)
    max_diff = float(np.max(np.abs(tflite_out - keras_out)))
    print(f"Verified TFLite model ({len(tflite_bytes)} bytes), max output diff vs Keras: {max_diff:.6f}")

    metrics_dict: Dict[str, object] = {
        "numRecordings": len(recordings),
        "numTrainWindows": len(x_train),
        "numValWindows": len(x_val) if x_val is not None else 0,
        "numTestWindows": len(x_test) if x_test is not None else 0,
        "trainAccuracy": round(float(history.history["accuracy"][-1]), 4),
        "valAccuracy": round(float(val_acc), 4) if val_acc is not None else None,
        "testAccuracy": round(float(test_acc), 4) if test_acc is not None else None,
    }
    meta = build_model_meta(
        labels=labels,
        window_length=args.window_length,
        stride=args.stride,
        target_hz=args.target_hz,
        hands_mode=args.hands,
        channel_order=channel_order,
        means=means,
        stds=stds,
        unknown_threshold=args.unknown_threshold,
        metrics=metrics_dict,
    )
    meta_path.write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")

    print(f"Exported TFLite model -> {tflite_path}")
    print(f"Exported metadata     -> {meta_path}")


def parse_args(argv: Optional[Sequence[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Train a SignVocal gesture classifier from exported CSV files."
    )
    parser.add_argument(
        "csv_files",
        nargs="+",
        help="One or more CSV files exported by SignVocal Dataset tab.",
    )
    parser.add_argument(
        "--out-dir",
        default="ml/exported_model",
        help="Directory where model.tflite and model_meta.json will be written.",
    )
    parser.add_argument(
        "--hands",
        choices=["both", "left", "right"],
        default="both",
        help="Which glove channels to include (default: both = 26 channels).",
    )
    parser.add_argument(
        "--target-hz",
        type=int,
        default=50,
        help="Uniform resampling frequency in Hz (default: 50).",
    )
    parser.add_argument(
        "--window-length",
        type=int,
        default=50,
        help="Window length in resampled frames (default: 50 = 1.0 s at 50 Hz).",
    )
    parser.add_argument(
        "--stride",
        type=int,
        default=12,
        help="Sliding window stride in frames (default: 12).",
    )
    parser.add_argument(
        "--min-frames",
        type=int,
        default=15,
        help="Minimum resampled frames required to keep a recording (default: 15).",
    )
    parser.add_argument(
        "--min-quality",
        choices=["good", "warn", "poor"],
        default="warn",
        help="Minimum recording quality_status to include (default: warn, excludes poor).",
    )
    parser.add_argument("--epochs", type=int, default=60)
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--lr", type=float, default=1e-3)
    parser.add_argument("--val-ratio", type=float, default=0.15)
    parser.add_argument("--test-ratio", type=float, default=0.15)
    parser.add_argument("--unknown-threshold", type=float, default=0.80)
    parser.add_argument("--quantize", action="store_true", help="Apply dynamic-range TFLite quantization.")
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument(
        "--inspect-only",
        action="store_true",
        help="Validate CSV schema and print dataset summary without training.",
    )
    return parser.parse_args(argv)


if __name__ == "__main__":
    train_and_export(parse_args(sys.argv[1:]))
