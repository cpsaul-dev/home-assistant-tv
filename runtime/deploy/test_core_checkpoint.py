"""Verify that Core rollback retains history and rejects corrupted snapshots."""

import fcntl
from pathlib import Path
import runpy
import sqlite3
import tempfile
import unittest


ASSET = Path(__file__).resolve().parents[1] / "app/src/server/assets/core-checkpoint.py"
CHECKPOINT = runpy.run_path(str(ASSET))
IMAGE = "sha256:" + "1" * 64


class CheckpointTest(unittest.TestCase):
    def test_refuses_to_copy_while_core_holds_the_lock(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            config = root / "config"
            config.mkdir()
            (config / "configuration.yaml").write_text("default_config:\n")
            with (config / CHECKPOINT["LOCK"]).open("a+") as lock:
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
                with self.assertRaises(BlockingIOError):
                    CHECKPOINT["create"](config, root / "snapshot", IMAGE)
            self.assertFalse((root / "snapshot").exists())

    def test_roundtrip_rejects_later_corruption(self):
        with tempfile.TemporaryDirectory() as work:
            root = Path(work)
            config, snapshot, restored = (root / name for name in ("config", "snapshot", "restored"))
            config.mkdir()
            (config / "configuration.yaml").write_text("default_config:\n")
            (config / ".storage").mkdir()
            (config / ".storage" / "test").write_text("example")
            with sqlite3.connect(config / "home-assistant_v2.db") as db:
                db.execute("create table history (value text)")
                db.execute("insert into history values ('before update')")
            db.close()
            CHECKPOINT["create"](config, snapshot, IMAGE)
            self.assertEqual(CHECKPOINT["verify"](snapshot), IMAGE)
            self.assertEqual(CHECKPOINT["restore"](snapshot, restored), IMAGE)
            self.assertEqual((restored / ".storage" / "test").read_text(), "example")
            self.assertFalse((restored / CHECKPOINT["LOCK"]).exists())
            with sqlite3.connect(restored / "home-assistant_v2.db") as db:
                self.assertEqual(db.execute("select value from history").fetchone(), ("before update",))
            db.close()

            archive = snapshot / CHECKPOINT["ARCHIVE"]
            archive.write_bytes(archive.read_bytes() + b"bad")
            with self.assertRaisesRegex(ValueError, "checksum"):
                CHECKPOINT["restore"](snapshot, root / "invalid")
            self.assertFalse((root / "invalid").exists())


if __name__ == "__main__":
    unittest.main()
