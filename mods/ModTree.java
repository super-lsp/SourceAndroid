package com.sourceandroid;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;

/** Virtual folders only. Mod keys are opaque and never used as filesystem paths. */
final class ModTree {
    private static final int MAX_DEPTH = 16;
    private static final int MAGIC = 0x4d544601; // MTF, format version 1
    private static final int BRANCH_MAGIC = 0x4d544201; // MTB, single branch with parent path

    private static final class Node {
        final String id;
        final Map<String, Node> children = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Node parent;
        String name;

        Node(String id, Node parent, String name) {
            this.id = id;
            this.parent = parent;
            this.name = name;
        }

        int depth() {
            int n = 0;
            for (Node p = parent; p != null; p = p.parent) n++;
            return n;
        }

        int height() {
            int h = 1;
            for (Node child : children.values()) h = Math.max(h, 1 + child.height());
            return h;
        }
    }

    private final Node root = new Node("", null, "");
    private final Map<String, Node> nodes = new HashMap<>();
    private final Map<String, String> assignments = new LinkedHashMap<>();

    ModTree() {
        nodes.put("", root);
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new IllegalArgumentException(reason);
    }

    private Node node(String id) {
        Node n = nodes.get(id);
        require(n != null, "分类不存在");
        return n;
    }

    private Node editable(String id) {
        Node n = node(id);
        require(n != root, "不能修改根目录");
        return n;
    }

    private static String cleanName(String name) {
        require(name != null, "请输入分类名称");
        int start = 0, end = name.length();
        while (start < end && Character.getType(name.charAt(start)) == Character.SPACE_SEPARATOR) start++;
        while (end > start && Character.getType(name.charAt(end - 1)) == Character.SPACE_SEPARATOR) end--;
        String s = name.substring(start, end);
        require(!s.isEmpty() && !s.equals(".") && !s.equals(".."), "分类名称无效");
        require(s.codePointCount(0, s.length()) <= 128, "分类名称最多 128 个字符");
        for (int i = 0; i < s.length();) {
            int c = s.codePointAt(i);
            require(c != '/' && c != '\\' && !Character.isISOControl(c)
                    && Character.getType(c) != Character.SURROGATE && c != 0x2028 && c != 0x2029,
                    "分类名称不能包含斜杠、换行或控制字符");
            i += Character.charCount(c);
        }
        return s;
    }

    private static void available(Node parent, String name, Node except) {
        Node existing = parent.children.get(name);
        require(existing == null || existing == except, "同一目录下已有同名分类");
    }

    private Node add(String id, Node parent, String name) {
        require(parent.depth() < MAX_DEPTH, "分类最多 16 层");
        available(parent, name, null);
        require(!nodes.containsKey(id), "分类标识重复");
        Node n = new Node(id, parent, name);
        parent.children.put(name, n);
        nodes.put(id, n);
        return n;
    }

    String create(String parent, String name) {
        return add(UUID.randomUUID().toString(), node(parent), cleanName(name)).id;
    }

    String ensure(String path) {
        require(path != null, "分类路径无效");
        if (path.isEmpty()) return "";
        String[] parts = path.split("/", MAX_DEPTH + 1);
        require(parts.length <= MAX_DEPTH, "分类最多 16 层");
        // Validate the entire import before creating even the first missing ancestor.
        for (int i = 0; i < parts.length; i++) parts[i] = cleanName(parts[i]);
        Node n = root;
        for (String part : parts) {
            Node next = n.children.get(part);
            n = next != null ? next : add(UUID.randomUUID().toString(), n, part);
        }
        return n.id;
    }

    void rename(String id, String name) {
        Node n = editable(id);
        String value = cleanName(name);
        available(n.parent, value, n);
        n.parent.children.remove(n.name);
        n.name = value;
        n.parent.children.put(value, n);
    }

    void move(String id, String parent) {
        Node n = editable(id);
        Node dest = node(parent);
        require(!under(parent, id), "不能移入自身或子分类");
        require(dest.depth() + n.height() <= MAX_DEPTH, "移动后分类超过 16 层");
        available(dest, n.name, n);
        n.parent.children.remove(n.name);
        n.parent = dest;
        dest.children.put(n.name, n);
    }

    void delete(String id) {
        Node n = editable(id);
        Node dest = n.parent;
        // Check every collision first. A child may inherit the deleted folder's name.
        for (Node child : n.children.values()) available(dest, child.name, n);
        dest.children.remove(n.name);
        nodes.remove(id);
        for (Node child : n.children.values()) {
            child.parent = dest;
            dest.children.put(child.name, child);
        }
        Iterator<Map.Entry<String, String>> it = assignments.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, String> entry = it.next();
            if (!entry.getValue().equals(id)) continue;
            if (dest == root) it.remove();
            else entry.setValue(dest.id);
        }
    }

    byte[] snapshotBranch(String id) throws IOException {
        return encode(editable(id));
    }

    void deleteBranch(String id) {
        Node n = editable(id);
        List<String> descendants = new ArrayList<>();
        collect(n, descendants);
        n.parent.children.remove(n.name);
        nodes.remove(id);
        for (String child : descendants) nodes.remove(child);
        assignments.values().removeIf(folder -> !nodes.containsKey(folder));
    }

    String restoreBranch(byte[] snapshot) throws IOException {
        DataInputStream in = checkedInput(snapshot, BRANCH_MAGIC);
        String parentPath = in.readUTF();
        ModTree saved = readTree(in);
        if (saved.root.children.size() != 1) throw new IOException("回收站分类结构无效");
        Node branch = saved.root.children.values().iterator().next();
        // Validate all conflicts before even creating a missing ancestor.
        try {
            Node dest = root;
            if (!parentPath.isEmpty()) {
                String[] parts = parentPath.split("/", MAX_DEPTH + 1);
                require(parts.length + branch.height() <= MAX_DEPTH, "恢复后分类超过 16 层");
                for (String part : parts) {
                    require(cleanName(part).equals(part), "原分类路径无效");
                    if (dest != null) dest = dest.children.get(part);
                }
            }
            if (dest != null) available(dest, branch.name, null);
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid.getMessage(), invalid);
        }
        saved.nodes.remove("");
        for (String id : saved.nodes.keySet()) {
            if (nodes.containsKey(id)) throw new IOException("分类已存在，不能重复恢复");
        }
        for (String key : saved.assignments.keySet()) {
            if (assignments.containsKey(key)) throw new IOException("模组已重新归类：" + key);
        }
        branch.parent = node(ensure(parentPath));
        branch.parent.children.put(branch.name, branch);
        nodes.putAll(saved.nodes);
        assignments.putAll(saved.assignments);
        return branch.id;
    }

    List<String> children(String parent) {
        List<String> ids = new ArrayList<>();
        for (Node child : node(parent).children.values()) ids.add(child.id);
        return ids;
    }

    String name(String id) {
        return node(id).name;
    }

    String parent(String id) {
        Node n = node(id);
        return n == root ? "" : n.parent.id;
    }

    String path(String id) {
        Node n = node(id);
        if (n == root || n.parent == root) return n.name;
        return path(n.parent.id) + "/" + n.name;
    }

    List<String> all() {
        List<String> ids = new ArrayList<>();
        collect(root, ids);
        return ids;
    }

    private static void collect(Node n, List<String> ids) {
        for (Node child : n.children.values()) {
            ids.add(child.id);
            collect(child, ids);
        }
    }

    boolean under(String candidate, String ancestor) {
        Node target = node(ancestor);
        for (Node p = node(candidate); p != null; p = p.parent) {
            if (p == target) return true;
        }
        return false;
    }

    void assign(String key, String folder) {
        require(key != null && !key.isEmpty() && key.length() <= 8192, "模组标识无效");
        if (node(folder) == root) assignments.remove(key);
        else assignments.put(key, folder);
    }

    String folder(String key) {
        String id = assignments.get(key);
        return id == null ? "" : id;
    }

    // Preorder guarantees parents appear first. No forward references or cycles on read.
    byte[] encode() throws IOException {
        return encode(root);
    }

    private byte[] encode(Node start) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CRC32 crc = new CRC32();
        DataOutputStream out = new DataOutputStream(new CheckedOutputStream(bytes, crc));
        List<String> ids = new ArrayList<>();
        Map<String, String> included = assignments;
        if (start == root) {
            out.writeInt(MAGIC);
        } else {
            out.writeInt(BRANCH_MAGIC);
            out.writeUTF(path(start.parent.id));
            ids.add(start.id);
            included = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : assignments.entrySet()) {
                if (under(e.getValue(), start.id)) included.put(e.getKey(), e.getValue());
            }
        }
        collect(start, ids);
        out.writeInt(ids.size());
        for (String id : ids) {
            Node n = node(id);
            out.writeUTF(id);
            out.writeUTF(n == start ? "" : n.parent.id);
            out.writeUTF(n.name);
        }
        out.writeInt(included.size());
        for (Map.Entry<String, String> e : included.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeUTF(e.getValue());
        }
        out.writeInt((int) crc.getValue());
        return bytes.toByteArray();
    }

    static ModTree decode(byte[] data) throws IOException {
        return readTree(checkedInput(data, MAGIC));
    }

    private static DataInputStream checkedInput(byte[] data, int magic) throws IOException {
        if (data == null || data.length < 16) throw new IOException("分类数据不完整");
        CRC32 crc = new CRC32();
        crc.update(data, 0, data.length - 4);
        int stored = new DataInputStream(new ByteArrayInputStream(data, data.length - 4, 4)).readInt();
        if ((int) crc.getValue() != stored) throw new IOException("分类数据校验失败");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, data.length - 4));
        if (in.readInt() != magic) throw new IOException("不支持的分类数据版本");
        return in;
    }

    private static ModTree readTree(DataInputStream in) throws IOException {
        ModTree t = new ModTree();
        try {
            int count = in.readInt();
            require(count >= 0, "分类数量无效");
            for (int i = 0; i < count; i++) {
                String id = in.readUTF();
                require(id.length() == 36 && UUID.fromString(id).toString().equals(id), "分类标识无效");
                Node parent = t.node(in.readUTF());
                String name = in.readUTF();
                require(cleanName(name).equals(name), "分类名称无效");
                t.add(id, parent, name);
            }
            count = in.readInt();
            require(count >= 0, "模组数量无效");
            for (int i = 0; i < count; i++) {
                String key = in.readUTF();
                String id = in.readUTF();
                require(!id.isEmpty() && !t.assignments.containsKey(key), "模组归类无效");
                t.assign(key, id);
            }
            require(in.available() == 0, "分类数据包含多余内容");
            return t;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("分类数据损坏", invalid);
        }
    }
}
