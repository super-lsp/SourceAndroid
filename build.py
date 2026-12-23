"""Build a locally signed SourceAndroid 0.1.9 launcher with the zh-CN patch."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZIP_STORED, ZipFile, ZipInfo

import route_patch
import gyro_patch

# SHA-256 published with GitHub release assets, verified before using either file.
APK_HASHES = {
    "ea52a0b2dffc032170d380110b1eb2bd8d348a8c7269954515185421c9972fbf": "arm64-v8a",
    "5041919e1a1d57c9fedce0feb5037f25011845aae6ee2d310575dc9b85a494fc": "armeabi-v7a",
}
APKTOOL_SHA = "dbf930b076c6b9be08d57c449cacefc3bdd6b71ebd59b3066fc0e1f5b14f9423"
LITERAL = re.compile(r'^([ \t]+const-string(?:/jumbo)? [vp]\d+, )"(.*)"$', re.M)
FORMAT = re.compile(r"%(?:\d+\$)?(?:\d+)?(?:\.\d+)?[A-Za-z%]|%")
SIGNATURE = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))", re.I)


def sha256(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def check_format(src, dst):
    if not isinstance(dst, str) or not dst or "\0" in dst:
        raise ValueError(f"Invalid translation for {src!r}")
    if FORMAT.findall(src) != FORMAT.findall(dst):
        raise ValueError(f"Format mismatch: {src!r} -> {dst!r}")


def read_dictionary(path):
    def unique(pairs):
        obj = {}
        for key, value in pairs:
            if key in obj:
                raise ValueError(f"Duplicate key: {key!r}")
            obj[key] = value
        return obj

    data = json.loads(path.read_text("utf-8-sig"), object_pairs_hook=unique)
    if set(data) - {"dex", "resources", "overrides"} or not data.get("dex") or not data.get("resources"):
        raise ValueError("Expected dex and resources, with optional overrides")
    return data


def check_literal(key, value):
    check_format(key, value)
    if not re.fullmatch(r'(?:[^"\\\r\n]|\\(?:["\\nrtbf\']|u[0-9a-fA-F]{4}))*', value):
        raise ValueError(f"Bad smali escaping: {key!r}")


def patch_smali(decoded, changes, overrides):
    """Match the original instruction once. Leave annotations, fields and other packages alone."""
    counts = dict.fromkeys(changes, 0)
    unused = set()
    for key, value in changes.items():
        check_literal(key, value)
    for key, by_class in overrides.items():
        if key not in changes or not isinstance(by_class, dict):
            raise ValueError(f"Invalid override for {key!r}")
        for name, value in by_class.items():
            check_literal(key, value)
            unused.add((key, name))

    def replace(match):
        text = match[2]
        if text not in changes:
            return match[0]
        value = overrides.get(text, {}).get(path.name, changes[text])
        unused.discard((text, path.name))
        if value != text:
            counts[text] += 1
        return f'{match[1]}"{value}"'

    for path in (decoded / "smali/com/sourceandroid").rglob("*.smali"):
        source = path.read_text("utf-8")
        patched = LITERAL.sub(replace, source)
        if patched != source:
            path.write_text(patched, encoding="utf-8", newline="\n")
    missing = [key for key, count in counts.items() if count == 0]
    if missing or unused:
        raise ValueError(f"Unmatched dex entries: {missing!r}, unmatched overrides: {unused!r}")
    return counts


def resource_mapping(xml, changes):
    strings = {node.attrib["name"]: node.text for node in ET.parse(xml).findall("string")}
    mapping = {}
    for key, value in changes.items():
        if key not in strings or not (key == "app_name" or key.startswith("updates_")):
            raise ValueError(f"Unexpected resource: {key!r}")
        src = strings[key]
        if src.startswith('"') and src.endswith('"'):
            src = src[1:-1]  # Apktool quotes the multiline release notes.
        check_format(src, value)
        if src in mapping:
            raise ValueError(f"Shared resource value: {src!r}")
        mapping[src] = value
    return mapping


def pool_entry(value):
    def length(n):
        if n > 0x7fff:
            raise ValueError("String too long")
        return bytes([n]) if n < 128 else struct.pack(">H", n | 0x8000)

    raw = value.encode("utf-8")
    return length(len(value.encode("utf-16le")) // 2) + length(len(raw)) + raw + b"\0"


def patch_pool(table, changes):
    """Only rebuild the unstyled UTF-8 global pool. Preserve all resource IDs and res/* paths."""
    kind, base, size = struct.unpack_from("<HHI", table)
    pool, hdr, old_size, count, styles, flags, start, style_off = struct.unpack_from(
        "<HHI5I", table, base)
    if ((kind, base, size) != (2, 12, len(table)) or
            (pool, hdr, styles, flags, start, style_off) != (1, 28, 0, 0x100, 28 + 4 * count, 0)):
        raise ValueError("Unexpected resources.arsc layout")
    offsets = struct.unpack_from(f"<{count}I", table, base + hdr)
    patch = {pool_entry(src): pool_entry(dst) for src, dst in changes.items()}
    out = bytearray(table[:base + start])
    for i, pos in enumerate(offsets):
        lo = base + start + pos
        hi = base + start + offsets[i + 1] if i + 1 < count else base + old_size
        # The last entry is padded to a four-byte boundary.
        entry = table[lo:hi].rstrip(b"\0") + b"\0"
        struct.pack_into("<I", out, base + hdr + i * 4, len(out) - base - start)
        out.extend(patch.pop(entry, entry))
    if patch:
        raise ValueError(f"{len(patch)} unmatched string pool entries")
    out.extend(b"\0" * (-len(out) % 4))
    struct.pack_into("<I", out, base + 4, len(out) - base)
    out.extend(table[base + old_size:])
    struct.pack_into("<I", out, 4, len(out))
    return bytes(out)


def repack(original, target, changes):
    with ZipFile(original) as src, ZipFile(target, "x") as dst:
        for info in src.infolist():
            name = info.filename
            if SIGNATURE.fullmatch(name):
                continue
            payload = changes[name] if name in changes else src.read(info)
            dst.writestr(info, payload)
        for name in ("classes7.dex", "classes8.dex"):
            if name in changes:
                if name in src.namelist():
                    raise ValueError(f"{name} conflicts with upstream")
                dst.writestr(ZipInfo(name), changes[name])


def verify_archive(original, signed, changes):
    with ZipFile(original) as src, ZipFile(signed) as dst:
        expected = {n for n in src.namelist() if not SIGNATURE.fullmatch(n)}
        expected.update({"classes7.dex", "classes8.dex"}.intersection(changes))
        if set(dst.namelist()) != expected or len(dst.namelist()) != len(expected):
            raise ValueError("APK file list changed")
        for name in expected:
            compression = ZIP_STORED if name in ("classes7.dex", "classes8.dex") else src.getinfo(name).compress_type
            if (compression != dst.getinfo(name).compress_type or
                    dst.read(name) != (changes[name] if name in changes else src.read(name))):
                raise ValueError(f"APK entry mismatch: {name}")


def localize(apk, apktool, tmp, data, build_tools):
    # Apktool only needs the primary dex, manifest and resources. Never decode the engine.
    mini, decoded, rebuilt = tmp / "mini.apk", tmp / "decoded", tmp / "rebuilt.apk"
    with ZipFile(apk) as src, ZipFile(mini, "x") as dst:
        for name in src.namelist():
            if name in {"AndroidManifest.xml", "resources.arsc", "classes.dex"} or name.startswith("res/"):
                dst.writestr(name, src.read(name))
        table = src.read("resources.arsc")
    tool = ["java", "-Dfile.encoding=UTF-8", "-jar", apktool]
    frames = ["-p", tmp / "framework"]
    subprocess.run([*tool, "d", mini, "-o", decoded, *frames], check=True)
    counts = patch_smali(decoded, data["dex"], data.get("overrides", {}))
    route_dex = route_patch.install(decoded, tmp, build_tools)
    gyro_dex = gyro_patch.install(decoded, tmp, build_tools)
    mapping = resource_mapping(decoded / "res/values/strings.xml", data["resources"])
    patched_table = patch_pool(table, mapping)
    print(f"Matched {len(counts)} literals at {sum(counts.values())} sites, {len(mapping)} resources",
          flush=True)
    subprocess.run([*tool, "b", decoded, "-o", rebuilt, *frames], check=True)
    with ZipFile(rebuilt) as built:
        dex = built.read("classes.dex")
    return {"classes.dex": dex, "classes7.dex": route_dex,
            "classes8.dex": gyro_dex, "resources.arsc": patched_table}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("apk", "apktool", "build-tools", "ks", "out"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--alias", required=True)
    args = parser.parse_args()
    if args.out.exists() or args.out.suffix.lower() != ".apk":
        parser.error("--out must be a new .apk path")
    abi = APK_HASHES.get(sha256(args.apk))
    if not abi or sha256(args.apktool) != APKTOOL_SHA:
        parser.error("Use the original SourceAndroid 0.1.9 release and Apktool 3.0.3 (SHA-256 mismatch)")
    password = os.environ.pop("SA_KS_PASS", "")
    if not args.ks.is_file() or not password:
        parser.error("Provide a keystore and set SA_KS_PASS")
    data = read_dictionary(Path(__file__).with_name("zh-CN.json"))
    align = args.build_tools / ("zipalign.exe" if os.name == "nt" else "zipalign")
    signer = ["java", "-jar", args.build_tools / "lib/apksigner.jar"]
    subprocess.run([*signer, "verify", args.apk], check=True)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="sa-", dir=args.out.parent) as work:
        tmp = Path(work)
        unsigned, aligned, signed = (tmp / f"{step}.apk" for step in ("unsigned", "aligned", "signed"))
        changes = localize(args.apk, args.apktool, tmp, data, args.build_tools)
        repack(args.apk, unsigned, changes)
        subprocess.run([align, "-P", "16", "4", unsigned, aligned], check=True)
        subprocess.run([*signer, "sign", "--ks", args.ks, "--ks-key-alias", args.alias,
                        "--ks-pass", "env:SA_KS_PASS", "--key-pass", "env:SA_KS_PASS",
                        "--v1-signing-enabled", "false", "--v4-signing-enabled", "false",
                        "--out", signed, aligned], check=True, env={**os.environ, "SA_KS_PASS": password})
        subprocess.run([*signer, "verify", "--verbose", "--print-certs", signed], check=True)
        subprocess.run([align, "-c", "-P", "16", "4", signed], check=True)
        verify_archive(args.apk, signed, changes)
        signed.rename(args.out)
    print(f"{abi} {sha256(args.out)}  {args.out}")


if __name__ == "__main__":
    main()
