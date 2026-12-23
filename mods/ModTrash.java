package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.zip.CRC32;

/** Each bin owns a manifest and a flat set of scanner members. Display paths never become filenames. */
final class ModTrash {
    private ModTrash() {}
    private static final int MAGIC = 0x4d545201;
    private static final int MAX_INDEX = 16 * 1024 * 1024;
    private static final LinkOption NOFOLLOW = LinkOption.NOFOLLOW_LINKS;

    private static final class Item {
        final String name;
        final boolean inAddons, enabled;
        final List<String> members = new ArrayList<>();

        Item(String name, boolean inAddons, boolean enabled) {
            this.name = name;
            this.inAddons = inAddons;
            this.enabled = enabled;
        }

        File origin(File content) {
            return inAddons ? L4d2Addons.addonsRoot(content) : L4d2Addons.disabledRoot(content);
        }
    }

    static final class Bin {
        final String path;
        final int count;
        final long size, created;
        final byte[] metadata;
        final List<String> keys;
        private final File dir, files, index;
        private final List<Item> items;
        private final long fingerprint;

        private Bin(File dir, String path, long created, long size, long fingerprint,
                    byte[] metadata, List<Item> items) {
            this.dir = dir;
            this.files = new File(dir, "files");
            this.index = new File(dir, "index.bin");
            this.path = path;
            this.created = created;
            this.size = size;
            this.fingerprint = fingerprint;
            this.metadata = metadata;
            this.items = items;
            count = items.size();
            List<String> names = new ArrayList<>();
            for (Item item : items) names.add(item.name.toLowerCase(Locale.ROOT));
            keys = Collections.unmodifiableList(names);
        }
    }

    private static void require(boolean ok, String reason) throws IOException {
        if (!ok) throw new IOException(reason);
    }

    private static void directory(File dir) throws IOException {
        require(Files.isDirectory(dir.toPath(), NOFOLLOW), "目录异常或为链接：" + dir.getName());
    }

    private static File root(File content) throws IOException {
        directory(content);
        File game = L4d2Addons.addonsRoot(content).getParentFile();
        directory(game);
        File root = new File(game, ".mod-trash");
        if (!Files.notExists(root.toPath(), NOFOLLOW)) directory(root);
        return root;
    }

    private static String name(String value) throws IOException {
        require(!value.isEmpty() && !value.equals(".") && !value.equals("..")
                && value.indexOf('/') < 0 && value.indexOf('\\') < 0 && value.indexOf(':') < 0
                && value.indexOf('\0') < 0, "模组文件名无效");
        return value;
    }

    private static File[] children(File dir) throws IOException {
        directory(dir);
        File[] files = dir.listFiles();
        require(files != null, "无法读取目录：" + dir.getName());
        Arrays.sort(files);
        return files;
    }

    // Track names, types, sizes and file timestamps without reading gigabytes of VPK data.
    // Keep an exact postorder deletion plan: purge never recursively deletes unlisted files.
    private static final class Snapshot {
        final CRC32 crc = new CRC32();
        final List<File> order = new ArrayList<>();
        long size;

        void visit(File file, int depth) throws IOException {
            require(depth < 128, "模组文件目录过深");
            BasicFileAttributes info = Files.readAttributes(file.toPath(), BasicFileAttributes.class, NOFOLLOW);
            require(info.isRegularFile() || info.isDirectory(), "模组含链接或特殊文件：" + file.getName());
            crc.update(file.getName().getBytes(StandardCharsets.UTF_8));
            crc.update(0);
            if (info.isDirectory()) {
                crc.update(1);
                for (File child : children(file)) visit(child, depth + 1);
                crc.update(0);
            } else {
                crc.update(2);
                crc.update(ByteBuffer.allocate(16).putLong(info.size())
                        .putLong(info.lastModifiedTime().toMillis()).array());
                size += info.size();
            }
            order.add(file);
        }
    }

    private static Snapshot scan(File content, List<Item> items, File files) throws IOException {
        Snapshot result = new Snapshot();
        Set<String> unique = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (files != null) directory(files);
        for (Item item : items) {
            File source = files == null ? item.origin(content) : files;
            directory(source);
            require(item.members.contains(item.name), "回收站缺少模组主文件");
            for (String member : item.members) {
                require(unique.add(name(member)), "模组成员重名：" + member);
                result.visit(new File(source, member), 0);
            }
        }
        if (files != null) require(children(files).length == unique.size(), "回收站含额外文件");
        return result;
    }

    private static void verify(Bin bin, Snapshot snapshot) throws IOException {
        require(bin.size == snapshot.size && bin.fingerprint == snapshot.crc.getValue(),
                "模组文件已变化，请检查回收站");
    }

    private static byte[] encode(Bin b) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeUTF(b.dir.getName());
        out.writeUTF(b.path);
        out.writeLong(b.created);
        out.writeLong(b.size);
        out.writeLong(b.fingerprint);
        out.writeInt(b.metadata.length);
        out.write(b.metadata);
        out.writeInt(b.count);
        for (Item item : b.items) {
            out.writeUTF(item.name);
            out.writeBoolean(item.inAddons);
            out.writeBoolean(item.enabled);
            out.writeInt(item.members.size());
            for (String member : item.members) out.writeUTF(member);
        }
        require(bytes.size() <= MAX_INDEX - 4, "回收站索引过大");
        CRC32 crc = new CRC32();
        crc.update(bytes.toByteArray());
        out.writeInt((int) crc.getValue());
        return bytes.toByteArray();
    }

    private static Bin read(File dir) throws IOException {
        require(dir.getName().matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"), "未知回收站目录");
        require(children(dir).length == 2, "回收站目录有缺失或额外文件");
        directory(new File(dir, "files"));
        File index = new File(dir, "index.bin");
        require(Files.isRegularFile(index.toPath(), NOFOLLOW) && index.length() <= MAX_INDEX,
                "回收站索引异常");
        byte[] data = Files.readAllBytes(index.toPath());
        require(data.length >= 4, "回收站索引不完整");
        CRC32 crc = new CRC32();
        crc.update(data, 0, data.length - 4);
        require((int) crc.getValue() == ByteBuffer.wrap(data).getInt(data.length - 4), "回收站索引校验失败");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, data.length - 4));
        require(in.readInt() == MAGIC && in.readUTF().equals(dir.getName()), "回收站索引不匹配");
        String path = in.readUTF();
        long created = in.readLong(), size = in.readLong(), fingerprint = in.readLong();
        int length = in.readInt();
        require(length >= 0 && length <= in.available(), "回收站分类数据异常");
        byte[] metadata = new byte[length];
        in.readFully(metadata);
        List<Item> items = new ArrayList<>();
        int count = in.readInt();
        require(count >= 0, "回收站数量无效");
        Set<String> unique = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 0; i < count; i++) {
            Item item = new Item(name(in.readUTF()), in.readBoolean(), in.readBoolean());
            int n = in.readInt();
            for (int j = 0; j < n; j++) {
                String member = name(in.readUTF());
                require(unique.add(member), "回收站成员重复");
                item.members.add(member);
            }
            require(item.members.contains(item.name), "回收站成员无效");
            items.add(item);
        }
        require(in.available() == 0, "回收站索引有额外数据");
        return new Bin(dir, path, created, size, fingerprint, metadata, items);
    }

    static List<Bin> list(File content) throws IOException {
        synchronized (ModBatch.class) {
            List<Bin> result = new ArrayList<>();
            File root = root(content);
            if (!Files.notExists(root.toPath(), NOFOLLOW))
                for (File dir : children(root)) result.add(read(dir));
            result.sort((a, b) -> Long.compare(b.created, a.created));
            return result;
        }
    }

    private static Snapshot validate(File content, Bin bin) throws IOException {
        require(root(content).equals(bin.dir.getParentFile())
                && Arrays.equals(encode(bin), encode(read(bin.dir))), "回收站已变化，请重新打开");
        Snapshot snapshot = scan(content, bin.items, bin.files);
        verify(bin, snapshot);
        return snapshot;
    }

    static Bin put(File content, File user, List<Addon> targets, String path, byte[] metadata)
            throws IOException {
        synchronized (ModBatch.class) {
            File root = root(content);
            byte[] flags = flags(user);
            ModBatch.Inventory current = new ModBatch.Inventory(content, user);
            List<Item> items = new ArrayList<>();
            for (Addon a : targets) {
                boolean on = L4d2Addons.addonsRoot(content).equals(a.file.getParentFile());
                Item item = new Item(name(a.entryName), on, a.enabled);
                require(item.origin(content).equals(a.file.getParentFile()), "模组不在当前游戏目录");
                Addon now = current.check(a, item.origin(content), a.enabled);
                current.checkDestination(now, on ? L4d2Addons.disabledRoot(content)
                        : L4d2Addons.addonsRoot(content));
                for (File f : now.members) item.members.add(name(f.getName()));
                items.add(item);
            }
            Snapshot snapshot = scan(content, items, null);
            File dir = new File(root, UUID.randomUUID().toString());
            Bin bin = new Bin(dir, path, System.currentTimeMillis(), snapshot.size,
                    snapshot.crc.getValue(), metadata.clone(), items);
            byte[] data = encode(bin);
            if (Files.notExists(root.toPath(), NOFOLLOW)) Files.createDirectory(root.toPath());
            directory(root);
            Files.createDirectory(dir.toPath());
            try {
                Files.createDirectory(bin.files.toPath());
                Files.write(bin.index.toPath(), data, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE);
                require(Arrays.equals(data, encode(read(dir))), "回收站索引保存失败");
                transfer(content, user, bin, false, flags);
                return bin;
            } catch (IOException | RuntimeException failure) {
                // Keep the manifest if any member could not be moved back.
                try {
                    Files.deleteIfExists(bin.files.toPath());
                    Files.deleteIfExists(bin.index.toPath());
                    Files.deleteIfExists(bin.dir.toPath());
                } catch (IOException | RuntimeException blocked) { failure.addSuppressed(blocked); }
                throw failure;
            }
        }
    }

    // Keep existing explicit 0/1 keys verbatim, including disabled mods physically in addons.
    private static byte[] flags(File user) throws IOException {
        if (user == null || Files.notExists(user.toPath(), NOFOLLOW)) return null;
        directory(user);
        return ModBatch.snapshot(new File(user, "addonlist.txt"));
    }

    static void restore(File content, File user, Bin bin) throws IOException {
        synchronized (ModBatch.class) {
            validate(content, bin);
            byte[] flags = flags(user);
            ModBatch.Inventory current = new ModBatch.Inventory(content, user);
            Set<String> occupied = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (Set<String> names : current.filenames.values()) occupied.addAll(names);
            for (Item item : bin.items) {
                String key = item.name.toLowerCase(Locale.ROOT);
                require(!current.entries.containsKey(key), "已有同名模组：" + item.name);
                for (File dir : current.filenames.keySet()) current.checkDestination(key, dir);
                for (String member : item.members)
                    require(!occupied.contains(member), "已有同名文件：" + member);
            }
            for (Item item : bin.items) {
                File dir = item.origin(content);
                if (Files.notExists(dir.toPath(), NOFOLLOW)) Files.createDirectory(dir.toPath());
                directory(dir);
            }
            transfer(content, user, bin, true, flags);
        }
    }

    private static void move(File from, File to) throws IOException {
        directory(from.getParentFile());
        directory(to.getParentFile());
        require(!Files.isSymbolicLink(from.toPath()) && Files.notExists(to.toPath(), NOFOLLOW),
                "文件已变化或重名：" + from.getName());
        Files.move(from.toPath(), to.toPath());
    }

    private static void transfer(File content, File user, Bin bin, boolean restore, byte[] flags)
            throws IOException {
        List<File[]> moved = new ArrayList<>();
        try {
            for (Item item : bin.items) {
                for (String member : item.members) {
                    File original = new File(item.origin(content), member);
                    File saved = new File(bin.files, member);
                    File from = restore ? saved : original, to = restore ? original : saved;
                    move(from, to);
                    moved.add(new File[]{from, to});
                }
            }
            ModBatch.Inventory after = new ModBatch.Inventory(content, user);
            require(Arrays.equals(flags, flags(user)), "启用清单已被其他操作修改");
            for (Item item : bin.items) {
                Addon a = after.entries.get(item.name.toLowerCase(Locale.ROOT));
                if (!restore) {
                    require(a == null, "模组仍在游戏目录：" + item.name);
                } else {
                    require(a != null && a.entryName.equals(item.name) && a.members.size() == item.members.size(),
                            "恢复后模组不完整：" + item.name);
                    after.check(a, item.origin(content), item.enabled);
                    for (File f : a.members)
                        require(item.members.contains(f.getName()), "恢复后附件不匹配：" + f.getName());
                }
            }
            if (restore) {
                verify(bin, scan(content, bin.items, null));
                finish(bin);
            } else validate(content, bin);
        } catch (IOException | RuntimeException failure) {
            boolean complete = true;
            for (int i = moved.size() - 1; i >= 0; i--) {
                File[] pair = moved.get(i);
                try { move(pair[1], pair[0]); }
                catch (IOException | RuntimeException undo) {
                    complete = false;
                    failure.addSuppressed(undo);
                }
            }
            String reason = complete ? "回收站操作失败：" : "回退不完整，请检查 " + bin.dir + "：";
            throw new IOException(reason + failure.getMessage(), failure);
        }
    }

    private static void finish(Bin bin) throws IOException {
        require(children(bin.files).length == 0, "回收站内仍有文件");
        Files.delete(bin.index.toPath());
        // The transaction has committed. Only empty directories can be removed now.
        try {
            Files.delete(bin.files.toPath());
            Files.delete(bin.dir.toPath());
        } catch (IOException | SecurityException ignored) { }
    }

    static void purge(File content, Bin bin) throws IOException {
        synchronized (ModBatch.class) {
            Snapshot snapshot = validate(content, bin);
            try {
                for (File file : snapshot.order) Files.delete(file.toPath());
                finish(bin);
            } catch (IOException | RuntimeException failure) {
                throw new IOException("永久清理未完成，部分文件可能已删除，请检查 " + bin.dir, failure);
            }
        }
    }
}
