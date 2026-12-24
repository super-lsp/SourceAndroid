package com.sourceandroid;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class LanRoomTest {
    private static void reject(String text) {
        try {
            LanRoom.parse(text);
            throw new AssertionError("Accepted: " + text);
        } catch (IllegalArgumentException expected) {
            assert expected.getMessage() != null && !expected.getMessage().isEmpty();
        }
    }

    public static void main(String[] args) {
        LanRoom bare = LanRoom.parse(" \n10.0.0.1 \r\n");
        assert bare.address.equals("10.0.0.1:27015");
        assert bare.mapName.isEmpty();
        assert LanRoom.parse("100.64.0.2:00001").address.equals("100.64.0.2:1");
        assert LanRoom.parse("172.16.1.2:65535").address.equals("172.16.1.2:65535");
        assert LanRoom.parse(bare.invite()).address.equals("10.0.0.1:27015");
        LanRoom named=LanRoom.parse("  HOsT-01.Local:02715  ");
        assert named.address.equals("host-01.local:2715");
        assert LanRoom.parse(named.invite()).address.equals(named.address);
        assert LanRoom.parse("my-pc").address.equals("my-pc:27015");
        assert LanRoom.parse("Room.Tailnet.ts.net").address.equals("room.tailnet.ts.net:27015");
        assert LanRoom.parse("HOST.local:1").address.equals("host.local:1");
        assert LanRoom.recent(Arrays.asList(named),LanRoom.parse("HOST-01.local:2715")).size()==1;
        for(String invalid:Arrays.asList("server..lan","server.","-a.lan","a-.lan","name.lan:0",
            ".local","name.local:-1","name.local:65536","user@server","host#abc","host/abc",
            "server.lan;quit","host\n+exec x","my_pc","LoCaLhOsT:27015","127.1","0x7f000001",
            String.join("",Collections.nCopies(64,"x"))+".lan",
            String.join("",Collections.nCopies(60,"a"))+"."+String.join("",Collections.nCopies(61,"b")))) reject(invalid);
        for (String untrusted : Arrays.asList("a\n+quit", "http://example.org", "a\u202eb",
                "a｜地址：10.0.0.2", "a\n", String.join("", Collections.nCopies(97, "x")))) {
            LanRoom host = new LanRoom("10.0.0.1", untrusted);
            assert host.invite().equals(bare.invite());
        }
        try {
            new LanRoom("10.0.0.1;quit", "c1m1_hotel");
            throw new AssertionError("Accepted command in host address");
        } catch (IllegalArgumentException expected) {
            assert expected.getMessage() != null;
        }
        for (String title : Arrays.asList("死亡中心 · 1. 酒店", "c1m1_hotel", "extra/new-map",
                "[Mod] Dawn's End: Part 1! 🌙", "返乡「夜」· 新版（测试）", "地图 A+B")) {
            LanRoom host = new LanRoom("192.168.43.1:27016", title);
            String text = host.invite();
            assert text.contains(title) && text.contains("192.168.43.1:27016");
            LanRoom joined = LanRoom.parse(text);
            assert joined.mapName.equals(title);
            assert joined.address.equals("192.168.43.1:27016");
            reject(text + " junk");
            reject(text + "\n10.0.0.2");
            reject(text.replace(title, "+exec cfg"));
            reject(text.replace(title, "a;quit"));
            reject(text.replace(title, "a\n+quit"));
            reject(text.replace(title, "https://example.org"));
            reject(text.replace(title, "a\u202eb"));
            reject(text.replace("27016", "0"));
        }

        for (String text : new String[] {
            null, "", " ", "localhost", "localhost.localdomain", "x.localhost", "https://10.0.0.1", "10.0.0.1/path",
            "10.0.0.1;quit", "+connect 10.0.0.1", "10.0.0.1\n+exec x", "10.0.0.1\0",
            "10.0.0.1 10.0.0.2", "10.0.0.1:123:4", "10.0.0.1:-1", "10.0.0.1:0",
            "10.0.0.1:65536", "10.0.0.1:9999999999999999", "10.0.0.1:", "10.0.0.1:２",
            "[::1]:27015", "0.1.2.3", "127.1.2.3", "224.0.0.1", "255.255.255.255",
            "10.0.001.1", "10.0.0.256", "10.0.0", "10.0..1", "10.0.0.1.", "x" + bare.invite()
        }) reject(text);

        List<LanRoom> old = Collections.emptyList();
        for (int i = 1; i <= 10; i++) old = LanRoom.recent(old, new LanRoom("10.0.0." + i, null));
        assert old.size() == 8;
        assert old.get(0).address.equals("10.0.0.10:27015");
        assert old.get(7).address.equals("10.0.0.3:27015");
        LanRoom updated = new LanRoom("10.0.0.4:27015", "c2m1_highway");
        List<LanRoom> next = LanRoom.recent(old, updated);
        assert old.get(0).address.equals("10.0.0.10:27015");
        assert next.size() == 8 && next.get(0) == updated;
        assert next.get(1).address.equals("10.0.0.10:27015");
        assert next.get(7).address.equals("10.0.0.3:27015");
        assert LanRoom.recent(Arrays.asList(bare, bare), new LanRoom("10.0.0.1:2", "")).size() == 2;
        System.out.println("LanRoomTest OK");
    }
}
