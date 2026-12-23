"""Read the signed APK back independently of the patcher's working directory."""
import argparse
import json
import struct
from pathlib import Path
from zipfile import ZipFile

import build


def dex_strings(dex):
    count, base = struct.unpack_from("<II", dex, 56)
    values = set()
    for (pos,) in struct.iter_unpack("<I", dex[base:base + count * 4]):
        while dex[pos] & 128:
            pos += 1
        pos += 1
        values.add(dex[pos:dex.index(b"\0", pos)])
    return values


def verify(original, localized):
    abi = build.APK_HASHES.get(build.sha256(original))
    if not abi:
        raise ValueError("Unknown input APK")
    with ZipFile(localized) as z:
        dex = z.read("classes.dex")
        table = z.read("resources.arsc")
        route = z.read("classes7.dex")
        if f"lib/{abi}/libengine.so" not in z.namelist():
            raise ValueError("Wrong ABI")
    pool = dex_strings(dex)
    helpers = dex_strings(route)
    for cls in ("RoutePolicy", "RouteStats", "RouteBridge"):
        name = f"Lcom/sourceandroid/route/{cls};".encode()
        if name not in helpers or (cls == "RouteBridge" and name not in pool):
            raise ValueError(f"Missing routing helper or entry point: {cls}")
    if any(name.startswith(b"Lcom/sourceandroid/route/") and b"Test" in name for name in helpers):
        raise ValueError("Test classes leaked into the APK")
    for value in ["设置与工具", "显示与控制", "玩家名称", "局域网合作", "从 Steam 下载",
                  "模组管理", "按键布局", "换弹", "重新加载", "schinese", "left4dead2",
                  "Left 4 Dead 2", "c1m1_hotel", "c14m2_lighthouse", "waiting", "-language"]:
        if value.encode() not in pool:
            raise ValueError(f"Missing DEX literal: {value!r}")
    for key in [b"Settings & tools", b"Player name", b"Check the base game, shaders, DLC and update."]:
        if key in pool:
            raise ValueError(f"Untranslated: {key!r}")
    data = build.read_dictionary(Path(__file__).with_name("zh-CN.json"))
    for value in data["dex"].values():
        # The dictionary uses smali escape sequences for line breaks.
        if json.loads('"' + value + '"').encode() not in pool:
            raise ValueError(f"Translation missing in DEX: {value!r}")
    for value in data["resources"].values():
        if build.pool_entry(value) not in table:
            raise ValueError(f"Translation missing in resources: {value!r}")
    build.verify_archive(original, localized, {"classes.dex": dex, "classes7.dex": route, "resources.arsc": table})
    print(f"{abi}: {len(data['dex'])} DEX translations and "
          f"{len(data['resources'])} resources found. Other entries match.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("localized", type=Path)
    args = parser.parse_args()
    verify(args.original, args.localized)
