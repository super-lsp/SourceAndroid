package com.sourceandroid;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.regex.Pattern;

/** A copied invite is display text. Only the validated address goes to the launcher. */
final class LanRoom {
    private static final String PREFIX = "求生之路2 联机邀请";
    private static final String MAP = "｜地图：";
    private static final String ADDRESS = "｜地址：";
    private static final Pattern OCTET = Pattern.compile("0|[1-9][0-9]{0,2}");
    private static final Pattern UNSAFE_TITLE = Pattern.compile(
            "[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}｜;]|://|\\bwww\\.|(?:^| )\\+[a-z]|^ *connect +",
            Pattern.CASE_INSENSITIVE);

    final String address;
    final String mapName;

    LanRoom(String address, String mapName) {
        this.address = canonicalAddress(clean(address));
        // A third-party map can have an arbitrary title. Never let it prevent hosting.
        this.mapName = mapName != null && mapName.length() <= 96 && !UNSAFE_TITLE.matcher(mapName).find()
                ? mapName.trim() : "";
    }

    private static String clean(String value) {
        if (value == null) return "";
        if (value.length() > 512) throw new IllegalArgumentException("联机信息过长");
        // String.trim() would silently remove NUL and other control characters too.
        return value.replaceAll("^[ \\t\\r\\n]+|[ \\t\\r\\n]+\\z", "");
    }

    private static String canonicalAddress(String text) {
        int colon = text.indexOf(':');
        String host = colon < 0 ? text : text.substring(0, colon);
        String error = "请输入房主 IP、主机名或完整邀请";
        if (host.matches("[0-9.]+")) {
            String[] parts = host.split("\\.", -1);
            if (parts.length != 4) throw new IllegalArgumentException(error);
            for (String part : parts) {
                if (!OCTET.matcher(part).matches() || Integer.parseInt(part) > 255)
                    throw new IllegalArgumentException(error);
            }
            int first = Integer.parseInt(parts[0]);
            if (first == 0 || first == 127 || first >= 224)
                throw new IllegalArgumentException("请使用房主可连接的地址");
        } else {
            for (String label : host.split("\\.", -1)) {
                if (!label.matches("[A-Za-z0-9-]{1,63}") || label.startsWith("-") || label.endsWith("-"))
                    throw new IllegalArgumentException(error);
            }
            host = host.toLowerCase(Locale.ROOT);
            if (host.equals("localhost") || host.endsWith(".localhost") || host.equals("localhost.localdomain")
                    || host.matches("(?:0x[0-9a-f]+|[0-9]+)(?:\\.(?:0x[0-9a-f]+|[0-9]+))*"))
                throw new IllegalArgumentException("请使用房主可连接的地址");
        }
        String number = colon < 0 ? "27015" : text.substring(colon + 1);
        int port = number.matches("[0-9]{1,5}") ? Integer.parseInt(number) : 0;
        if (port < 1 || port > 65535) throw new IllegalArgumentException("端口范围为 1 到 65535");
        String result = host + ":" + port;
        // LaunchArguments.validLanAddress requires fewer than 128 characters including the port.
        if (result.length() >= 128) throw new IllegalArgumentException("房主地址过长");
        return result;
    }

    String invite() {
        return PREFIX + (mapName.isEmpty() ? "" : MAP + mapName) + ADDRESS + address;
    }

    static LanRoom parse(String pasted) {
        String text = clean(pasted);
        if (!text.startsWith(PREFIX)) return new LanRoom(text, "");
        int split = text.indexOf(ADDRESS);
        if (split >= PREFIX.length()) {
            String name = text.startsWith(PREFIX + MAP) && split > PREFIX.length() + MAP.length()
                    ? text.substring(PREFIX.length() + MAP.length(), split) : "";
            LanRoom room = new LanRoom(text.substring(split + ADDRESS.length()), name);
            if (room.invite().equals(text)) return room;
        }
        throw new IllegalArgumentException("请粘贴完整邀请、房主 IP 或主机名");
    }

    static List<LanRoom> recent(List<LanRoom> old, LanRoom newEntry) {
        Map<String, LanRoom> byAddress = new LinkedHashMap<>();
        byAddress.put(newEntry.address, newEntry);
        for (LanRoom room : old) {
            byAddress.putIfAbsent(room.address, room);
            if (byAddress.size() == 8) break;
        }
        return new ArrayList<>(byAddress.values());
    }
}
