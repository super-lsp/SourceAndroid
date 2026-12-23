package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Read only VPK directories. Never extract files or open resource payloads. */
final class ModConflicts {
    private ModConflicts() {}

    static final class Hit {
        final String path;
        final List<String> keys;

        Hit(String path, List<String> keys) {
            this.path = path;
            this.keys = Collections.unmodifiableList(keys);
        }
    }

    static final class Result {
        final int scanned, identical, ignored;
        final List<Hit> hits;
        final List<String> warnings;

        Result(int scanned, int identical, int ignored, List<Hit> hits, List<String> warnings) {
            this.scanned = scanned;
            this.identical = identical;
            this.ignored = ignored;
            this.hits = Collections.unmodifiableList(hits);
            this.warnings = Collections.unmodifiableList(warnings);
        }
    }

    private static final Set<String> SHARED = new HashSet<>(Arrays.asList(
            "addoninfo.txt", "addoninfo.jpg", "addonimage.jpg", "addonimage.png", "addonimage.vtf",
            "sound/sound.cache", "scripts/vscripts/mapspawn_addon.nut",
            "scripts/vscripts/scriptedmode_addon.nut", "scripts/vscripts/response_testbed_addon.nut",
            "scripts/vscripts/director_base_addon.nut"));

    // Cap both the wire format and expanded paths (one long directory may be reused many times).
    private static final int MAX_TREE = 12 * 1024 * 1024;
    private static final int MAX_PATH = 1024;
    private static final int MAX_ENTRIES = 150000;
    private static final int MAX_CHARS = 8 * 1024 * 1024;

    private static final class Entry {
        final String key;
        final int crc;
        final long size;
        List<String> owners;
        boolean different;

        Entry(String key, int crc, long size) {
            this.key = key;
            this.crc = crc;
            this.size = size;
        }

        void add(Entry other) {
            if (owners == null) {
                owners = new ArrayList<>(2);
                owners.add(key);
            }
            owners.add(other.key);
            different |= crc != other.crc || size != other.size;
        }
    }

    // Callers include proposed additions even if the current state is disabled.
    static Result scan(List<Addon> addons, Set<String> focus) {
        Map<String, Entry> index = new TreeMap<>();
        Set<String> seen = new HashSet<>();
        List<String> warnings = new ArrayList<>();
        int scanned = 0, entries = 0, chars = 0;
        for (Addon a : addons) {
            String key = a.entryName.toLowerCase(Locale.ROOT);
            try {
                if (!seen.add(key)) throw new IOException("模组文件名重复");
                if (a.file.isDirectory()) throw new IOException("暂不支持目录模组");
                if (!key.endsWith(".vpk") || !Files.isRegularFile(a.file.toPath(), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("VPK 文件缺失或不可读取");
                // A failed parse must never leave partial conflicts in the index.
                Map<String, Entry> pack = read(a, key, MAX_ENTRIES - entries, MAX_CHARS - chars);
                for (Map.Entry<String, Entry> item : pack.entrySet()) {
                    String path = item.getKey();
                    chars += path.length();
                    Entry existing = index.putIfAbsent(path, item.getValue());
                    if (existing != null) existing.add(item.getValue());
                }
                entries += pack.size();
                scanned++;
            } catch (IOException | RuntimeException error) {
                String reason = error.getMessage();
                warnings.add(a.entryName + "：" + (reason == null ? "VPK 目录损坏或不完整" : reason));
            }
        }
        List<Hit> hits = new ArrayList<>();
        int identical = 0, ignored = 0;
        for (Map.Entry<String, Entry> item : index.entrySet()) {
            Entry entry = item.getValue();
            if (entry.owners == null || (!focus.isEmpty() && Collections.disjoint(focus, entry.owners)))
                continue;
            if (SHARED.contains(item.getKey())) ignored++;
            else if (!entry.different) identical++;
            else hits.add(new Hit(item.getKey(), entry.owners));
        }
        return new Result(scanned, identical, ignored, hits, warnings);
    }

    private static long uint(RandomAccessFile in) throws IOException {
        return Integer.reverseBytes(in.readInt()) & 0xffffffffL;
    }

    private static Map<String, Entry> read(Addon a, String key, int entries, int chars)
            throws IOException {
        ByteBuffer tree;
        long data;
        try (RandomAccessFile in = new RandomAccessFile(a.file, "r")) {
            if (uint(in) != 0x55aa1234) throw new IOException("无效的 VPK 标识");
            long version = uint(in);
            if (version != 1 && version != 2) throw new IOException("不支持 VPK 版本 " + version);
            long length = uint(in);
            if (length == 0 || length > MAX_TREE) throw new IOException("VPK 目录为空或超过 12 MiB");
            data = in.length() - 12 - length;
            if (version == 2) {
                data = uint(in);
                long end = 28 + length + data + uint(in) + uint(in) + uint(in);
                if (end != in.length()) throw new IOException("VPK 分区长度异常");
            }
            if (data < 0) throw new IOException("VPK 目录不完整");
            tree = ByteBuffer.allocate((int) length).order(ByteOrder.LITTLE_ENDIAN);
            in.readFully(tree.array());
        }
        Map<Integer, Long> parts = new HashMap<>();
        Map<String, Entry> pack = new HashMap<>();
        for (String ext = token(tree); !ext.isEmpty(); ext = token(tree)) {
            for (String dir = token(tree); !dir.isEmpty(); dir = token(tree)) {
                for (String name = token(tree); !name.isEmpty(); name = token(tree)) {
                    String path = path(dir, name, ext);
                    chars -= path.length();
                    if (pack.size() >= entries || chars < 0)
                        throw new IOException("超出扫描容量，请减少模组数量");
                    if (tree.remaining() < 18) throw new IOException("VPK 目录项不完整");
                    int crc = tree.getInt();
                    int preload = tree.getShort() & 0xffff;
                    int part = tree.getShort() & 0xffff;
                    long offset = tree.getInt() & 0xffffffffL;
                    long size = tree.getInt() & 0xffffffffL;
                    if (tree.getShort() != -1 || preload > tree.remaining())
                        throw new IOException("VPK 目录项或预载长度异常");
                    tree.position(tree.position() + preload);
                    long available = part == 0x7fff ? data : partSize(a, key, part, parts);
                    if (offset + size > available) throw new IOException("资源超出文件或分卷边界");
                    if (pack.put(path, new Entry(key, crc, size + preload)) != null)
                        throw new IOException("VPK 内资源路径重复");
                }
            }
        }
        if (tree.hasRemaining()) throw new IOException("VPK 目录末尾异常");
        return pack;
    }

    private static long partSize(Addon a, String key, int part, Map<Integer, Long> parts)
            throws IOException {
        Long known = parts.get(part);
        if (known != null) return known;
        if (part > 999 || !key.endsWith("_dir.vpk")) throw new IOException("分卷索引或包名异常");
        String name = key.substring(0, key.length() - 8) + String.format(Locale.ROOT, "_%03d.vpk", part);
        File found = null;
        for (File file : a.members) {
            if (file.getName().toLowerCase(Locale.ROOT).equals(name)
                    && file.getAbsoluteFile().getParentFile().equals(a.file.getAbsoluteFile().getParentFile())) {
                if (found != null) throw new IOException("分卷重名 " + name);
                found = file;
            }
        }
        if (found == null || !Files.isRegularFile(found.toPath(), LinkOption.NOFOLLOW_LINKS)
                || !found.canRead()) throw new IOException("分卷缺失或不可读 " + name);
        long size = Files.size(found.toPath());
        parts.put(part, size);
        return size;
    }

    private static String token(ByteBuffer tree) throws IOException {
        int start = tree.position();
        while (tree.hasRemaining()) {
            if (tree.get() == 0) {
                int length = tree.position() - start - 1;
                if (length == 0) return "";
                ByteBuffer bytes = ByteBuffer.wrap(tree.array(), start, length);
                try {
                    return StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
                } catch (CharacterCodingException invalid) {
                    // Older Chinese map packs can contain GBK names alongside UTF-8.
                    bytes.position(start);
                    try {
                        return Charset.forName("GBK").newDecoder().decode(bytes).toString();
                    } catch (CharacterCodingException badName) {
                        throw new IOException("VPK 路径编码无效", badName);
                    }
                }
            }
            if (tree.position() - start > MAX_PATH) throw new IOException("VPK 路径过长");
        }
        throw new IOException("VPK 路径或目录缺少结束符");
    }

    private static String path(String dir, String name, String ext) throws IOException {
        String value = ((" ".equals(dir) ? "" : dir + "/") + name + (" ".equals(ext) ? "" : "." + ext))
                .replace('\\', '/').toLowerCase(Locale.ROOT);
        if (value.length() > MAX_PATH || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                || ext.indexOf('/') >= 0 || ext.indexOf('\\') >= 0)
            throw new IOException("VPK 路径格式异常");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ':' || Character.isISOControl(c) || c == '\u2028' || c == '\u2029'
                    || (c >= '\u202a' && c <= '\u202e') || (c >= '\u2066' && c <= '\u2069'))
                throw new IOException("VPK 路径含非法字符");
        }
        for (String component : value.split("/", -1)) {
            if (component.isEmpty() || component.equals(".") || component.equals(".."))
                throw new IOException("VPK 路径异常");
        }
        return value;
    }
}
