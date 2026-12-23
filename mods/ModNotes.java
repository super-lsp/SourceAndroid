package com.sourceandroid;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;

/** Local display metadata, independent of the folder tree and the mod's enabled state. */
final class ModNotes {
    private static final int MAGIC = 0x4d4e5401; // MNT, format version 1
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    private static final class Entry {
        final String alias;
        final String note;

        Entry(String alias, String note) {
            this.alias = alias;
            this.note = note;
        }
    }

    String alias(String key) {
        Entry entry = key == null ? null : entries.get(key.toLowerCase(Locale.ROOT));
        return entry == null ? "" : entry.alias;
    }

    String note(String key) {
        Entry entry = key == null ? null : entries.get(key.toLowerCase(Locale.ROOT));
        return entry == null ? "" : entry.note;
    }

    private static String validate(String value, String field, int limit, boolean multiline) {
        if (value == null) throw new IllegalArgumentException(field + "无效");
        if (multiline) value = value.replace("\r\n", "\n").replace('\r', '\n');
        boolean blank = true;
        for (int i = 0; i < value.length();) {
            int c = value.codePointAt(i);
            if (Character.getType(c) == Character.SURROGATE
                    || (Character.isISOControl(c) && !(multiline && c == '\n'))
                    || (!multiline && (c == 0x2028 || c == 0x2029))) {
                throw new IllegalArgumentException(field + "含有不支持的字符");
            }
            if (c != '\n' && !Character.isSpaceChar(c)) blank = false;
            i += Character.charCount(c);
        }
        if (blank) return "";
        if (value.codePointCount(0, value.length()) > limit)
            throw new IllegalArgumentException(field + "最多 " + limit + " 个字符");
        return value;
    }

    void set(String key, String alias, String note) {
        if (key == null) throw new IllegalArgumentException("模组标识无效");
        key = validate(key.toLowerCase(Locale.ROOT), "模组标识", 8192, false);
        if (key.isEmpty()) throw new IllegalArgumentException("模组标识无效");
        alias = validate(alias, "显示名", 80, false);
        note = validate(note, "备注", 1000, true);
        int start = 0, end = alias.length();
        while (start < end && Character.isSpaceChar(alias.charAt(start))) start++;
        while (end > start && Character.isSpaceChar(alias.charAt(end - 1))) end--;
        alias = alias.substring(start, end);
        if (alias.isEmpty() && note.isEmpty()) entries.remove(key);
        else entries.put(key, new Entry(alias, note));
    }

    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CRC32 crc = new CRC32();
        DataOutputStream out = new DataOutputStream(new CheckedOutputStream(bytes, crc));
        out.writeInt(MAGIC);
        out.writeInt(entries.size());
        for (Map.Entry<String, Entry> e : entries.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeUTF(e.getValue().alias);
            out.writeUTF(e.getValue().note);
        }
        out.writeInt((int) crc.getValue());
        return bytes.toByteArray();
    }

    static ModNotes decode(byte[] data) throws IOException {
        if (data == null || data.length < 12) throw new IOException("模组备注数据不完整");
        int length = data.length - 4;
        CRC32 crc = new CRC32();
        crc.update(data, 0, length);
        if ((int) crc.getValue() != ByteBuffer.wrap(data).getInt(length))
            throw new IOException("模组备注校验失败");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, length));
        if (in.readInt() != MAGIC) throw new IOException("不支持的模组备注版本");
        int count = in.readInt();
        if (count < 0) throw new IOException("模组备注数量无效");
        ModNotes notes = new ModNotes();
        try {
            for (int i = 0; i < count; i++) {
                String key = in.readUTF(), alias = in.readUTF(), note = in.readUTF();
                if (notes.entries.containsKey(key)) throw new IOException("模组备注重复");
                notes.set(key, alias, note);
                Entry entry = notes.entries.get(key);
                if (entry == null || !entry.alias.equals(alias) || !entry.note.equals(note))
                    throw new IOException("模组备注格式无效");
            }
        } catch (IllegalArgumentException invalid) {
            throw new IOException("模组备注数据损坏", invalid);
        }
        if (in.available() != 0) throw new IOException("模组备注数据包含多余内容");
        return notes;
    }
}
