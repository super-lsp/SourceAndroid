"""Build and check both 0.1.9 launchers using user-supplied inputs and a local signing key."""
import argparse
import getpass
import os
from pathlib import Path
import subprocess
import sys

import build

ROOT = Path(__file__).resolve().parent
BASE = "Left4Dead2Android-0.1.9"
SOURCES = {"arm64-v8a": f"{BASE}.apk", "armeabi-v7a": f"{BASE}-armv7.apk"}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--inputs", type=Path, required=True, help="Directory with both original APKs and Apktool 3.0.3")
    p.add_argument("--build-tools", type=Path, required=True, help="Android SDK build-tools 35.0.0 directory")
    p.add_argument("--ks", type=Path, required=True, help="Local keystore outside the repository")
    p.add_argument("--alias", default="sourceandroid-zh")
    p.add_argument("--out", type=Path, required=True, help="Output directory outside the repository")
    a = p.parse_args()
    jar = a.inputs / "apktool_3.0.3.jar"
    if not a.ks.is_file() or not jar.is_file() or build.sha256(jar) != build.APKTOOL_SHA:
        p.error("Check keystore path and Apktool 3.0.3 SHA-256")
    for path in (a.ks, a.out):
        if path.resolve().is_relative_to(ROOT):
            p.error("Keep the signing key and APKs outside this checkout")
    outputs = {abi: a.out / f"{BASE}-community.8-test-{abi}.apk" for abi in SOURCES}
    for abi, name in SOURCES.items():
        if build.APK_HASHES.get(build.sha256(a.inputs / name)) != abi:
            p.error(f"Unexpected upstream APK: {name}")
        if outputs[abi].exists():
            p.error(f"Output already exists: {outputs[abi]}")
    subprocess.run([sys.executable, "-B", "-m", "unittest", "-v", "test_build", "test_route",
                    "test_gyro", "test_mods", "test_lan"], cwd=ROOT, check=True)
    password = os.environ.pop("SA_KS_PASS", "") or getpass.getpass("Local keystore password: ")
    if not password:
        p.error("A signing password is required")
    for abi, out in outputs.items():
        src = a.inputs / SOURCES[abi]
        subprocess.run([sys.executable, "-B", ROOT / "build.py", "--apk", src, "--apktool", jar,
                        "--build-tools", a.build_tools, "--ks", a.ks, "--alias", a.alias,
                        "--out", out], check=True, env={**os.environ, "SA_KS_PASS": password})
        subprocess.run([sys.executable, "-B", ROOT / "verify_zh.py", src, out], check=True)


if __name__ == "__main__":
    main()
