package com.sourceandroid;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.zip.CRC32;

public final class ModTreeTest {
    private static int checks;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static void reject(ModTree tree, Runnable action) throws IOException {
        byte[] before = tree.encode();
        try {
            action.run();
            throw new AssertionError("Accepted invalid operation");
        } catch (IllegalArgumentException expected) {
            check(Arrays.equals(before, tree.encode()), "Failed edit changed the tree");
        }
    }

    private static void hierarchy() throws IOException {
        ModTree t = new ModTree();
        check(t.all().isEmpty() && t.children("").isEmpty(), "Fresh root has no folders");
        check(t.path("").isEmpty() && t.name("").isEmpty() && t.parent("").isEmpty(), "Root");
        String w = t.create("", "  A 武器  ");
        String other = t.create("", "B 备用");
        String rifle = t.ensure("a 武器/步枪/M16");
        String group = t.parent(rifle);
        check(t.ensure("").isEmpty() && t.ensure("A 武器/步枪/m16").equals(rifle), "Reuse path");
        check(t.name(w).equals("A 武器") && t.path(rifle).equals("A 武器/步枪/M16"), "Path");
        check(t.children(w).equals(Collections.singletonList(group)), "Direct children only");
        check(t.all().equals(Arrays.asList(w, group, rifle, other)), "Depth-first listing");
        check(t.under(rifle, w) && t.under(rifle, rifle) && t.under(w, "") && t.under("", ""),
                "Inclusive containment");
        check(!t.under(w, rifle) && !t.under(rifle, other), "Unrelated folders");
        t.assign("local:步枪.vpk", rifle);
        t.rename(rifle, "m16");
        t.rename(group, "突击步枪");
        t.move(group, other);
        check(t.path(rifle).equals("B 备用/突击步枪/m16") && t.children(w).isEmpty(),
                "Move and rename update descendant paths");
        check(t.folder("local:步枪.vpk").equals(rifle), "Move preserves membership by ID");
        t.assign("local:步枪.vpk", w);
        check(t.folder("local:步枪.vpk").equals(w), "Reassign");
        t.assign("local:步枪.vpk", "");
        check(t.folder("local:步枪.vpk").isEmpty() && t.folder("missing").isEmpty(), "Unassign");
    }

    private static void deleteFolder() throws IOException {
        ModTree t = new ModTree();
        String a = t.create("", "角色");
        String b = t.create(a, "生还者");
        String c = t.create(b, "皮肤");
        String d = t.create(c, "冬季");
        String e = t.create(b, "动作");
        t.assign("1.vpk", b);
        t.assign("2.vpk", c);
        t.assign("3.vpk", d);
        t.assign("4.vpk", a);
        String conflict = t.create(a, "皮肤");
        reject(t, () -> t.delete(b));
        check(t.folder("1.vpk").equals(b), "Conflicting promotion must keep membership");
        t.delete(conflict);
        t.delete(b);
        check(t.parent(c).equals(a) && t.parent(e).equals(a) && t.parent(d).equals(c),
                "Promote direct children only");
        check(t.folder("1.vpk").equals(a) && t.folder("2.vpk").equals(c)
                && t.folder("3.vpk").equals(d) && t.folder("4.vpk").equals(a),
                "Promote directly assigned mods only");
        reject(t, () -> t.assign("1.vpk", b));
        t.delete(a);
        check(t.folder("1.vpk").isEmpty() && t.folder("4.vpk").isEmpty()
                && t.path(d).equals("皮肤/冬季"), "Deleting top level returns direct mods to root");
        check(!t.create("", "角色").equals(a), "Stale IDs cannot target a new category");
        String shared = t.create("", "外观");
        String child = t.create(shared, "外观");
        t.delete(shared);
        check(t.ensure("外观").equals(child), "Child can take the deleted folder's name");
    }

    private static void rejectRestore(ModTree tree, byte[] snapshot) throws IOException {
        byte[] before = tree.encode();
        try {
            tree.restoreBranch(snapshot);
            throw new AssertionError("Restored invalid or conflicting branch");
        } catch (IOException expected) {
            check(Arrays.equals(before, tree.encode()), "Rejected restore changed the tree");
        }
    }

    private static void recycleBranch() throws IOException {
        ModTree t = new ModTree();
        String group = t.ensure("Weapons/近战");
        String branch = t.create(group, "Knife");
        String skin = t.create(branch, "外观");
        String empty = t.create(branch, "空分类");
        String other = t.create(group, "Other");
        t.assign("knife.vpk", branch);
        t.assign("uninstalled.vpk", skin);
        t.assign("other.vpk", other);
        t.assign("parent.vpk", group);
        byte[] before = t.encode();
        byte[] snapshot = t.snapshotBranch(branch);
        check(Arrays.equals(before, t.encode()), "Snapshot is read-only");
        corrupt(snapshot); // A recycle bin item is never a complete folder index.
        reject(t, () -> t.deleteBranch(""));
        reject(t, () -> t.deleteBranch("missing"));
        try {
            t.snapshotBranch("");
            throw new AssertionError("Snapshotted root");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
        t.deleteBranch(branch);
        check(t.children(group).equals(Collections.singletonList(other)) && t.all().size() == 3,
                "Remove subtree, keep ancestors and siblings");
        reject(t, () -> t.path(skin));
        reject(t, () -> t.path(empty));
        check(t.folder("knife.vpk").isEmpty() && t.folder("uninstalled.vpk").isEmpty(),
                "Remove every assignment in a branch");
        check(t.folder("other.vpk").equals(other) && t.folder("parent.vpk").equals(group),
                "Other assignments unchanged");
        String replacement = t.create(group, "kNIFE");
        rejectRestore(t, snapshot);
        t.deleteBranch(replacement);
        t.assign("uninstalled.vpk", other);
        rejectRestore(t, snapshot);
        t.assign("uninstalled.vpk", "");
        String restored = t.restoreBranch(snapshot);
        check(restored.equals(branch) && t.path(restored).equals("Weapons/近战/Knife")
                && t.parent(empty).equals(restored), "Recover original IDs, position and empty children");
        check(t.folder("knife.vpk").equals(restored) && t.folder("uninstalled.vpk").equals(skin),
                "Recover installed and absent files");
        t.move(restored, "");
        rejectRestore(t, snapshot); // Canonical position free, UUID still in use.

        ModTree fresh = new ModTree();
        String spare = fresh.create("", "Spare");
        fresh.assign("knife.vpk", spare);
        rejectRestore(fresh, snapshot); // Must not create missing parents on failure.
        fresh.assign("knife.vpk", "");
        String result = fresh.restoreBranch(snapshot);
        check(fresh.path(result).equals("Weapons/近战/Knife") && fresh.all().size() == 6,
                "Recreate both missing parents without unrelated branches");
        check(fresh.folder("other.vpk").isEmpty() && fresh.folder("parent.vpk").isEmpty(),
                "Snapshot contains no other assignments");
        ModTree saved = ModTree.decode(fresh.encode());
        check(saved.folder("uninstalled.vpk").equals(skin) && saved.parent(skin).equals(result),
                "Restored tree persists in original format");
        byte[] top = saved.snapshotBranch(spare);
        saved.deleteBranch(spare);
        check(saved.restoreBranch(top).equals(spare) && saved.parent(spare).isEmpty(),
                "Restore empty top-level folder");

        ModTree target = new ModTree();
        rejectRestore(target, null);
        rejectRestore(target, before);
        rejectRestore(target, Arrays.copyOf(snapshot, snapshot.length - 1));
        rejectRestore(target, Arrays.copyOf(snapshot, snapshot.length + 1));
        rejectRestore(target, edit(snapshot, "Weapons", "../Bad/"));
        for (int i = 0; i < snapshot.length; i++) {
            byte[] bad = snapshot.clone();
            bad[i] ^= 1;
            rejectRestore(target, bad);
        }
    }

    private static void invalidEdits() throws IOException {
        ModTree t = new ModTree();
        String a = t.create("", "A");
        String b = t.create(a, "B");
        String c = t.create("", "b");
        t.assign("123", c);
        for (String bad : new String[]{null, "", " \u3000", ".", "..", "A/B", "A\\B",
                "A\nB", "A\u2028", "\u2029B", "\u0000X", "\ud800",
                String.join("", Collections.nCopies(129, "甲"))}) {
            reject(t, () -> t.create(b, bad));
            reject(t, () -> t.rename(b, bad));
        }
        check(t.name(t.create(b, String.join("", Collections.nCopies(64, "枪")))).length() == 64,
                "Long Chinese name");
        for (String path : new String[]{null, "/a", "x/", "x//y", "x/../y", "x/a\\b"})
            reject(t, () -> t.ensure(path));
        reject(t, () -> t.create("", " a "));
        reject(t, () -> t.rename(c, "a"));
        reject(t, () -> t.move(c, a));
        reject(t, () -> t.move(a, a));
        reject(t, () -> t.move(a, b));
        reject(t, () -> t.rename("", "root"));
        reject(t, () -> t.move("", b));
        reject(t, () -> t.delete(""));
        reject(t, () -> t.assign("", b));
        for (String id : new String[]{null, "missing"}) {
            reject(t, () -> t.create(id, "X"));
            reject(t, () -> t.move(a, id));
            reject(t, () -> t.move(id, b));
            reject(t, () -> t.delete(id));
            reject(t, () -> t.assign("123", id));
            reject(t, () -> t.children(id));
            reject(t, () -> t.path(id));
            reject(t, () -> t.under(id, ""));
            reject(t, () -> t.under(a, id));
        }
        String deep = String.join("/", Collections.nCopies(16, "层"));
        reject(t, () -> t.ensure(deep + "/多余"));
        String leaf = t.ensure(deep);
        reject(t, () -> t.create(leaf, "多余"));
        reject(t, () -> t.move(a, t.parent(leaf)));
        t.move(c, t.parent(leaf));
        check(t.path(c).endsWith("/b"), "Move leaf to maximum depth");
    }

    private static void corrupt(byte[] data) {
        try {
            ModTree.decode(data);
            throw new AssertionError("Accepted corrupt data");
        } catch (IOException expected) {
            checks++;
        }
    }

    // Alter a field without changing its encoded length, then repair the checksum.
    private static byte[] edit(byte[] data, String from, String to) {
        int length = data.length - 4;
        String payload = new String(data, 0, length, StandardCharsets.ISO_8859_1);
        int index = payload.lastIndexOf(from);
        if (index < 0 || from.length() != to.length()) throw new AssertionError("Bad fixture");
        byte[] result = data.clone();
        ByteBuffer buffer = ByteBuffer.wrap(result);
        buffer.position(index);
        buffer.put(to.getBytes(StandardCharsets.US_ASCII));
        CRC32 crc = new CRC32();
        crc.update(result, 0, length);
        buffer.putInt(length, (int) crc.getValue());
        return result;
    }

    private static void invalidReferences() throws IOException {
        ModTree t = new ModTree();
        String a = t.create("", "Guns");
        String b = t.create("", "Maps");
        String c = t.create(a, "Rifles");
        byte[] folders = t.encode();
        corrupt(edit(folders, "Maps", "gUNS")); // Duplicate siblings
        corrupt(edit(folders, a, c)); // Child references itself as parent
        corrupt(edit(folders, b, a)); // Duplicate ID
        t.assign("first", c);
        t.assign("other", b);
        byte[] mods = t.encode();
        check(ModTree.decode(edit(mods, "other", "extra")).folder("extra").equals(b),
                "Valid modified archive passes checksum");
        corrupt(edit(mods, "other", "first")); // Duplicate key
        corrupt(edit(mods, b, "00000000-0000-0000-0000-000000000000")); // Dangling assignment
    }

    private static void persistence() throws IOException {
        // Fixed MTF1 index with one "Guns" folder and gun.vpk assignment.
        byte[] original = Base64.getDecoder().decode(
                "TVRGAQAAAAEAJDAxMjM0NTY3LTEyMzQtNDMyMS1hYWFhLTEyMzQ1Njc4OWFiYwAAAARHdW5zAAAAAQAH"
                + "Z3VuLnZwawAkMDEyMzQ1NjctMTIzNC00MzIxLWFhYWEtMTIzNDU2Nzg5YWJjbm/yVg==");
        ModTree legacy = ModTree.decode(original);
        String guns = legacy.folder("gun.vpk");
        check(legacy.name(guns).equals("Guns"), "Read pre-recycle index");
        byte[] branch = legacy.snapshotBranch(guns);
        legacy.deleteBranch(guns);
        legacy.restoreBranch(branch);
        check(Arrays.equals(original, legacy.encode()), "Byte-for-byte original MTF1 format");
        ModTree t = new ModTree();
        check(ModTree.decode(t.encode()).all().isEmpty(), "Empty archive");
        String a = t.ensure("武器/刀🔪");
        String b = t.create("", "近战");
        t.move(a, b);
        t.assign("workshop:42", a);
        t.assign("custom/本地", b);
        byte[] data = t.encode();
        ModTree restored = ModTree.decode(data);
        check(restored.all().equals(t.all()) && restored.path(a).equals("近战/刀🔪"),
                "Round-trip folder IDs and paths");
        check(restored.folder("workshop:42").equals(a) && restored.folder("custom/本地").equals(b),
                "Round-trip mod keys");
        restored.delete(b);
        check(restored.parent(a).isEmpty() && t.parent(a).equals(b), "Independent editable copy");
        corrupt(null);
        corrupt(new byte[0]);
        corrupt(Arrays.copyOf(data, data.length - 1));
        corrupt(Arrays.copyOf(data, data.length + 1));
        for (int i = 0; i < data.length; i++) {
            byte[] bad = data.clone();
            bad[i] ^= 1;
            corrupt(bad);
        }
    }

    public static void main(String[] args) throws IOException {
        hierarchy();
        deleteFolder();
        recycleBranch();
        invalidEdits();
        persistence();
        invalidReferences();
        System.out.println("ModTree: " + checks + " checks");
    }
}
