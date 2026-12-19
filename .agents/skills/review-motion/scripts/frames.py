"""Extract consecutive frames from a short local recording without changing its cadence."""
import argparse
import csv
import math
from pathlib import Path
import re
import subprocess


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("video", type=Path)
    parser.add_argument("output", type=Path, help="New output directory")
    parser.add_argument("--start", type=float, default=0)
    parser.add_argument("--seconds", type=float, default=3)
    parser.add_argument("--crop", help="width:height:x:y")
    args = parser.parse_args()
    if not args.video.is_file() or not math.isfinite(args.start) or args.start < 0:
        parser.error("Expected a local video and a non-negative start time")
    if not 0 < args.seconds <= 15:
        parser.error("Choose a segment of up to 15 seconds")
    filters = ["setpts=PTS-STARTPTS", f"trim=start={args.start}:duration={args.seconds}", "setpts=PTS-STARTPTS"]
    if args.crop:
        if not re.fullmatch(r"[1-9][0-9]*:[1-9][0-9]*:[0-9]+:[0-9]+", args.crop):
            parser.error("Expected width:height:x:y")
        filters.append("crop=" + args.crop + ":exact=1")
    filters += ["scale=w=min(720\\,iw):h=-2", "format=yuv444p", "signalstats",
                "metadata=mode=print:file=-"]
    try:
        args.output.mkdir(mode=0o700)
        result = subprocess.run([
            "ffmpeg", "-nostdin", "-v", "error", "-xerror", "-i", str(args.video.resolve()),
            "-map", "0:v:0", "-vf", ",".join(filters), "-fps_mode", "passthrough",
            "-start_number", "0", "frame-%05d.png",
        ], cwd=args.output, stdout=subprocess.PIPE, text=True, check=True)
    except (OSError, subprocess.CalledProcessError) as error:
        parser.error(str(error))
    rows = []
    for line in result.stdout.splitlines():
        if line.startswith("frame:"):
            rows.append({"time": float(line.split("pts_time:")[1])})
        elif line.startswith("lavfi.signalstats."):
            key, value = line.split("=")
            rows[-1][key.split(".")[-1]] = value
    if len(rows) < 2 or len(rows) != len(list(args.output.glob("frame-*.png"))):
        parser.error("Expected at least two frames with matching timestamps")
    with (args.output / "frames.csv").open("x", newline="") as stream:
        writer = csv.writer(stream)
        writer.writerow(["file", "time_ms", "interval_ms", "ydif", "udif", "vdif"])
        for i, row in enumerate(rows):
            interval = round((row["time"] - rows[i-1]["time"]) * 1000, 3) if i else ""
            writer.writerow([f"frame-{i:05d}.png", round(row["time"] * 1000, 3), interval,
                             row["YDIF"], row["UDIF"], row["VDIF"]])
    print(f"{len(rows)} frames in {args.output}")


if __name__ == "__main__":
    main()
