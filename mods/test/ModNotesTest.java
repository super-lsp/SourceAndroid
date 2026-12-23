package com.sourceandroid;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.zip.CRC32;

public final class ModNotesTest {
    private static int checks;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static void persistence() throws IOException {
        ModNotes notes = new ModNotes();
        byte[] empty = notes.encode();
        check(ModNotes.decode(empty).alias("missing").isEmpty() && notes.note("missing").isEmpty(),
                "An unseen mod has neither a display name nor a note");
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            notes.set("RIFLE.VPK", "  步枪🔫\u3000", "可与地图 A 一起用\r\n  先停用 B");
            check(notes.alias("rifle.vpk").equals("步枪🔫"), "Use the file key regardless of locale");
        } finally {
            Locale.setDefault(previous);
        }
        notes.set("枪.vpk", "步枪🔫", "备用");
        ModNotes copy = ModNotes.decode(notes.encode());
        check(copy.alias("Rifle.vpk").equals("步枪🔫")
                && copy.note("rifle.vpk").equals("可与地图 A 一起用\n  先停用 B"), "Multiline round trip");
        copy.set("Rifle.vpk", "\u3000 ", "更新");
        copy = ModNotes.decode(copy.encode());
        check(copy.alias("rifle.vpk").isEmpty() && copy.note("RIFLE.VPK").equals("更新"),
                "Clear just the display name");
        copy.set("RIFLE.VPK", "新版", "\u00a0\n ");
        copy = ModNotes.decode(copy.encode());
        check(copy.note("rifle.vpk").isEmpty() && copy.alias("rifle.vpk").equals("新版"),
                "Clear just the note");
        check(copy.note("枪.vpk").equals("备用") && notes.alias("rifle.vpk").equals("步枪🔫"),
                "No changes to other files or earlier snapshots");
        copy.set("rifle.vpk", "", "");
        copy.set("枪.vpk", "", "");
        check(Arrays.equals(empty, copy.encode()), "Clearing both fields removes the record");
    }

    private static void reject(ModNotes notes, String key, String alias, String note) throws IOException {
        byte[] before = notes.encode();
        try {
            notes.set(key, alias, note);
            throw new AssertionError("Accepted invalid edit");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage() != null && !expected.getMessage().isEmpty(), "Give a reason");
            check(Arrays.equals(before, notes.encode()), "Reject the entire edit");
        }
    }

    private static void validation() throws IOException {
        String alias = String.join("", Collections.nCopies(80, "🔪"));
        String note = String.join("", Collections.nCopies(1000, "🗺"));
        ModNotes notes = new ModNotes();
        notes.set("a", alias, note);
        ModNotes copy = ModNotes.decode(notes.encode());
        check(copy.alias("a").equals(alias) && copy.note("a").equals(note), "Count code points");
        reject(notes, "a", alias + "甲", "");
        reject(notes, "a", "changed", note + "乙");
        for (String bad : new String[] {null, "\0", "a\tb", "\u007f", "\ud800", "x\udc00"}) {
            reject(notes, "a", bad, "");
            reject(notes, "a", "changed", bad);
            reject(notes, bad, "bad key", "");
        }
        for (String bad : new String[] {"a\nb", "\r", "a\u2028", "a\u2029"})
            reject(notes, "a", bad, "");
        reject(notes, "", "bad key", "");
        reject(notes, "\u3000 ", "bad key", "");
    }

    private static void corrupt(byte[] data) {
        try {
            ModNotes.decode(data);
            throw new AssertionError("Accepted damaged notes");
        } catch (IOException expected) {
            checks++;
        }
    }

    private static byte[] withChecksum(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data, 0, data.length - 4);
        ByteBuffer.wrap(data).putInt(data.length - 4, (int) crc.getValue());
        return data;
    }

    private static byte[] edit(byte[] data, char from, char to) {
        byte[] changed = data.clone();
        for (int i = 8; i < data.length - 4; i++) {
            if (data[i] == from) {
                changed[i] = (byte) to;
                return withChecksum(changed);
            }
        }
        throw new AssertionError("Missing field in test snapshot");
    }

    private static void damagedData() throws IOException {
        ModNotes notes = new ModNotes();
        notes.set("a", "x", "y");
        notes.set("b", "u", "v");
        byte[] data = notes.encode();
        corrupt(null);
        corrupt(new byte[0]);
        corrupt(Arrays.copyOf(data, data.length - 1));
        for (int i = 0; i < data.length; i++) {
            byte[] bad = data.clone();
            bad[i] ^= 1;
            corrupt(bad);
        }
        corrupt(withChecksum(Arrays.copyOf(data, data.length + 1)));
        byte[] unknownVersion = data.clone();
        unknownVersion[3] ^= 1;
        corrupt(withChecksum(unknownVersion));
        check(ModNotes.decode(edit(data, 'b', 'c')).note("c").equals("v"), "Valid edited snapshot");
        corrupt(edit(data, 'b', 'a')); // Duplicate key despite a valid checksum
        corrupt(edit(data, 'v', '\t'));
        corrupt(edit(data, 'u', '\n'));
        check(ModNotes.decode(data).note("b").equals("v"), "Original snapshot still readable");
    }

    public static void main(String[] args) throws IOException {
        persistence();
        validation();
        damagedData();
        System.out.println("ModNotes: " + checks + " checks");
    }
}
