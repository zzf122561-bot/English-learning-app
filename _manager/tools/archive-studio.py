"""Archive an immutable manager-built Windows onedir candidate; never include user data."""
from __future__ import annotations

import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import shutil
import subprocess


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--source-commit", required=True)
    parser.add_argument("--test-number", type=int, default=1)
    args = parser.parse_args()
    repo = Path(__file__).resolve().parents[2]
    source = args.candidate.resolve(strict=True)
    commit = subprocess.check_output(["git", "rev-parse", "--verify", args.source_commit + "^{commit}"], cwd=repo, text=True).strip()
    if not 1 <= args.test_number <= 999:
        raise ValueError("Invalid sequence")
    executable = source / "SaberStudio.exe"
    if not executable.is_file() or not (source / "_internal/python312.dll").is_file():
        raise ValueError("Incomplete self-contained Windows runtime")
    hashes = {
        "config.json": "5abb01e2403b072bf03d04fde160443e209d7a0dad49a423be15196b9b43c17f",
        "model.pth": "496dba118d1a58f5f3db2efc88dbdc216e0483fc89fe6e47ee1f2c53f18ad1e4",
        "af_heart.pt": "0ab5709b8ffab19bfd849cd11d98f75b60af7733253ad0d67b12382a102cb4ff",
    }
    for filename, expected in hashes.items():
        if sha(source / "_internal/models/kokoro" / filename) != expected:
            raise ValueError("Bundled model identity mismatch")
    if not (source / "_internal/licenses/THIRD_PARTY_NOTICES.md").is_file():
        raise ValueError("Missing distribution notices")
    source_files = sorted(p for p in source.rglob("*") if p.is_file())
    for path in source_files:
        if path.is_symlink() or path.suffix.lower() in {".sqlite", ".sqlite3", ".db", ".apk", ".gguf", ".jks", ".keystore"} or path.name.endswith(".saber.zip"):
            raise ValueError("Unexpected user data, key, retired model or linked asset")
    label = f"test.{args.test_number:03d}"
    stem = f"saber-Studio-v0.1.0-{label}-{commit[:7]}-windows-x64"
    artifact_dir = repo / "_manager/artifacts/studio/v0.1.0" / label
    release_dir = repo / "_manager/releases/studio/v0.1.0" / label
    if artifact_dir.exists() or release_dir.exists():
        raise FileExistsError("Never overwrite a candidate sequence")
    destination = artifact_dir / "SaberStudio"
    manifest = []
    destination.mkdir(parents=True)
    for path in source_files:
        relative = path.relative_to(source)
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        before = sha(path)
        shutil.copy2(path, target)
        if sha(target) != before:
            raise IOError("Copied candidate file differs")
        manifest.append({"path": relative.as_posix(), "bytes": target.stat().st_size, "sha256": before})
    manifest_path = artifact_dir / "FILE_HASHES.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
    artifact = {"version": "0.1.0", "candidate": label, "sourceCommit": commit, "platform": "windows-x64",
                "archivedUtc": datetime.now(timezone.utc).isoformat(), "directoryName": "SaberStudio", "label": stem,
                "files": len(manifest), "sizeBytes": sum(item["bytes"] for item in manifest),
                "entrypoint": str(destination / "SaberStudio.exe"), "exeSha256": sha(executable),
                "fileManifestSha256": sha(manifest_path), "modelRevision": "f3ff3571791e39611d31c381e3a41a3af07b4987",
                "modelHashes": hashes, "pythonBundled": True, "vocabularyBundled": False,
                "status": "candidate; see RELEASE.md for runtime, long-document and user evidence"}
    release_dir.mkdir(parents=True)
    (release_dir / "ARTIFACT.json").write_text(json.dumps(artifact, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"entrypoint": artifact["entrypoint"], "files": artifact["files"],
                      "bytes": artifact["sizeBytes"], "manifestSha256": artifact["fileManifestSha256"]}))


if __name__ == "__main__":
    main()
