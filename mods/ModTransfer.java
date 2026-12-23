package com.sourceandroid;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.Locale;
import java.util.Set;

/** Explicit merge. Only names from a live scan can acquire a category. */
final class ModTransfer {
    private static final Pattern VERSION = Pattern.compile("[vV]?\\d+(\\.\\d+)+");

    // Only compare siblings. Never block an unrelated operation for pre-existing overlap.
    static String mixedVersions(ModTree tree, Collection<String> enabled, Collection<String> added) {
        Map<String, String> selected = new HashMap<>();
        Set<String> touched = new HashSet<>(), mixed = new HashSet<>();
        for (String key : enabled) {
            for (String id = tree.folder(key); !id.isEmpty(); id = tree.parent(id)) {
                if (!VERSION.matcher(tree.name(id)).matches()) continue;
                String parent = tree.parent(id);
                if (added.contains(key)) touched.add(parent);
                String old = selected.put(parent, id);
                if (old != null && !old.equals(id)) mixed.add(parent);
            }
        }
        for (String id : mixed) {
            if (touched.contains(id)) return id.isEmpty() ? "顶层分类" : tree.path(id);
        }
        return "";
    }

    final ModTree tree;
    final int changed, skipped;

    private ModTransfer(ModTree tree, int changed, int skipped) {
        this.tree = tree;
        this.changed = changed;
        this.skipped = skipped;
    }

    static ModTransfer parse(ModTree current, String text, Collection<String> knownKeys) throws IOException {
        ModTree next = ModTree.decode(current.encode());
        Set<String> known = new HashSet<>(knownKeys), seen = new HashSet<>();
        int changed = 0, skipped = 0, lineNo = 0;
        if (text.startsWith("\ufeff")) text = text.substring(1);
        for (String line : text.split("\\r?\\n")) {
            lineNo++;
            if (line.isEmpty()) continue;
            String[] pair = line.split("\t", -1);
            String key = pair[0].toLowerCase(Locale.ROOT);
            if (pair.length != 2 || key.trim().isEmpty() || pair[1].isEmpty() || !seen.add(key))
                throw new IOException("第 " + lineNo + " 行格式错误或文件名重复");
            if (!known.contains(key)) {
                skipped++;
                continue;
            }
            try {
                String id = next.ensure(pair[1]);
                if (!next.folder(key).equals(id)) {
                    next.assign(key, id);
                    changed++;
                }
            } catch (IllegalArgumentException ex) {
                throw new IOException("第 " + lineNo + " 行 · " + ex.getMessage(), ex);
            }
        }
        return new ModTransfer(next, changed, skipped);
    }
}
