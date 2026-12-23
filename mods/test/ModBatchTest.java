package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Exercises real files in disposable directories. Only the APK's scanner and toggler are doubled. */
public final class ModBatchTest implements L4d2Addons.Backend, AutoCloseable {
    private static final String A = "ITEM.vpk", B = "22.vpk", META = ".22.workshop.json";
    private static final String SPLIT = "pack_dir.vpk", PART = "pack_000.vpk";
    private final File content = Files.createTempDirectory("sa-mods-").toFile();
    private final File on = L4d2Addons.addonsRoot(content);
    private final File off = L4d2Addons.disabledRoot(content);
    private final File user = new File(content, "user");
    private final File list = new File(user, "addonlist.txt");
    private final List<String> calls = new ArrayList<>();
    private String fault = "";

    private ModBatchTest(boolean active) throws IOException {
        L4d2Addons.backend = this;
        Files.createDirectories(on.toPath());
        Files.createDirectories(off.toPath());
        Files.createDirectories(user.toPath());
        File root = active ? on : off;
        for (String name : Arrays.asList(A, B, META)) write(new File(root, name), name);
        write(new File(on, "other.vpk"), "unchanged");
    }

    private static void write(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    // Simplified "name=0/1" fixture preserves the original launcher's case and flag semantics.
    @Override public List<Addon> listAll(File base, File profile) throws IOException {
        assert content.equals(base);
        if (fault.equals("blockedProfile") && calls.size() == 2 && user.equals(profile))
            throw new IOException("could not read real profile");
        Map<String, Boolean> values = readAddonList(profile);
        List<Addon> result = new ArrayList<>();
        for (String name : Arrays.asList(A, B, "other.vpk", SPLIT)) {
            File first = new File(on, name), second = new File(off, name);
            File file = first.exists() ? first : second;
            if (!file.exists()) continue;
            List<File> members = new ArrayList<>();
            members.add(file);
            List<String> extras = name.equals(B) ? Arrays.asList(META, ".22.jpg")
                    : name.equals(SPLIT) ? Arrays.asList(PART, "pack_001.vpk") : Collections.emptyList();
            for (String extra : extras) {
                File member = new File(file.getParentFile(), extra);
                if (member.isFile()) members.add(member);
            }
            boolean enabled = first.exists();
            for (String key : values.keySet())
                if (key.equalsIgnoreCase(name) && !values.get(key)) enabled = false;
            result.add(new Addon(name.equals(B) ? "22" : name, file, members, file.length(),
                    enabled, first.exists() && second.exists()));
        }
        return result;
    }

    @Override public Map<String, Boolean> readAddonList(File profile) throws IOException {
        Map<String, Boolean> result = new LinkedHashMap<>();
        if (profile == null) return result;
        File flags = new File(profile, "addonlist.txt");
        if (flags.isFile()) for (String row : Files.readAllLines(flags.toPath())) {
            String[] pair = row.split("=");
            result.put(pair[0], pair[1].equals("1"));
        }
        return result;
    }

    @Override public void setEnabled(File base, File profile, Addon addon, boolean desired)
            throws IOException {
        assert base.equals(content) && !addon.conflict;
        String name = addon.entryName;
        calls.add(name + (desired ? "+" : "-"));
        if (fault.equals("rollback") && calls.size() == 3) throw new IOException("blocked");
        if (fault.equals("silent") && name.equals(B)) return;
        File destination = desired ? on : off;
        if (!destination.equals(addon.file.getParentFile())) {
            for (File member : addon.members)
                if (new File(destination, member.getName()).exists()) throw new IOException("occupied");
            for (File member : addon.members) {
                Files.move(member.toPath(), new File(destination, member.getName()).toPath());
            }
        }
        if (calls.size() == 2 && fault.equals("afterMove")) throw new IOException("write failed");
        if (calls.size() == 2 && fault.equals("blockedProfile")) throw new IOException("locked");
        syncAddonList(profile, name, desired ? Boolean.TRUE : null);
        if (calls.size() == 2 && fault.equals("external")) write(list, "other.vpk=0");
        if (calls.size() == 2 && (fault.equals("afterSync") || fault.equals("rollback"))) {
            throw new IOException("injected");
        }
    }

    @Override public void syncAddonList(File profile, String name, Boolean value) throws IOException {
        if (profile == null) return;
        File flags = new File(profile, "addonlist.txt");
        if (!flags.isFile()) return;
        List<String> rows = Files.readAllLines(flags.toPath());
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).equalsIgnoreCase(name + "=0") || rows.get(i).equalsIgnoreCase(name + "=1")) {
                if (value == null) rows.remove(i);
                else rows.set(i, rows.get(i).split("=")[0] + (value ? "=1" : "=0"));
                if (rows.isEmpty()) Files.delete(flags.toPath());
                else write(flags, String.join("\n", rows));
                if (fault.equals("lostKey")) write(flags, name + (value ? "=1" : "=0"));
                return;
            }
        }
    }

    private List<Addon> preview() throws IOException {
        return listAll(content, user).subList(0, 2);
    }

    private String failure(List<Addon> targets, boolean desired) {
        try {
            ModBatch.apply(content, user, targets, desired);
            throw new AssertionError("Expected refusal or failed batch: " + fault);
        } catch (IOException expected) {
            return expected.getMessage();
        }
    }

    private void intact(File root) throws IOException {
        for (String name : Arrays.asList(A, B, META)) {
            assert new File(root, name).isFile() : "missing member " + name;
            assert read(new File(root, name)).equals(name);
            assert !new File(root.equals(on) ? off : on, name).exists();
        }
        assert read(new File(on, "other.vpk")).equals("unchanged");
    }

    private static void remove(Path path) throws IOException {
        if (Files.isDirectory(path) && !Files.isSymbolicLink(path)) {
            try (java.nio.file.DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
                for (Path child : children) remove(child);
            }
        }
        Files.delete(path);
    }

    @Override public void close() throws IOException {
        L4d2Addons.backend = null;
        remove(content.toPath());
    }

    private static void roundTrip() throws IOException {
        try (ModBatchTest t = new ModBatchTest(true)) {
            Locale old = Locale.getDefault();
            try {
                Locale.setDefault(new Locale("tr"));
                assert ModBatch.key(t.preview().get(0)).equals("item.vpk");
            } finally {
                Locale.setDefault(old);
            }
            ModBatch.apply(t.content, t.user, t.preview(), false);
            t.intact(t.off);
            ModBatch.apply(t.content, t.user, t.preview(), true);
            t.intact(t.on);
            assert !t.list.exists();
        }
        try (ModBatchTest t = new ModBatchTest(true)) {
            write(t.list, "item.vpk=0\n22.vpk=0\nother.vpk=0");
            ModBatch.apply(t.content, t.user, t.preview(), true);
            t.intact(t.on);
            assert read(t.list).equals("item.vpk=1\n22.vpk=1\nother.vpk=0");
            ModBatch.apply(t.content, t.user, t.preview(), false);
            t.intact(t.off);
            assert read(t.list).equals("item.vpk=0\n22.vpk=0\nother.vpk=0");
            ModBatch.apply(t.content, t.user, t.preview(), true);
            assert read(t.list).equals("item.vpk=1\n22.vpk=1\nother.vpk=0");
        }
    }

    private static void groupCollisions() throws IOException {
        try (ModBatchTest t = new ModBatchTest(true)) {
            write(new File(t.off, ".22.jpg"), "unrelated");
            t.failure(t.preview(), false);
            assert t.calls.isEmpty() : "orphan workshop preview in destination";
            t.intact(t.on);
            assert read(new File(t.off, ".22.jpg")).equals("unrelated");
        }
        try (ModBatchTest t = new ModBatchTest(true)) {
            write(new File(t.on, SPLIT), "index");
            write(new File(t.on, PART), "chunk");
            List<Addon> pack = t.listAll(t.content, t.user).subList(3, 4);
            File stale = new File(t.off, "pack_001.vpk");
            write(stale, "different pack");
            t.failure(pack, false);
            assert t.calls.isEmpty() : "would absorb another VPK";
            Files.delete(stale.toPath());
            ModBatch.apply(t.content, t.user, pack, false);
            assert read(new File(t.off, SPLIT)).equals("index");
            assert read(new File(t.off, PART)).equals("chunk");
        }
    }

    private static void preflight() throws IOException {
        try (ModBatchTest t = new ModBatchTest(true)) {
            List<Addon> targets = t.preview();
            t.failure(Arrays.asList(targets.get(0), targets.get(0)), false);
            write(t.list, "22.vpk=0");
            t.failure(targets, false);
            Files.delete(t.list.toPath());
            File occupied = new File(t.off, META);
            write(occupied, "keep");
            t.failure(targets, false);
            assert read(occupied).equals("keep");
            Files.delete(occupied.toPath());
            write(new File(t.off, B), "second copy");
            t.failure(targets, false);
            Files.delete(new File(t.off, B).toPath());
            Files.delete(new File(t.on, META).toPath());
            t.failure(targets, false);
            write(new File(t.on, META), META);
            write(new File(t.on, B), "different size");
            t.failure(targets, false);
            Files.delete(new File(t.on, B).toPath());
            t.failure(targets, false);
            assert t.calls.isEmpty() : "preflight must reject the whole selection before moving";
            assert read(new File(t.on, A)).equals(A);
        }
    }

    private static void failures() throws IOException {
        for (boolean active : new boolean[]{true, false}) {
            for (String fault : new String[]{"afterMove", "afterSync", "silent", "rollback", "blockedProfile"}) {
                try (ModBatchTest t = new ModBatchTest(active)) {
                    String initial = active ? "ITEM.vpk=1\n22.vpk=1" : "ITEM.vpk=0\n22.vpk=0";
                    write(t.list, initial);
                    t.fault = fault;
                    String error = t.failure(t.preview(), !active);
                    File origin = active ? t.on : t.off;
                    assert read(new File(origin, A)).equals(A) : "must continue undo after one failure";
                    if (fault.equals("rollback")) {
                        assert error.contains("回退不完整") : error;
                        assert new File(active ? t.off : t.on, B).exists();
                    } else {
                        assert !error.contains("回退不完整") : error;
                        t.intact(origin);
                        assert read(t.list).equals(initial);
                        if (!fault.equals("silent")) {
                            assert t.calls.equals(active ? Arrays.asList(A+"-", B+"-", B+"+", A+"+")
                                    : Arrays.asList(A+"+", B+"+", B+"-", A+"-")) : t.calls;
                        }
                    }
                }
            }
        }
        try (ModBatchTest t = new ModBatchTest(true)) {
            String initial = "ITEM.vpk=0\n22.vpk=0";
            write(t.list, initial);
            t.fault = "afterSync";
            t.failure(t.preview(), true);
            t.intact(t.on);
            assert read(t.list).equals(initial) : "list-only flags must not become file moves";
        }
        try (ModBatchTest t = new ModBatchTest(true)) {
            write(t.list, "ITEM.vpk=1\n22.vpk=1");
            t.fault = "external";
            t.failure(t.preview(), false);
            assert read(t.list).equals("other.vpk=0") : "do not overwrite an external update";
            t.intact(t.on);
        }
        try (ModBatchTest t = new ModBatchTest(true)) {
            String original = "ITEM.vpk=1\n22.vpk=1\nother.vpk=0";
            write(t.list, original);
            t.fault = "lostKey";
            t.failure(t.preview(), false);
            assert read(t.list).equals(original) : "lost unrelated flag";
            t.intact(t.on);
        }
    }

    public static void main(String[] args) throws IOException {
        if (!ModBatchTest.class.desiredAssertionStatus()) throw new AssertionError("Use -ea");
        roundTrip();
        preflight();
        groupCollisions();
        failures();
        System.out.println("ModBatch OK");
    }
}
