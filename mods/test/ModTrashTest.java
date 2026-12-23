package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/** Real temporary files. Only the stock APK scanner is simulated. */
public final class ModTrashTest implements L4d2Addons.Backend, AutoCloseable {
    private final File content = Files.createTempDirectory("sa-trash-").toFile();
    private final File on = L4d2Addons.addonsRoot(content);
    private final File off = L4d2Addons.disabledRoot(content);
    private final File user = new File(content, "user");
    private final Path flags = user.toPath().resolve("addonlist.txt");
    private final Path trash = on.toPath().getParent().resolve(".mod-trash");
    private final byte[] metadata = {1, 2, 3};
    private final String[] names = {"pack_dir.vpk", "pack_000.vpk", "22.vpk", ".22.workshop.json", "服装"};
    private boolean failEmpty, changedFlag;

    private ModTrashTest() throws IOException {
        L4d2Addons.backend = this;
        Files.createDirectories(on.toPath().resolve("服装/sub"));
        Files.createDirectories(off.toPath());
        Files.createDirectories(user.toPath());
        Files.write(flags, metadata);
        for (int i = 0; i < 4; i++) Files.write((i < 2 ? on : off).toPath().resolve(names[i]), metadata);
        Files.write(on.toPath().resolve("服装/sub/item"), metadata);
        Files.write(on.toPath().resolve("other.vpk"), metadata);
    }

    @Override public List<Addon> listAll(File base, File profile) throws IOException {
        List<Addon> found = new ArrayList<>();
        for (int i : new int[]{0, 2, 4}) {
            File dir = i == 2 ? off : on;
            File f = new File(dir, names[i]);
            if (!f.exists()) continue;
            List<File> members = new ArrayList<>();
            members.add(f);
            if (i != 4 && new File(dir, names[i + 1]).exists()) members.add(new File(dir, names[i + 1]));
            found.add(new Addon(names[i], f, members, 3, i == 4 || (changedFlag && i == 0), false));
        }
        if (failEmpty && found.isEmpty()) throw new IOException("post-move failure");
        return found;
    }

    @Override public Map<String, Boolean> readAddonList(File u) { return Collections.emptyMap(); }
    @Override public void setEnabled(File c, File u, Addon a, boolean b) { throw new AssertionError(); }
    @Override public void syncAddonList(File u, String n, Boolean b) { throw new AssertionError(); }

    private static void remove(Path path) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
                for (Path child : children) remove(child);
            }
        }
        Files.delete(path);
    }

    @Override public void close() throws IOException {
        L4d2Addons.backend = null;
        remove(content.toPath());
    }

    private interface Action { void run() throws IOException; }
    private static void reject(Action action) {
        try {
            action.run();
            throw new AssertionError("Unsafe operation succeeded");
        } catch (IOException expected) {
            assert expected.getMessage() != null;
        }
    }

    private ModTrash.Bin put() throws IOException {
        return ModTrash.put(content, user, listAll(content, user), "武器/新版", metadata);
    }

    private void check(boolean restored) throws IOException {
        for (int i = 0; i < 4; i++) {
            Path file = (i < 2 ? on : off).toPath().resolve(names[i]);
            assert Files.exists(file) == restored : file;
            if (restored) assert Arrays.equals(Files.readAllBytes(file), metadata);
        }
        assert Files.exists(on.toPath().resolve("服装/sub/item")) == restored;
        assert Arrays.equals(Files.readAllBytes(on.toPath().resolve("other.vpk")), metadata);
        assert Arrays.equals(Files.readAllBytes(flags), metadata);
    }

    private void roundTrip() throws IOException {
        assert ModTrash.list(content).isEmpty();
        ModTrash.Bin old = put();
        check(false);
        ModTrash.Bin b = ModTrash.list(content).get(0);
        assert b.count == 3 && b.created > 0 && b.size == 15 && b.path.equals("武器/新版");
        assert Arrays.equals(b.metadata, metadata) && b.keys.contains("22.vpk");
        ModTrash.restore(content, user, b);
        check(true);
        assert ModTrash.list(content).isEmpty();
        reject(() -> ModTrash.purge(content, old));
        ModTrash.Bin empty = ModTrash.put(content, user, Collections.emptyList(), "空", new byte[0]);
        ModTrash.Bin selected = put();
        ModTrash.purge(content, selected);
        assert ModTrash.list(content).size() == 1;
        ModTrash.restore(content, user, empty);
        check(false);
        assert ModTrash.list(content).isEmpty();
    }

    private void rollback() throws IOException {
        failEmpty = true;
        reject(this::put);
        failEmpty = false;
        check(true);
        assert ModTrash.list(content).isEmpty();
        ModTrash.Bin b = put();
        for (String collision : new String[]{"22.VPK", "pack_002.vpk", ".22.jpg", "服装"}) {
            Path occupied = on.toPath().resolve(collision);
            Files.write(occupied, new byte[]{9});
            reject(() -> ModTrash.restore(content, user, b));
            assert Files.readAllBytes(occupied)[0] == 9;
            Files.delete(occupied);
            check(false);
        }
        changedFlag = true;
        reject(() -> ModTrash.restore(content, user, b));
        check(false);
        changedFlag = false;
        ModTrash.restore(content, user, b);
        check(true);
    }

    private void safety() throws IOException {
        List<Addon> targets = listAll(content, user);
        targets.add(targets.get(0));
        reject(() -> ModTrash.put(content, user, targets, "a", metadata));
        targets.remove(targets.size() - 1);
        Files.delete(off.toPath().resolve(names[3]));
        reject(() -> ModTrash.put(content, user, targets, "a", metadata));
        Files.write(off.toPath().resolve(names[3]), metadata);
        Path link = on.toPath().resolve("服装/link");
        try {
            Files.createSymbolicLink(link, flags);
        } catch (IOException | UnsupportedOperationException unavailable) {
            System.out.println("ModTrash: symlink creation unavailable");
        }
        if (Files.isSymbolicLink(link)) {
            reject(this::put);
            Files.delete(link);
        }
        check(true);
        ModTrash.Bin b = put();
        Path dir;
        try (DirectoryStream<Path> children = Files.newDirectoryStream(trash)) {
            dir = children.iterator().next();
        }
        Path extra = dir.resolve("foreign");
        Files.write(extra, metadata);
        reject(() -> ModTrash.purge(content, b));
        reject(() -> ModTrash.restore(content, user, b));
        assert Files.exists(extra);
        Files.delete(extra);
        Path nested = dir.resolve("files/服装/sub/foreign");
        Files.write(nested, metadata);
        reject(() -> ModTrash.purge(content, b));
        reject(() -> ModTrash.restore(content, user, b));
        assert Files.exists(nested) && Files.exists(dir.resolve("files/pack_dir.vpk"));
        Files.delete(nested);

        Path index = dir.resolve("index.bin");
        byte[] saved = Files.readAllBytes(index);
        byte[] tampered = saved.clone();
        tampered[4] ^= 1;
        Files.write(index, tampered);
        reject(() -> ModTrash.list(content));
        reject(() -> ModTrash.purge(content, b));
        // Even with a fresh checksum, a member must never be allowed to escape its directory.
        tampered = saved.clone();
        int position = new String(saved, StandardCharsets.ISO_8859_1).lastIndexOf("pack_dir.vpk");
        assert position > 0;
        byte[] traversal = "../evil_.vpk".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(traversal, 0, tampered, position, traversal.length);
        CRC32 crc = new CRC32();
        crc.update(tampered, 0, tampered.length - 4);
        ByteBuffer.wrap(tampered).putInt(tampered.length - 4, (int) crc.getValue());
        Files.write(index, tampered);
        reject(() -> ModTrash.list(content));
        Files.write(index, saved);
        ModTrash.restore(content, user, b);
        check(true);
    }

    public static void main(String[] args) throws IOException {
        if (!ModTrashTest.class.desiredAssertionStatus()) throw new AssertionError("Use -ea");
        try (ModTrashTest test = new ModTrashTest()) { test.roundTrip(); }
        try (ModTrashTest test = new ModTrashTest()) { test.rollback(); }
        try (ModTrashTest test = new ModTrashTest()) { test.safety(); }
        System.out.println("ModTrash OK");
    }
}
