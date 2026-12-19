"""Exercise the project skill CLIs with local fixtures. No device or credentials required."""
import csv
from contextlib import closing
from pathlib import Path
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]
SKILLS = ROOT / ".agents" / "skills"


class MobileSkillTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.work = Path(temp.name)

    def check(self, skill, script, *args, status=0, stdin=None):
        result = subprocess.run(
            [sys.executable, SKILLS / skill / "scripts" / script, *args],
            cwd=self.work, input=stdin, capture_output=True, text=True, timeout=30,
        )
        self.assertEqual(result.returncode, status, result.stdout + result.stderr)
        return result.stdout + result.stderr

    def counts(self, payload, status, expected="1"):
        self.check("verify-analytics", "check_counts.py", "shown=" + expected,
                   "--installations", expected, stdin=payload, status=status)

    def test_missing_export_is_not_zero(self):
        self.counts('{"counts":{"shown":0},"installations":0}', 0, "0")
        self.counts("", 2, "0")
        self.counts('{"counts":{},"installations":0}', 2, "0")
        self.counts('{"counts":{"shown":1,"shown":0},"installations":0}', 2, "0")

    def test_event_duplicates_and_mixed_installations(self):
        self.counts('{"counts":{"shown":1},"installations":1}', 0)
        self.counts('{"counts":{"shown":2},"installations":1}', 1)
        self.counts('{"counts":{"shown":2},"installations":1}', 1, "2")
        self.counts('{"counts":{"shown":true},"installations":1}', 2)

    def snapshot(self, name, rows):
        path = self.work / name
        with closing(sqlite3.connect(path)) as db, db:
            db.execute("CREATE TABLE Entry (owner, amount)")
            db.executemany("INSERT INTO Entry VALUES (?, ?)", rows)
        return path

    def test_same_row_count_can_hide_reassignment_precision_loss_or_duplicates(self):
        amount = "9007199254740992.01"
        data = [(1, amount), (1, amount), (2, "10")]
        before = self.snapshot("old.db", data)
        initial = before.read_bytes()
        for i, change in enumerate([(1, amount), (2, amount), (1, amount[:-1]), (2, "10")]):
            after = self.snapshot(f"new {i}.db", [*reversed(data[1:]), change])
            result = self.check("verify-data-upgrade", "compare_sqlite.py", before, after,
                                "Entry:owner,amount", status=0 if i == 0 else 1)
            self.assertNotIn(amount, result)
        self.assertEqual(before.read_bytes(), initial)

    def test_incomplete_or_invalid_snapshots_do_not_pass(self):
        before = self.snapshot("old.db", [(1, 10)])
        after = self.snapshot("new.db", [(1, 10.0)])
        for field, status in [("Entry:amount", 1), ("Entry:typo", 2), ("Entry:count(*)", 2)]:
            self.check("verify-data-upgrade", "compare_sqlite.py", before, after, field, status=status)
        (self.work / "old.db-wal").touch()
        self.check("verify-data-upgrade", "compare_sqlite.py", before, after, "Entry:owner", status=2)

    @unittest.skipUnless(shutil.which("ffmpeg"), "requires ffmpeg")
    def test_motion_timestamps_and_existing_directory(self):
        clip = ROOT / "design/button-press/comparison.gif"
        out = self.work / "frames"
        args = ("review-motion", "frames.py", clip, out, "--start", "0.5",
                "--seconds", "0.25", "--crop", "240:160:0:0")
        self.check(*args)
        with (out / "frames.csv").open() as stream:
            frames = list(csv.DictReader(stream))
        self.assertEqual([float(row["time_ms"]) for row in frames], [0, 50, 100, 150, 200])
        self.assertTrue(all((out / row["file"]).is_file() for row in frames))
        self.check(*args, status=2)

    def test_apk_metadata_checks_are_independent(self):
        # Simulate only tool output. No keystores, signing or package installation.
        apk = self.work / "test.apk"
        apk.write_bytes(b"test fixture")
        fingerprint = "ab" * 32
        signer = self.work / "apksigner"
        signer.write_text("#!/bin/sh\necho 'Signer #1 certificate SHA-256 digest: " + fingerprint + "'\n")
        signer.chmod(0o700)
        aapt = self.work / "aapt"
        args = ("verify-release", "check_apk.py", apk, "--tools", self.work,
                "--package", "example.test", "--code", "2", "--name", "1.1", "--certificate")
        for code, debug, expected, status in [
            (2, "", fingerprint, 0), (1, "", fingerprint, 1),
            (2, "application-debuggable", fingerprint, 1), (2, "", "00" * 32, 1),
        ]:
            aapt.write_text(f"""#!/bin/sh
echo "package: name='example.test' versionCode='{code}' versionName='1.1'"
echo "{debug}"
""")
            aapt.chmod(0o700)
            self.check(*args, expected, status=status)
        signer.write_text("#!/bin/sh\nexit 1\n")
        self.check(*args, fingerprint, status=2)


if __name__ == "__main__":
    unittest.main()
