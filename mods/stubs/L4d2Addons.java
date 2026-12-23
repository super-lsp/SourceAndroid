package com.sourceandroid;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Compile-only declarations for the original 0.1.9 classes. Exclude all of these from DEX. */
final class L4d2Addons {
    static final class Addon {
        final String id, entryName;
        final File file;
        final List<File> members;
        final List<String> maps = Collections.emptyList();
        final long size;
        final boolean enabled, conflict;

        Addon(String id, File file, List<File> members, long size, boolean enabled, boolean conflict) {
            this.id = id;
            this.entryName = file.getName();
            this.file = file;
            this.members = members;
            this.size = size;
            this.enabled = enabled;
            this.conflict = conflict;
        }

        String title() { return entryName; }
        String author() { return ""; }
    }

    static File addonsRoot(File content) { return new File(content, "left4dead2/addons"); }
    static File disabledRoot(File content) { return new File(content, "left4dead2/addons_disabled"); }

    interface Backend {
        Map<String, Boolean> readAddonList(File user) throws IOException;
        List<Addon> listAll(File content, File user) throws IOException;
        void setEnabled(File content, File user, Addon addon, boolean desired) throws IOException;
        void syncAddonList(File user, String name, Boolean value) throws IOException;
    }

    static Backend backend;

    static Map<String, Boolean> readAddonList(File user) throws IOException {
        return backend.readAddonList(user);
    }

    static List<Addon> listAll(File content, File user) throws IOException {
        return backend.listAll(content, user);
    }

    static void setEnabled(File content, File user, Addon addon, boolean desired) throws IOException {
        backend.setEnabled(content, user, addon, desired);
    }

    static void syncAddonList(File user, String name, Boolean value) throws IOException {
        backend.syncAddonList(user, name, value);
    }
}
