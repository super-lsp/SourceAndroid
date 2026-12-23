package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.CRC32;

public final class ModTimesTest {
    private static int checks;
    private static final long TIME = 1700000000000L;

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
        checks++;
    }

    private static File member(File dir, String name, int size, long mtime) throws IOException {
        File f = new File(dir, name);
        Files.write(f.toPath(), new byte[size]);
        Files.setLastModifiedTime(f.toPath(), FileTime.fromMillis(mtime));
        return f;
    }

    private static Addon addon(boolean enabled, File primary, File... members) {
        return new Addon(primary.getPath(), primary, Arrays.asList(members),
                primary.length(), enabled, false);
    }

    private static void history(File dir) throws IOException {
        ModTimes times = ModTimes.decode(null);
        ModTree tree = new ModTree();
        String old = tree.ensure("已有");
        File file = member(dir, "A.vpk", 5, TIME);
        Addon first = addon(true, file, file);
        times.observe(tree, Collections.singletonList(first), 10);
        times = ModTimes.decode(times.encode());
        check(times.created(old) == 0 && times.added("a.vpk") == 0 && times.updated("a.vpk") == 0,
                "No invented history on first scan");
        check(times.modified("A.VPK") == TIME && times.modified("missing") == 0, "Physical time");
        check(times.created("") == 0 && times.added(null) == 0 && times.updated("missing") == 0,
                "Unknown keys");
        String group = tree.ensure("已有/子分类");
        File main = member(dir, "B_dir.VPK", 9, TIME);
        File part = member(dir, "B_000.vpk", 7, TIME + 2000);
        File jpg = member(dir, ".B.jpg", 2, TIME + 4000);
        File json = member(dir, ".B.workshop.json", 2, TIME + 6000);
        Addon second = addon(true, main, main, part, jpg, json);
        String key = ModBatch.key(second);
        times.observe(tree, Arrays.asList(first, second), 20);
        check(times.created(group) == 20 && times.added(key) == 20 && times.updated(key) == 0,
                "New item and nested folder");
        check(times.modified(key) == TIME + 2000, "Newest VPK member only");
        tree.rename(group, "改名");
        tree.move(group, "");
        tree.assign(key, group);
        File off = Files.createDirectory(new File(dir, "addons_disabled").toPath()).toFile();
        File moved = Files.move(main.toPath(), new File(off, "b_dir.vpk").toPath()).toFile();
        File split = Files.move(part.toPath(), new File(off, "b_000.VPK").toPath()).toFile();
        member(dir, jpg.getName(), 3, TIME + 8000);
        member(dir, json.getName(), 3, TIME + 8000);
        second = addon(false, moved, json, split, moved, jpg);
        times = ModTimes.decode(times.encode());
        times.observe(tree, Arrays.asList(first, second), 30);
        check(times.created(group) == 20 && times.added(key) == 20 && times.updated(key) == 0,
                "Rename, move, disable, reorder, change case and metadata");
        member(off, split.getName(), 8, TIME + 2000);
        times.observe(tree, Arrays.asList(first, second), 40);
        check(times.updated(key) == 40 && times.added(key) == 20, "Part length changed");
        member(off, moved.getName(), 9, TIME + 1000);
        times.observe(tree, Arrays.asList(first, second), 50);
        check(times.updated(key) == 50, "Main mtime changed below newest part time");
        times.observe(tree, Arrays.asList(first, addon(false, moved, moved)), 60);
        check(times.updated(key) == 60 && times.modified(key) == TIME + 1000, "Part removed");
        times.observe(tree, Arrays.asList(first, second), 70);
        check(times.updated(key) == 70, "Part added");
        byte[] branch = tree.snapshotBranch(group);
        tree.deleteBranch(group);
        times.observe(tree, Collections.singletonList(first), 80);
        times = ModTimes.decode(times.encode());
        tree.restoreBranch(branch);
        times.observe(tree, Arrays.asList(first, second), 90);
        check(times.created(group) == 20 && times.updated(key) == 70 && times.added(key) == 20,
                "Identical files restored after restart");
        times.observe(tree, Collections.singletonList(first), 100);
        member(off, split.getName(), 1, TIME);
        times.observe(tree, Arrays.asList(first, second), 110);
        check(times.added(key) == 110 && times.updated(key) == 0, "Reused filename after absence");
        member(dir, file.getName(), 3, TIME);
        times.observe(tree, Arrays.asList(first, second), 120);
        check(times.added("A.vpk") == 0 && times.updated("A.vpk") == 120, "Existing file changed");
        byte[] snapshot = times.encode();
        times.observe(tree, Arrays.asList(first, second), 130);
        check(Arrays.equals(snapshot, times.encode()), "Stable snapshot on rescan");
        File parked = Files.move(file.toPath(), new File(off, "A.vpk").toPath()).toFile();
        times.observe(tree, Arrays.asList(first, second), 140);
        Files.move(parked.toPath(), file.toPath());
        times.observe(tree, Arrays.asList(first, second), 150);
        check(times.updated("A.vpk") == 120, "A stale list during a move is not a file update");
    }

    private static void reject(byte[] raw) {
        try {
            ModTimes.decode(raw);
            throw new AssertionError("Corrupt times accepted");
        } catch (IOException expected) {
            checks++;
        }
    }

    private static byte[] seal(byte[] raw) {
        CRC32 crc = new CRC32();
        crc.update(raw, 0, raw.length - 4);
        ByteBuffer.wrap(raw).putInt(raw.length - 4, (int) crc.getValue());
        return raw;
    }

    private static void storage() throws IOException {
        ModTimes times = ModTimes.decode(null);
        ModTree tree = new ModTree();
        times.observe(tree, Collections.emptyList(), 1);
        times = ModTimes.decode(times.encode());
        String id = tree.ensure("新目录");
        times.observe(tree, Collections.emptyList(), 2);
        check(times.created(id) == 2, "Empty first scan is still a baseline");
        byte[] raw = times.encode();
        reject(new byte[0]);
        reject(Arrays.copyOf(raw, raw.length - 1));
        reject(seal(Arrays.copyOf(raw, raw.length + 1)));
        for (int i = 0; i < raw.length; i++) {
            byte[] bad = raw.clone();
            bad[i] ^= 1;
            reject(bad);
        }
        reject(seal(ByteBuffer.wrap(raw.clone()).putInt(5, Integer.MAX_VALUE).array()));
        reject(seal(ByteBuffer.wrap(raw.clone()).put(4, (byte) 2).array()));
        reject(seal(ByteBuffer.wrap(raw.clone()).put(3, (byte) 42).array()));
        for (int i = 0; i < 3000; i++) tree.create("", "item" + i);
        times.observe(tree, Collections.emptyList(), 3);
        int before = times.encode().length;
        tree = new ModTree();
        times.observe(tree, Collections.emptyList(), 4);
        check(times.encode().length < before, "Bound missing history");
    }

    public static void main(String[] args) throws IOException {
        File dir = Files.createTempDirectory("mod-times-").toFile();
        try {
            history(dir);
            storage();
            System.out.println("ModTimes: " + checks + " checks");
        } finally {
            for (File file : dir.listFiles()) {
                if (file.isDirectory())
                    for (File f : file.listFiles()) Files.delete(f.toPath());
                Files.delete(file.toPath());
            }
            Files.delete(dir.toPath());
        }
    }
}
