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


def dex_classes(dex):
    """Read only class definitions. References to SDL and launcher classes are expected."""
    def word(offset):
        return struct.unpack_from("<I", dex, offset)[0]

    result = set()
    strings, types, definitions = word(60), word(68), word(100)
    for i in range(word(96)):
        type_index = word(definitions + 32 * i)
        string_index = word(types + 4 * type_index)
        pos = word(strings + 4 * string_index)
        while dex[pos] & 128:
            pos += 1
        result.add(dex[pos + 1:dex.index(b"\0", pos + 1)].decode("ascii"))
    return result


def check_gyro_classes(classes):
    required = {f"Lcom/sourceandroid/Gyro{name};" for name in ("Config", "Motion", "Game", "Settings")}
    required.add("Lorg/libsdl/app/GyroMouse;")
    if not required.issubset(classes):
        raise ValueError("Missing gyro class definitions")
    for cls in classes:
        if cls not in required and cls.split("$", 1)[0] + ";" not in required:
            raise ValueError("Unexpected test or stub in gyro DEX: " + cls)


def check_feature_classes(classes):
    mods = {f"Lcom/sourceandroid/Mod{name};" for name in ("Tree", "Batch", "Folders", "Transfer", "Notes", "Conflicts", "Trash", "Recovery", "Times", "ConflictView")}
    mods |= {f"Lcom/sourceandroid/{s};" for s in ("LanHub", "LanMapPicker", "LanMaps", "LanRoom", "LanNetwork")}
    if not mods.issubset(classes):
        raise ValueError("Missing mod manager class definitions")
    check_gyro_classes({cls for cls in classes if cls not in mods and cls.split("$", 1)[0] + ";" not in mods})


def verify(original, localized):
    abi = build.APK_HASHES.get(build.sha256(original))
    if not abi:
        raise ValueError("Unknown input APK")
    with ZipFile(localized) as z:
        dex = z.read("classes.dex")
        table = z.read("resources.arsc")
        route = z.read("classes7.dex")
        gyro = z.read("classes8.dex")
        if f"lib/{abi}/libengine.so" not in z.namelist():
            raise ValueError("Wrong ABI")
    pool = dex_strings(dex)
    helpers = dex_strings(route)
    gyro_pool = dex_strings(gyro)
    for cls in ("GyroGame", "GyroSettings", "LanHub"):
        ref = f"Lcom/sourceandroid/{cls};".encode()
        if ref not in pool or ref not in gyro_pool:
            raise ValueError("Missing gyro entry point " + cls)
    for s in ("陀螺仪瞄准", "按住开镜键", "静置校准", "onNativeMouse", "inRelativeMode",
              "Lorg/libsdl/app/GyroMouse;", "Lcom/sourceandroid/GyroMotion;"):
        if s.encode() not in gyro_pool:
            raise ValueError("Missing gyro literal " + s)
    if "联机合作".encode() not in pool or "联机合作".encode() not in gyro_pool:
        raise ValueError("Missing unified co-op entry")
    if "异地联机".encode() in gyro_pool or b"Lcom/sourceandroid/LanGame;" in gyro_pool:
        raise ValueError("Retired co-op entry present")
    check_feature_classes(dex_classes(gyro))
    if b"Lcom/sourceandroid/ModFolders;" not in pool or "模组分类".encode() not in gyro_pool:
        raise ValueError("Missing mod manager entry point")
    for label in ("冲突检查", "自定义名称", "备注", "回收站", "移入回收站", "永久删除", "彻底删除"):
        if label.encode() not in gyro_pool:
            raise ValueError("Missing mod action " + label)
    if int.from_bytes(dex[88:92], "little") > 65536:
        raise ValueError("Primary DEX method overflow")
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
    build.verify_archive(original, localized, {"classes.dex": dex, "classes7.dex": route,
                                               "classes8.dex": gyro, "resources.arsc": table})
    print(f"{abi}: {len(data['dex'])} DEX translations and "
          f"{len(data['resources'])} resources found. Other entries match.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("localized", type=Path)
    args = parser.parse_args()
    verify(args.original, args.localized)
