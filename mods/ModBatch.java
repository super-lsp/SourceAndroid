package com.sourceandroid;

import com.sourceandroid.L4d2Addons.Addon;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

final class ModBatch {
    private ModBatch() {}

    static String key(Addon a) { return a.entryName.toLowerCase(Locale.ROOT); }

    private static File root(File content, boolean on) {
        return on ? L4d2Addons.addonsRoot(content) : L4d2Addons.disabledRoot(content);
    }

    // The APK scanner can collapse two case variants into one row. Check the physical
    // names too, including sidecars, split VPKs and files the scanner doesn't display.
    static final class Inventory {
        final List<Addon> scan;
        final Map<String, Addon> entries = new HashMap<>();
        final Set<String> collisions = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        final Map<File, Set<String>> filenames = new HashMap<>();

        Inventory(File content, File user) throws IOException {
            Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (File dir : Arrays.asList(root(content, true), root(content, false))) {
                Set<String> local = new HashSet<>();
                filenames.put(dir, local);
                if (Files.notExists(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
                if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("模组目录异常，无法切换：" + dir.getName());
                String[] files = dir.list();
                if (files == null) throw new IOException("无法读取模组目录：" + dir.getName());
                for (String name : files) {
                    local.add(name.toLowerCase(Locale.ROOT));
                    if (!names.add(name)) collisions.add(name);
                }
            }
            names.clear();
            scan = L4d2Addons.listAll(content, user);
            for (Addon a : scan) {
                if (entries.put(key(a), a) != null) collisions.add(a.entryName);
                for (File f : a.members) if (!names.add(f.getName())) collisions.add(f.getName());
            }
        }

        // A stray sidecar or part at the destination could be silently adopted
        // when the original scanner reconstructs the group after the move.
        void checkDestination(Addon a, File destination) throws IOException {
            if (destination.equals(a.file.getParentFile())) return;
            checkDestination(key(a), destination);
        }

        void checkDestination(String name, File destination) throws IOException {
            Set<String> other = filenames.get(destination);
            if (name.matches("[0-9]{1,20}\\.vpk")) {
                String stem = "." + name.substring(0, name.length() - 4);
                for (String suffix : Arrays.asList(".workshop.json", ".addoninfo.txt", ".jpg"))
                    if (other.contains(stem + suffix))
                        throw new IOException("目标目录已有工坊附件：" + stem + suffix);
            }
            if (name.endsWith("_dir.vpk") || name.matches(".*_[0-9]{3}\\.vpk")) {
                String prefix = name.substring(0, name.length() - 7);
                for (String item : other)
                    if (item.startsWith(prefix) && (item.endsWith("_dir.vpk")
                            || item.matches(".*_[0-9]{3}\\.vpk")))
                        throw new IOException("目标目录已有同组分卷：" + item);
            }
        }

        Addon check(Addon before, File dir, boolean enabled) throws IOException {
            Addon now = entries.get(key(before));
            if (before.conflict || collisions.contains(before.entryName) || (now != null && now.conflict))
                throw new IOException("模组重名或冲突：" + before.entryName);
            if (now == null || !now.id.equals(before.id) || !now.entryName.equals(before.entryName)
                    || !now.file.equals(new File(dir, before.entryName)) || now.size != before.size
                    || now.enabled != enabled || !now.members.contains(now.file)
                    || now.members.size() != before.members.size())
                throw new IOException("模组状态已变化，请刷新：" + before.entryName);
            for (int i = 0; i < now.members.size(); i++) {
                File f = now.members.get(i);
                if (!dir.equals(f.getParentFile()) || !f.getName().equals(before.members.get(i).getName())
                        || collisions.contains(f.getName()) || Files.isSymbolicLink(f.toPath())
                        || !(f.isFile() || f.isDirectory()))
                    throw new IOException("模组文件缺失、重名或已变化：" + f.getName());
            }
            return now;
        }
    }

    static byte[] snapshot(File file) throws IOException {
        if (file == null || Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) return null;
        // readAddonList ignores links and files larger than 4 MiB.
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || file.length() > 4194304)
            throw new IOException("无法安全读取 addonlist.txt");
        return Files.readAllBytes(file.toPath());
    }

    static synchronized List<Addon> apply(File content, File user, List<Addon> targets, boolean desired)
            throws IOException {
        if (targets.isEmpty()) return L4d2Addons.listAll(content, user);
        File list = user == null ? null : new File(user, "addonlist.txt");
        byte[] original = snapshot(list);
        Inventory current = new Inventory(content, user);
        List<Addon> changes = new ArrayList<>();
        Set<String> selected = new HashSet<>();
        for (Addon a : targets) {
            if (!selected.add(key(a))) throw new IOException("重复选择模组：" + a.entryName);
            File src = a.file.getParentFile();
            if (!root(content, true).equals(src) && !root(content, false).equals(src))
                throw new IOException("模组不在当前游戏目录：" + a.entryName);
            Addon now = current.check(a, src, a.enabled);
            if (now.enabled != desired) {
                current.checkDestination(now, root(content, desired));
                changes.add(now);
            }
        }
        if (changes.isEmpty()) return current.scan;

        // setEnabled can throw *after* moving every member. Keep the real list
        // untouched until the APK's scanner confirms the entire new state.
        Path stage = null;
        int attempted = 0;
        try {
            if (original != null) {
                stage = Files.createTempDirectory(user.toPath(), ".mod-batch-");
                Files.write(stage.resolve("addonlist.txt"), original);
            }
            File profile = stage == null ? null : stage.toFile();
            Map<String, Boolean> flags = L4d2Addons.readAddonList(profile);
            Map<String, Boolean> expected = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            expected.putAll(flags);
            if (expected.size() != flags.size()) throw new IOException("addonlist.txt 有重名项，请检查");
            for (Addon a : changes) {
                attempted++;
                // Stock disable removes the list key permanently. Preserve an explicit
                // key as 0 so re-enabling the mod can change it back to 1.
                L4d2Addons.setEnabled(content, desired ? profile : null, a, desired);
                if (!desired && profile != null)
                    L4d2Addons.syncAddonList(profile, a.entryName, Boolean.FALSE);
                expected.replace(a.entryName, desired);
            }
            Inventory result = new Inventory(content, profile);
            for (Addon a : changes) result.check(a, root(content, desired), desired);
            if (!expected.equals(L4d2Addons.readAddonList(profile)))
                throw new IOException("addonlist.txt 复核失败");
            if (!Arrays.equals(original, snapshot(list)))
                throw new IOException("其他操作修改了 addonlist.txt，请刷新");
            if (stage != null) {
                Path staged = stage.resolve("addonlist.txt");
                if (!Arrays.equals(original, Files.readAllBytes(staged)))
                    Files.move(staged, list.toPath(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
            }
            return result.scan;
        } catch (IOException | RuntimeException failure) {
            if (attempted > 0) rollback(content, user, changes.subList(0, attempted), desired, failure);
            throw new IOException("批量切换失败：" + failure.getMessage(), failure);
        } finally {
            if (stage != null) {
                // Remove only our own temporary files. A cleanup error after commit
                // cannot safely trigger a rollback.
                try {
                    Files.deleteIfExists(stage.resolve("addonlist.txt.tmp"));
                    Files.deleteIfExists(stage.resolve("addonlist.txt"));
                    Files.deleteIfExists(stage);
                } catch (IOException | SecurityException ignored) { }
            }
        }
    }

    private static void rollback(File content, File user, List<Addon> attempted, boolean desired,
                                 Exception failure) throws IOException {
        try {
            // A blocked list file must not prevent us from moving the files back.
            Inventory partial = new Inventory(content, null);
            for (int i = attempted.size() - 1; i >= 0; i--) {
                Addon before = attempted.get(i);
                Addon now = partial.entries.get(key(before));
                // A list-only change left the mod in addons. Never move it out on undo.
                if (now == null || before.file.equals(now.file)) continue;
                try {
                    partial.check(before, root(content, desired), now.enabled);
                    L4d2Addons.setEnabled(content, null, now, !desired);
                } catch (IOException | RuntimeException undo) {
                    failure.addSuppressed(undo);
                }
            }
            Inventory restored = new Inventory(content, user);
            for (Addon a : attempted) restored.check(a, a.file.getParentFile(), a.enabled);
        } catch (IOException | RuntimeException error) {
            failure.addSuppressed(error);
            throw new IOException("批量切换失败，回退不完整。请检查：" + error.getMessage(), failure);
        }
    }
}
