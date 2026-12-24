package com.sourceandroid;

import java.util.Collections;
import java.util.List;

public final class LanMapsTest {
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        String limit = String.join("", Collections.nCopies(128, "m"));
        for (String map : new String[]{"c1m1_hotel", "_map-01", "workshop/1234/Room-2", limit})
            check(LanMaps.valid(map), "rejected " + map);
        for (String bad : new String[]{null, "", "a/", "/a", "a//b", "../b", "a\\b", "map.bsp",
                "a b", "a\tb", "a\n", "a;quit", "a\"b", "-game", "+exec", "a|b", limit + "a"})
            check(!LanMaps.valid(bad), "unsafe code " + bad);

        LanMaps maps = new LanMaps();
        maps.addOfficial("c1m1_hotel", "死亡中心 · 1. 酒店");
        maps.addOfficial("c1m2_streets", "死亡中心 · 2. 街道");
        maps.addOfficial("c2m1_highway", "黑色嘉年华 · 1. 高速公路");
        maps.addOfficial("c10m1_caves", "死亡丧钟 · 1. 收费公路");
        List<LanMaps.Item> chapters = maps.search(false, "");
        check(chapters.size() == 4 && chapters.get(2).map.equals("c2m1_highway"), "campaign order");
        check(chapters.get(0).group.equals("死亡中心") && chapters.get(1).name.equals("2. 街道"), "group");
        check(maps.search(false, "死亡中心").size() == 2, "campaign search");
        check(maps.search(false, " 酒店  C1M1 ").get(0).label.equals("死亡中心 · 1. 酒店"), "chapter search");

        maps.addInstalled("M10", "城市 2");
        maps.addInstalled("M2", "城市 2");
        maps.addInstalled("M1", "城市 10");
        maps.addInstalled("m2", "重复");
        maps.addInstalled("C1M1_HOTEL", "重复");
        maps.addInstalled("bad;quit", "恶意");
        maps.addInstalled("M99999999999999999999", "城市 2");
        maps.addInstalled("workshop/1/arena", "\n测\u202E试\t地图\u0000");
        maps.addInstalled("other", null);
        maps.sortInstalled();
        List<LanMaps.Item> city = maps.search(true, "城市");
        check(city.size() == 4 && city.get(0).map.equals("M2") && city.get(1).map.equals("M10")
                && city.get(3).map.equals("M1"), "natural order across groups and maps");
        check(maps.search(true, "").size() == 6, "invalid and duplicate codes");
        check(maps.search(true, "other").get(0).label.equals("other"), "fallback");
        LanMaps.Item custom = maps.search(true, "测 ARENA").get(0);
        check(custom.label.contains("workshop/1/arena") && !custom.label.matches("(?s).*[\\p{Cc}\\p{Cf}].*"),
                "safe installed label including map code");
        LanMaps addons = new LanMaps();
        addons.addInstalled("zc1_m1", "广州增城");
        addons.addInstalled("m10_ls_lfsjq_cxf_nd", "广西灵山");
        addons.addInstalled("m3_ls_zslyey_nd", "广西灵山");
        addons.addInstalled("tumtara_l4d1_legacy", "13");
        addons.sortInstalled();
        check(addons.search(true, "增城 第1章").get(0).map.equals("zc1_m1"), "numbered local chapters");
        check(addons.search(true, "灵山").get(0).name.equals("第3章"), "chapter prefix");
        check(addons.search(true, "灵山").get(1).label.equals("广西灵山 · 第10章"), "invitation title");
        check(addons.search(true, "tumtara").get(0).name.equals("tumtara_l4d1_legacy"), "unknown chapter");
        System.out.println("LanMapsTest OK");
    }
}
