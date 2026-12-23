package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class ModConflictsTest {
    private static int checks;
    private static File root;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    private static Addon addon(File file, File... members) {
        return new Addon("local:" + file.getName(), file,
                members.length == 0 ? Collections.singletonList(file) : Arrays.asList(members),
                file.length(), true, false);
    }

    private static Addon write(String name, byte[] bytes) throws IOException {
        return addon(Files.write(new File(root, name).toPath(), bytes).toFile());
    }

    private static ByteBuffer buffer(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static final class Pack {
        final ByteBuffer tree = buffer(new byte[65536]);

        Pack entry(String path, int crc) {
            return entry(path, crc, 0x7fff, 0, 1, 0);
        }

        Pack entry(String path, int crc, int part, int offset, int length, int preload) {
            int slash = path.lastIndexOf('/');
            int dot = path.lastIndexOf('.');
            String dir = slash < 0 ? " " : path.substring(0, slash);
            String ext = dot <= slash ? " " : path.substring(dot + 1);
            String name = path.substring(slash + 1, dot <= slash ? path.length() : dot);
            for (String value : Arrays.asList(ext, dir, name))
                tree.put(value.getBytes(StandardCharsets.UTF_8)).put((byte) 0);
            tree.putInt(crc).putShort((short) preload).putShort((short) part)
                    .putInt(offset).putInt(length).putShort((short) -1);
            tree.put(new byte[preload]).putShort((short) 0);
            return this;
        }

        byte[] bytes(int version) {
            int size = tree.position() + 1;
            ByteBuffer vpk = buffer(new byte[(version == 1 ? 12 : 28) + size + 4]);
            vpk.putInt(0x55aa1234).putInt(version).putInt(size);
            if (version == 2) vpk.putInt(4).putInt(0).putInt(0).putInt(0);
            vpk.put(tree.array(), 0, size);
            return vpk.array();
        }
    }

    private static void overlaps() throws IOException {
        Addon a = write("A.vpk", new Pack().entry("Materials\\枪/A.VTF", 7)
                .entry("same", -1, 0x7fff, 0, 1, 1).entry("size", 7)
                .entry("old.txt", 3).bytes(1));
        Addon b = write("b.VPK", new Pack().entry("materials/枪/a.vtf", 7)
                .entry("old.txt", 4).bytes(2));
        Addon c = write("目标.vpk", new Pack().entry("materials/枪/a.vtf", 8)
                .entry("same", -1, 0x7fff, 2, 2, 0).entry("size", 7, 0x7fff, 1, 1, 1).bytes(2));
        List<Addon> all = Arrays.asList(a, b, c);
        ModConflicts.Result r = ModConflicts.scan(all, Collections.singleton("目标.vpk"));
        check(r.scanned == 3 && r.warnings.isEmpty(), "Both versions: " + r.warnings);
        check(r.hits.size() == 2 && r.identical == 1, "Exclude unrelated and identical");
        check(r.hits.get(0).path.equals("materials/枪/a.vtf"), "Canonical path");
        check(r.hits.get(0).keys.equals(Arrays.asList("a.vpk", "b.vpk", "目标.vpk")), "All owners");
        check(r.hits.get(1).path.equals("size"), "CRC alone does not establish equality");
        check(ModConflicts.scan(all, Collections.emptySet()).hits.size() == 3, "Full scan");
        check(ModConflicts.scan(Arrays.asList(a, a), Collections.emptySet()).hits.isEmpty(), "Self");
    }

    private static void shared() throws IOException {
        Pack a = new Pack(), b = new Pack();
        String[] paths = {"AddonInfo.txt", "addoninfo.jpg", "addonimage.jpg", "addonimage.png",
                "addonimage.vtf", "sound/sound.cache", "scripts/vscripts/mapspawn_addon.nut",
                "scripts/vscripts/director_base_addon.nut", "scripts/vscripts/response_testbed_addon.nut",
                "scripts/vscripts/scriptedmode_addon.nut"};
        for (String path : paths) { a.entry(path, 1); b.entry(path, 2); }
        for (String path : Arrays.asList("other/addoninfo.txt", "scripts/vscripts/custom_addon.nut")) {
            a.entry(path, 1);
            b.entry(path, 2);
        }
        ModConflicts.Result r = ModConflicts.scan(Arrays.asList(write("a1.vpk", a.bytes(1)),
                write("b1.vpk", b.bytes(2))), Collections.emptySet());
        check(r.ignored == paths.length && r.hits.size() == 2, "Only exact shared entry points");
    }

    private static void legacyNames() throws IOException {
        byte[] gbk = new Pack().entry("maps/abcd.bsp", 5).bytes(1);
        // "副本" as encoded by older Chinese map tools.
        buffer(gbk).putInt(12 + 4 + 5, 0xbeb1b1b8);
        Addon old = write("old.vpk", gbk);
        Addon fresh = write("new.vpk", new Pack().entry("maps/副本.bsp", 6).bytes(2));
        ModConflicts.Result r = ModConflicts.scan(Arrays.asList(old, fresh), Collections.emptySet());
        check(r.scanned == 2 && r.hits.size() == 1 && r.hits.get(0).path.equals("maps/副本.bsp"),
                "Legacy Chinese names");
    }

    private static void reject(byte[] bytes) throws IOException {
        Addon bad = write("损坏.vpk", bytes);
        Addon ok = write("ok.vpk", new Pack().entry("x.txt", 2).bytes(1));
        ModConflicts.Result r = ModConflicts.scan(Arrays.asList(bad, ok), Collections.emptySet());
        check(r.scanned == 1 && r.warnings.size() == 1 && r.warnings.get(0).contains("损坏.vpk")
                && r.hits.isEmpty(), "Discard broken pack entirely: " + r.warnings);
    }

    private static void malformed() throws IOException {
        byte[] good = new Pack().entry("x.txt", 1).bytes(2);
        for (int i = 0; i < good.length; i++) reject(Arrays.copyOf(good, i));
        for (int pos : new int[]{0, 4, 8, 12, 16, 20, 24})
            reject(buffer(good.clone()).putInt(pos, -1).array());
        reject(buffer(good.clone()).putInt(8, good.length - 28 - 5).array());
        reject(buffer(good.clone()).putShort(good.length - 9, (short) 0).array());
        reject(buffer(good.clone()).putShort(good.length - 21, (short) -1).array());
        reject(buffer(good.clone()).put(28, (byte) 0xff).array());
        reject(buffer(good.clone()).putInt(12, 0).putInt(24, 4).array());
        reject(new Pack().entry(String.join("", Collections.nCopies(1025, "a")), 0).bytes(1));
        for (String path : Arrays.asList("../a/x.txt", "a/../x.txt", "A\\..\\b/x.txt",
                "a//b/x.txt", "/root/x.txt", "C:/x.txt", "a\n/x.txt", "X.TXT",
                "a\u2028b/x.txt", "a\u202eb/x.txt"))
            reject(new Pack().entry("x.txt", 1).entry(path, 3).bytes(1));
        reject(new Pack().entry("x.txt", 1, 0x7fff, -1, 1, 0).bytes(1));
        reject(new Pack().entry("x.txt", 1, 0x7fff, 0, -1, 0).bytes(1));
        reject(new Pack().entry("x.txt", 1, 0xffff, 0, 1, 0).bytes(1));
        reject(new Pack().entry("x.txt", 1, 0, 0, 1, 0).bytes(1));
        ModConflicts.Result r = ModConflicts.scan(Collections.singletonList(addon(root)), Collections.emptySet());
        check(r.scanned == 0 && r.warnings.size() == 1, "Folder reported");
    }

    private static void parts() throws IOException {
        File main = write("map_dir.vpk", new Pack().entry("x.txt", 1, 2, 1, 2, 0).bytes(1)).file;
        File part = new File(root, "map_002.vpk");
        Addon other = write("other.vpk", new Pack().entry("x.txt", 2).bytes(1));
        List<Addon> both = Arrays.asList(addon(main, main, part), other);
        for (int len : new int[]{-1, 2, 3}) {
            if (len >= 0) Files.write(part.toPath(), new byte[len]);
            ModConflicts.Result r = ModConflicts.scan(both, Collections.emptySet());
            if (len == 3) check(r.scanned == 2 && r.hits.size() == 1, "Exact part boundary");
            else check(r.scanned == 1 && r.hits.isEmpty() && r.warnings.size() == 1,
                    "Missing or truncated archive part");
        }
    }

    public static void main(String[] args) throws IOException {
        root = Files.createTempDirectory("vpk-conflicts").toFile();
        try {
            overlaps();
            shared();
            legacyNames();
            malformed();
            parts();
            System.out.println("ModConflicts: " + checks + " checks");
        } finally {
            for (File f : root.listFiles()) Files.delete(f.toPath());
            Files.delete(root.toPath());
        }
    }
}
