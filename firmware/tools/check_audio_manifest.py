"""Validate offline clip inventory; --files requires actual recorded MP3 files."""
import argparse
import json
from pathlib import Path


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--files", type=Path, help="Directory containing real audio files")
    args = parser.parse_args()
    manifest = json.loads(Path(__file__).resolve().parents[1].joinpath("audio_manifest.json").read_text(encoding="utf-8"))
    clips = manifest["clips"]
    ids = [clip["id"] for clip in clips]
    names = [clip["file"] for clip in clips]
    assert len(ids) == len(set(ids)) and len(names) == len(set(names))
    assert all(clip["priority"] > 0 and clip["cooldown_ms"] >= 0 for clip in clips)
    assert all(name.endswith(".mp3") and len(name) == 8 for name in names)
    if args.files:
        missing = [name for name in names if not (args.files / name).is_file()]
        if missing:
            raise SystemExit("MISSING_AUDIO_FILES: " + ", ".join(missing))
    print(f"audio manifest schema PASS ({len(clips)} clips); physical audio {'checked' if args.files else 'NOT TESTED'}")


if __name__ == "__main__":
    main()
