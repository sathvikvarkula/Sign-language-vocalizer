import csv
import tempfile
import unittest
from pathlib import Path

from train_signvocal import (
    REQUIRED_COLUMNS,
    build_model_meta,
    build_sliding_windows,
    channel_order_for_hands,
    compute_channel_stats,
    load_csv_recordings,
    normalize_windows,
    resample_recording,
    split_recordings_stratified,
)


class TrainSignVocalTests(unittest.TestCase):
    def _write_sample_csv(self, path: Path) -> None:
        with path.open("w", encoding="utf-8", newline="") as handle:
            writer = csv.writer(handle)
            writer.writerow(REQUIRED_COLUMNS)
            # 2 gestures x 4 reps good + 1 poor rep
            for label in ("Hello", "Thanks"):
                for rep in range(1, 5):
                    rec_id = f"{label.lower()}_{rep}"
                    for sample_no in range(25):
                        t_ms = sample_no * 20
                        t_us = 1_000_000 + t_ms * 1000
                        for side in ("L", "R"):
                            base = 100 if label == "Hello" else 600
                            writer.writerow([
                                rec_id, label, rep, "L+R", 50, 500, "good", 7, side,
                                sample_no, sample_no, t_ms, t_us,
                                base + sample_no, base, base, base, base,
                                1.0, -2.0, 0.01, 0.02, 1.0, 0.5, -0.5, 0.1,
                            ])
            # Add a poor recording that should be filtered out by default
            writer.writerow([
                "bad_1", "Hello", 5, "L+R", 50, 500, "poor", 7, "L",
                0, 0, 0, 1_000_000,
                0, 0, 0, 0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
            ])

    def test_csv_loader_resample_split_and_meta(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            csv_path = Path(tmp) / "dataset.csv"
            self._write_sample_csv(csv_path)

            recordings, skipped = load_csv_recordings([csv_path], min_quality="warn")
            self.assertEqual(len(recordings), 8)
            self.assertEqual(skipped.get("poor"), 1)

            seq = resample_recording(recordings[0], target_hz=50, hands_mode="both")
            self.assertEqual(len(seq[0]), 26)
            self.assertGreaterEqual(len(seq), 25)

            windows = build_sliding_windows(seq, window_length=20, stride=5, min_frames=15)
            self.assertGreaterEqual(len(windows), 2)
            self.assertEqual(len(windows[0]), 20)

            # Short sequence gets edge-padded up to window_length if >= min_frames
            padded = build_sliding_windows(seq[:16], window_length=25, stride=5, min_frames=15)
            self.assertEqual(len(padded), 1)
            self.assertEqual(len(padded[0]), 25)

            train, val, test = split_recordings_stratified(recordings, val_ratio=0.25, test_ratio=0.25, seed=7)
            train_ids = {r.recording_id for r in train}
            val_ids = {r.recording_id for r in val}
            test_ids = {r.recording_id for r in test}
            self.assertTrue(train_ids.isdisjoint(val_ids))
            self.assertTrue(train_ids.isdisjoint(test_ids))
            self.assertTrue(val_ids.isdisjoint(test_ids))
            self.assertEqual(len(train) + len(val) + len(test), 8)

            means, stds = compute_channel_stats(windows, num_channels=26)
            self.assertEqual(len(means), 26)
            self.assertTrue(all(s >= 1e-4 for s in stds))
            normed = normalize_windows(windows, means, stds)
            self.assertEqual(len(normed[0][0]), 26)

            meta = build_model_meta(
                labels=["Hello", "Thanks"],
                window_length=20,
                stride=5,
                target_hz=50,
                hands_mode="both",
                channel_order=channel_order_for_hands("both"),
                means=means,
                stds=stds,
                unknown_threshold=0.80,
                metrics={"testAccuracy": 1.0},
            )
            self.assertEqual(meta["inputShape"], [1, 20, 26])
            self.assertEqual(len(meta["channelOrder"]), 26)
            self.assertEqual(meta["unknownThreshold"], 0.80)


if __name__ == "__main__":
    unittest.main()
