package com.sourceandroid;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;

/** The caller publishes its private tree copy only if the entire bin operation succeeds. */
final class ModRecovery {
    private ModRecovery() {}

    private static final int MAGIC = 0x4d524301; // MRC v1
    private static final int LEGACY_BRANCH = 0x4d544201; // MTB v1
    private static final int MAX_BYTES = 16 * 1024 * 1024; // ModTrash index limit

    private static void require(boolean ok, String message) throws IOException {
        if (!ok) throw new IOException(message);
    }

    private static Set<String> checkedKeys(List<String> keys) throws IOException {
        require(keys != null, "缺少模组清单");
        Set<String> unique = new HashSet<>();
        for (String key : keys) {
            require(key != null && !key.isEmpty() && key.length() <= 8192
                    && key.equals(key.toLowerCase(Locale.ROOT)) && unique.add(key),
                    "回收站模组标识无效或重复");
        }
        return unique;
    }

    private static void checkMembership(ModTree tree, Set<String> branches, List<String> keys)
            throws IOException {
        for (String key : keys) {
            String folder = tree.folder(key);
            while (!folder.isEmpty() && !branches.contains(folder)) folder = tree.parent(folder);
            require(!folder.isEmpty(), "模组不属于所选分类：" + key);
        }
    }

    private static void checkSibling(ModTree tree, Set<String> branches, String id) throws IOException {
        require(id != null && !id.isEmpty(), "不能删除根分类");
        if (!branches.isEmpty()) {
            String first = branches.iterator().next();
            require(tree.parent(first).equals(tree.parent(id)), "只能同时操作同一级分类");
        }
        require(branches.add(id), "分类重复");
    }

    static byte[] take(ModTree next, List<String> groups, List<String> keys) throws IOException {
        checkedKeys(keys);
        require(groups != null && (!groups.isEmpty() || !keys.isEmpty()), "未选择分类或模组");
        Set<String> branches = new HashSet<>();
        try {
            for (String id : groups) checkSibling(next, branches, id);
            if (!groups.isEmpty()) checkMembership(next, branches, keys);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            CRC32 crc = new CRC32();
            DataOutputStream out = new DataOutputStream(new CheckedOutputStream(bytes, crc));
            out.writeInt(MAGIC);
            out.writeInt(groups.size());
            out.writeInt(keys.size());
            // A branch also holds assignments for uninstalled mods. Keep its actual
            // file inventory separate so restore can compare exactly with the bin.
            for (String key : keys) {
                out.writeUTF(key);
                if (groups.isEmpty()) {
                    String folder = next.folder(key);
                    out.writeUTF(folder);
                    out.writeUTF(next.path(folder));
                }
                require(bytes.size() <= MAX_BYTES - 4, "回收站分类索引过大");
            }
            for (String id : groups) {
                byte[] snapshot = next.snapshotBranch(id);
                require(snapshot.length <= MAX_BYTES - bytes.size() - 8, "回收站分类索引过大");
                out.writeInt(snapshot.length);
                out.write(snapshot);
            }
            out.writeInt((int) crc.getValue());
            if (groups.isEmpty()) {
                for (String key : keys) next.assign(key, "");
            } else {
                for (String id : groups) next.deleteBranch(id);
            }
            return bytes.toByteArray();
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
    }

    static void restore(ModTree next, byte[] metadata, List<String> keys) throws IOException {
        Set<String> pending = checkedKeys(keys);
        require(metadata != null && metadata.length >= 16 && metadata.length <= MAX_BYTES,
                "回收站分类索引长度异常");
        for (String key : keys)
            require(next.folder(key).isEmpty(), "模组已重新归类：" + key);
        Set<String> branches = new HashSet<>();
        if (ByteBuffer.wrap(metadata).getInt() == LEGACY_BRANCH) {
            // Original bins did not embed a second copy of the installed-file list.
            branches.add(next.restoreBranch(metadata));
            checkMembership(next, branches, keys);
            return;
        }
        int length = metadata.length - 4;
        CRC32 crc = new CRC32();
        crc.update(metadata, 0, length);
        require((int) crc.getValue() == ByteBuffer.wrap(metadata).getInt(length), "回收站分类校验失败");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(metadata, 0, length));
        require(in.readInt() == MAGIC, "未知的回收站分类版本");
        int count = in.readInt();
        require(count >= 0 && (count > 0 || !keys.isEmpty()), "回收站分类数量无效");
        require(in.readInt() == keys.size(), "回收站模组数量不符");
        Set<String> existing = new HashSet<>();
        if (count == 0) existing.addAll(next.all());
        try {
            for (int i = 0; i < keys.size(); i++) {
                String key = in.readUTF();
                require(pending.remove(key), "回收站模组清单不符");
                if (count != 0) continue;
                String id = in.readUTF();
                String path = in.readUTF();
                require(id.isEmpty() == path.isEmpty(), "回收站归类信息不完整");
                if (id.isEmpty()) continue;
                require(id.length() == 36 && UUID.fromString(id).toString().equals(id), "分类标识无效");
                // Follow an existing folder through moves/renames. If deleted, rebuild its path.
                if (!existing.contains(id)) {
                    id = next.ensure(path);
                    require(!existing.contains(id), "原位置已有同名分类：" + path);
                    require(next.path(id).equalsIgnoreCase(path), "原分类路径无效");
                }
                next.assign(key, id);
            }
            for (int i = 0; i < count; i++) {
                int size = in.readInt();
                require(size > 0 && size <= in.available(), "回收站分类快照长度异常");
                byte[] snapshot = new byte[size];
                in.readFully(snapshot);
                checkSibling(next, branches, next.restoreBranch(snapshot));
            }
            require(in.available() == 0, "回收站分类索引包含额外内容");
            if (count > 0) checkMembership(next, branches, keys);
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
    }
}
