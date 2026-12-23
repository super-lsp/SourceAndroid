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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;

/** Per-installation observations. Zero means the corresponding event was never observed. */
final class ModTimes {
    private static final int MAGIC = 0x4d544d01; // MTM, format version 1
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ENTRIES = 50000;
    private static final int MAX_MISSING = 2048;
    private boolean initialized;
    private final Map<String, Long> groups = new LinkedHashMap<>();
    private final Map<String, Entry> mods = new LinkedHashMap<>();

    private static final class Entry {
        long added, updated, modified;
        boolean present;
        byte[] signature;
    }

    long created(String groupId) {
        Long time = groups.get(groupId);
        return time == null ? 0 : time;
    }

    private Entry find(String key) {
        return key == null ? null : mods.get(key.toLowerCase(Locale.ROOT));
    }

    long added(String key) {
        Entry entry = find(key);
        return entry == null ? 0 : entry.added;
    }

    long updated(String key) {
        Entry entry = find(key);
        return entry == null ? 0 : entry.updated;
    }

    long modified(String key) {
        Entry entry = find(key);
        return entry == null ? 0 : entry.modified;
    }

    // Only digest the sorted filenames and stat results. Neither enablement paths nor
    // workshop thumbnails, JSON and addoninfo sidecars describe a change to the package.
    private static Entry inspect(Addon addon, MessageDigest digest) {
        Map<String, File> parts = new TreeMap<>();
        parts.put(ModBatch.key(addon), addon.file);
        for (File member : addon.members) {
            String name = member.getName().toLowerCase(Locale.ROOT);
            if (name.endsWith(".vpk")) parts.put(name, member);
        }
        Entry entry = new Entry();
        entry.present = true;
        ByteBuffer stat = ByteBuffer.allocate(16);
        for (Map.Entry<String, File> part : parts.entrySet()) {
            File member = part.getValue();
            long time = member.lastModified();
            // A cached scanner row can outlive a move. Never store a partial fingerprint.
            if (time == 0 && !member.exists()) {
                digest.reset();
                return null;
            }
            entry.modified = Math.max(entry.modified, time);
            digest.update(part.getKey().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
            stat.putLong(0, member.length());
            stat.putLong(8, time);
            digest.update(stat.array());
        }
        entry.signature = digest.digest();
        return entry;
    }

    // Keep absent records before the current scan, oldest first, to allow trash restores.
    private static <T> void replaceCurrent(Map<String, T> history, Map<String, T> current) {
        for (String key : current.keySet()) history.remove(key);
        while (history.size() > MAX_MISSING) history.remove(history.keySet().iterator().next());
        history.putAll(current);
    }

    void observe(ModTree tree, List<Addon> items, long now) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
        long firstSeen = initialized ? now : 0;
        Map<String, Long> currentGroups = new LinkedHashMap<>();
        for (String id : tree.all()) currentGroups.put(id, groups.getOrDefault(id, firstSeen));
        Map<String, Entry> current = new LinkedHashMap<>();
        for (Addon addon : items) {
            String key = ModBatch.key(addon);
            Entry old = mods.get(key);
            Entry entry = inspect(addon, digest);
            if (entry == null) continue;
            boolean same = old != null && Arrays.equals(old.signature, entry.signature);
            if (same || (old != null && old.present)) {
                entry.added = old.added;
                entry.updated = same ? old.updated : now;
            } else {
                entry.added = firstSeen;
            }
            current.put(key, entry);
        }
        for (Entry previous : mods.values()) previous.present = false;
        replaceCurrent(groups, currentGroups);
        replaceCurrent(mods, current);
        initialized = true;
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("模组时间记录无效或超出限制");
    }

    byte[] encode() throws IOException {
        require(groups.size() <= MAX_ENTRIES && mods.size() <= MAX_ENTRIES);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CRC32 crc = new CRC32();
        DataOutputStream out = new DataOutputStream(new CheckedOutputStream(bytes, crc));
        out.writeInt(MAGIC);
        out.writeBoolean(initialized);
        out.writeInt(groups.size());
        for (Map.Entry<String, Long> group : groups.entrySet()) {
            out.writeUTF(group.getKey());
            out.writeLong(group.getValue());
        }
        out.writeInt(mods.size());
        for (Map.Entry<String, Entry> mod : mods.entrySet()) {
            Entry entry = mod.getValue();
            out.writeUTF(mod.getKey());
            out.writeLong(entry.added);
            out.writeLong(entry.updated);
            out.writeLong(entry.modified);
            out.writeBoolean(entry.present);
            out.write(entry.signature);
            require(bytes.size() <= MAX_BYTES - 4);
        }
        out.writeInt((int) crc.getValue());
        return bytes.toByteArray();
    }

    private static boolean flag(DataInputStream in) throws IOException {
        int value = in.readUnsignedByte();
        require(value <= 1);
        return value == 1;
    }

    static ModTimes decode(byte[] raw) throws IOException {
        ModTimes times = new ModTimes();
        if (raw == null) return times;
        require(raw.length >= 17 && raw.length <= MAX_BYTES);
        int length = raw.length - 4;
        CRC32 crc = new CRC32();
        crc.update(raw, 0, length);
        require((int) crc.getValue() == ByteBuffer.wrap(raw).getInt(length));
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw, 0, length));
        require(in.readInt() == MAGIC);
        times.initialized = flag(in);
        int count = in.readInt();
        require(count >= 0 && count <= MAX_ENTRIES);
        for (int i = 0; i < count; i++) {
            String id = in.readUTF();
            try {
                require(id.length() == 36 && UUID.fromString(id).toString().equals(id));
            } catch (IllegalArgumentException badId) {
                throw new IOException("分类时间标识无效", badId);
            }
            long created = in.readLong();
            require(created >= 0 && times.groups.put(id, created) == null);
        }
        count = in.readInt();
        require(count >= 0 && count <= MAX_ENTRIES);
        int missing = 0;
        for (int i = 0; i < count; i++) {
            String key = in.readUTF();
            require(!key.isEmpty() && key.length() <= 8192 && key.equals(key.toLowerCase(Locale.ROOT)));
            Entry entry = new Entry();
            entry.added = in.readLong();
            entry.updated = in.readLong();
            entry.modified = in.readLong();
            require(entry.added >= 0 && entry.updated >= 0 && entry.modified >= 0);
            entry.present = flag(in);
            if (!entry.present) require(++missing <= MAX_MISSING);
            entry.signature = new byte[32];
            in.readFully(entry.signature);
            require(times.mods.put(key, entry) == null);
        }
        require(times.initialized || (times.groups.isEmpty() && times.mods.isEmpty()));
        require(in.available() == 0);
        return times;
    }
}
