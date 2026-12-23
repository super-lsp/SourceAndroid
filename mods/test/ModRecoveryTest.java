package com.sourceandroid;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;

public final class ModRecoveryTest {
    private static final List<String> NONE = Collections.emptyList();
    private static int checks;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private interface Operation {
        void run() throws IOException;
    }

    private static void reject(Operation op) throws IOException {
        try {
            op.run();
            throw new AssertionError("Accepted invalid recovery operation");
        } catch (IOException expected) {
            checks++;
        }
    }

    private static ModTree copy(ModTree tree) throws IOException {
        return ModTree.decode(tree.encode());
    }

    private static void individual() throws IOException {
        ModTree t = new ModTree();
        String a = t.ensure("武器/近战");
        String b = t.create("", "Other");
        t.assign("a.vpk", a);
        t.assign("b.vpk", b);
        t.assign("unchanged", a);
        List<String> keys = Arrays.asList("a.vpk", "b.vpk", "loose.vpk");
        List<String> before = t.all();
        byte[] batch = ModRecovery.take(t, NONE, keys);
        check(t.all().equals(before), "Individual removal must keep all folders");
        check(t.folder("unchanged").equals(a) && t.folder("a.vpk").isEmpty()
                && t.folder("b.vpk").isEmpty(), "Only remove selected assignments");
        reject(() -> ModRecovery.restore(copy(t), batch, NONE));
        reject(() -> ModRecovery.restore(copy(t), batch, Arrays.asList("a.vpk", "b.vpk", "wrong")));
        reject(() -> ModRecovery.restore(copy(t), batch, Arrays.asList("a.vpk", "b.vpk", "b.vpk")));
        ModTree changed = copy(t);
        changed.assign("loose.vpk", b);
        reject(() -> ModRecovery.restore(changed, batch, keys));
        check(changed.folder("loose.vpk").equals(b), "Do not clear a new assignment");
        t.rename(a, "新分类");
        t.move(a, "");
        t.deleteBranch(b);
        ModTree replaced = copy(t);
        String unrelated = replaced.create("", "OTHER");
        reject(() -> ModRecovery.restore(replaced, batch, keys));
        check(replaced.name(unrelated).equals("OTHER") && replaced.folder("b.vpk").isEmpty(),
                "Reusing the original folder name does not grant ownership");
        ModRecovery.restore(t, batch, Arrays.asList("loose.vpk", "b.vpk", "a.vpk"));
        check(t.folder("a.vpk").equals(a) && t.path(a).equals("新分类"), "Track the original ID");
        check(t.path(t.folder("b.vpk")).equals("Other"), "Recreate a deleted category");
        check(t.folder("loose.vpk").isEmpty() && t.folder("unchanged").equals(a), "Loose and unrelated");
        List<String> single = Collections.singletonList("a.vpk");
        byte[] one = ModRecovery.take(t, NONE, single);
        check(t.folder("a.vpk").isEmpty() && t.folder("unchanged").equals(a), "Single mod");
        ModRecovery.restore(t, one, single);
        check(t.folder("a.vpk").equals(a), "Single mod restore");
        reject(() -> ModRecovery.restore(copy(t), one, single));
        List<String> pair = Arrays.asList("a.vpk", "unchanged");
        byte[] same = ModRecovery.take(t, NONE, pair);
        t.deleteBranch(a);
        ModRecovery.restore(t, same, pair);
        check(t.path(t.folder("a.vpk")).equals("新分类") && t.folder("a.vpk").equals(t.folder("unchanged")),
                "Rebuild a missing shared folder only once");
    }

    private static void branches() throws IOException {
        ModTree t = new ModTree();
        String parent = t.create("", "根");
        String a = t.create(parent, "A");
        String child = t.create(a, "子");
        String b = t.create(parent, "B");
        String keep = t.create(parent, "保留");
        t.assign("a", child);
        t.assign("missing", a);
        t.assign("b", b);
        t.assign("other", keep);
        List<String> selected = Arrays.asList(a, b);
        List<String> keys = Arrays.asList("a", "b");
        reject(() -> ModRecovery.take(copy(t), Arrays.asList(a, a), keys));
        reject(() -> ModRecovery.take(copy(t), Arrays.asList(child, b), keys));
        reject(() -> ModRecovery.take(copy(t), Arrays.asList(parent, a), keys));
        reject(() -> ModRecovery.take(copy(t), Collections.singletonList(""), NONE));
        reject(() -> ModRecovery.take(copy(t), Collections.singletonList("absent"), NONE));
        reject(() -> ModRecovery.take(copy(t), selected, Arrays.asList("a", "other")));
        reject(() -> ModRecovery.take(copy(t), selected, Arrays.asList("a", "loose")));
        byte[] legacy = t.snapshotBranch(a);
        byte[] saved = ModRecovery.take(t, selected, keys);
        check(t.children(parent).equals(Collections.singletonList(keep)), "Remove both siblings");
        check(t.folder("a").isEmpty() && t.folder("missing").isEmpty() && t.folder("b").isEmpty()
                && t.folder("other").equals(keep), "Detached only the selected subtrees");
        reject(() -> ModRecovery.restore(copy(t), saved, Collections.singletonList("a")));
        reject(() -> ModRecovery.restore(copy(t), saved, Arrays.asList("a", "b", "missing")));
        reject(() -> ModRecovery.restore(copy(t), saved, Arrays.asList("a", "missing")));
        ModTree occupied = copy(t);
        String existing = occupied.create(parent, "b");
        reject(() -> ModRecovery.restore(occupied, saved, keys));
        check(occupied.name(existing).equals("b"), "Never overwrite an occupied sibling");
        ModTree assigned = copy(t);
        assigned.assign("missing", keep);
        reject(() -> ModRecovery.restore(assigned, saved, keys));
        check(assigned.folder("missing").equals(keep), "Uninstalled entries also protected");
        ModTree old = copy(t);
        reject(() -> ModRecovery.restore(copy(t), legacy, keys));
        ModRecovery.restore(old, legacy, Collections.singletonList("a"));
        check(old.folder("a").equals(child) && old.folder("missing").equals(a), "Legacy branch");
        ModRecovery.restore(t, saved, Arrays.asList("b", "a"));
        check(t.folder("a").equals(child) && t.folder("missing").equals(a)
                && t.folder("b").equals(b) && t.folder("other").equals(keep), "Restore whole branches");
        String empty = t.create("", "Empty");
        List<String> group = Collections.singletonList(empty);
        byte[] blank = ModRecovery.take(t, group, NONE);
        check(!t.all().contains(empty), "Remove empty group");
        ModRecovery.restore(t, blank, NONE);
        check(t.name(empty).equals("Empty"), "Bring back empty group");
    }

    private static void invalid() throws IOException {
        ModTree t = new ModTree();
        List<String> key = Collections.singletonList("one");
        reject(() -> ModRecovery.take(t, NONE, NONE));
        reject(() -> ModRecovery.take(t, NONE, Arrays.asList("x", "x")));
        reject(() -> ModRecovery.take(t, NONE, Collections.singletonList("")));
        reject(() -> ModRecovery.take(t, NONE, Collections.singletonList(null)));
        reject(() -> ModRecovery.restore(t, null, key));
        reject(() -> ModRecovery.restore(t, t.encode(), key));
        byte[] saved = ModRecovery.take(t, NONE, key);
        for (int i = 0; i < saved.length; i++) {
            byte[] corrupt = saved.clone();
            corrupt[i] ^= 1;
            reject(() -> ModRecovery.restore(copy(t), corrupt, key));
            byte[] shortData = Arrays.copyOf(saved, i);
            reject(() -> ModRecovery.restore(copy(t), shortData, key));
        }
        byte[] extra = Arrays.copyOf(saved, saved.length + 4);
        CRC32 crc = new CRC32();
        crc.update(extra, 0, saved.length);
        ByteBuffer.wrap(extra).putInt(saved.length, (int) crc.getValue());
        reject(() -> ModRecovery.restore(t, extra, key));
    }

    public static void main(String[] args) throws IOException {
        individual();
        branches();
        invalid();
        System.out.println("ModRecovery: " + checks + " checks");
    }
}
