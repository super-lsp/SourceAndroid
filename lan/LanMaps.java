package com.sourceandroid;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Map codes are the only values passed to the engine. Add-on titles are display text. */
final class LanMaps {
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_-]*(?:/[A-Za-z0-9_-]+)*");
    private static final Pattern CHAPTER = Pattern.compile("(?i)(?:^|_)m0*([1-9][0-9]?)(?:_|$)");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+");
    private final List<Item> official = new ArrayList<>(), installed = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();

    static boolean valid(String map) {
        return map != null && map.length() <= 128 && CODE.matcher(map).matches();
    }

    static final class Item {
        final String map, group, name, label;
        private final String searchText;

        Item(String map, String group, String name, String label) {
            this.map = map;
            this.group = group;
            this.name = name;
            this.label = label;
            searchText = (label + " " + map).toLowerCase(Locale.ROOT);
        }
    }

    private boolean accept(String map) {
        return valid(map) && seen.add(map.toLowerCase(Locale.ROOT));
    }

    void addOfficial(String map, String title) {
        if (!accept(map)) return;
        int split = title.indexOf(" · ");
        String group = split < 0 ? "官方战役" : title.substring(0, split);
        String name = split < 0 ? title : title.substring(split + 3);
        official.add(new Item(map, group, name, title));
    }

    void addInstalled(String map, String title) {
        if (!accept(map)) return;
        String group = title == null ? "" : title;
        if (group.length() > 96) {
            int end = Character.isHighSurrogate(group.charAt(95)) ? 95 : 96;
            group = group.substring(0, end) + "…";
        }
        group = CONTROL.matcher(group).replaceAll(" ").trim();
        java.util.regex.Matcher chapter = CHAPTER.matcher(map);
        boolean named = !group.isEmpty() && !group.equalsIgnoreCase(map);
        String name = named && chapter.find() ? "第" + chapter.group(1) + "章" : map;
        String label = named ? group + " · " + name : map;
        installed.add(new Item(map, named ? group : "其他地图", name, label));
    }

    void sortInstalled() {
        installed.sort((a, b) -> {
            int byGroup = natural(a.group, b.group);
            return byGroup != 0 ? byGroup : natural(a.map, b.map);
        });
    }

    private static boolean digit(char c) { return c >= '0' && c <= '9'; }

    // Compare digit runs without parsing untrusted, potentially very long numbers.
    private static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (digit(x) && digit(y)) {
                int startA = i, startB = j;
                while (i < a.length() && digit(a.charAt(i))) i++;
                while (j < b.length() && digit(b.charAt(j))) j++;
                while (startA < i && a.charAt(startA) == '0') startA++;
                while (startB < j && b.charAt(startB) == '0') startB++;
                int diff = (i - startA) - (j - startB);
                if (diff != 0) return diff;
                while (startA < i) {
                    diff = a.charAt(startA++) - b.charAt(startB++);
                    if (diff != 0) return diff;
                }
            } else {
                int diff = Character.toLowerCase(x) - Character.toLowerCase(y);
                if (diff != 0) return diff;
                i++;
                j++;
            }
        }
        int diff = (a.length() - i) - (b.length() - j);
        return diff != 0 ? diff : a.compareTo(b);
    }

    List<Item> search(boolean custom, String query) {
        String[] terms = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Item> result = new ArrayList<>();
        for (Item item : custom ? installed : official) {
            boolean matches = true;
            for (String term : terms) {
                if (!item.searchText.contains(term)) { matches = false; break; }
            }
            if (matches) result.add(item);
        }
        return result;
    }
}
