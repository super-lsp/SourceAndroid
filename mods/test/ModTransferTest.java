package com.sourceandroid;

import java.io.IOException;
import java.util.*;

public final class ModTransferTest {
    private static void invalid(ModTree t, String input) throws Exception {
        try {
            ModTransfer.parse(t, input, Arrays.asList("a.vpk", "b.vpk"));
            throw new AssertionError("Invalid mapping accepted");
        } catch (IOException expected) { assert t.all().isEmpty(); }
    }
    public static void main(String[] args) throws Exception {
        ModTree t = new ModTree();
        invalid(t, "a.vpk\t正常\nb.vpk\t../文件");
        invalid(t, "a.vpk\t武器\nA.VPK\t角色");
        invalid(t, "a.vpk\t武器\n坏数据");
        ModTransfer result = ModTransfer.parse(t,
                "\ufeffA.VPK\t武器/近战/砍刀\r\nb.vpk\t武器/近战/砍刀\nother.vpk\t未安装",
                Arrays.asList("a.vpk", "b.vpk"));
        assert result.changed == 2 && result.skipped == 1;
        assert t.all().isEmpty();
        assert result.tree.path(result.tree.folder("a.vpk")).equals("武器/近战/砍刀");
        assert result.tree.all().size() == 3;
        assert result.tree.folder("b.vpk").equals(result.tree.folder("a.vpk"));
        assert ModTransfer.parse(result.tree, "a.vpk\t武器/近战/砍刀", Arrays.asList("a.vpk")).changed == 0;
        ModTree versions = new ModTree();
        versions.assign("a", versions.ensure("地图/测试/3.1/扩展"));
        versions.assign("b", versions.ensure("地图/测试/2.9"));
        versions.assign("c", versions.ensure("地图/另外/3.1"));
        assert ModTransfer.mixedVersions(versions, Arrays.asList("a", "b"), Arrays.asList("a")).contains("测试");
        assert ModTransfer.mixedVersions(versions, Arrays.asList("b", "c"), Arrays.asList("c")).isEmpty();
        assert ModTransfer.mixedVersions(versions, Arrays.asList("a", "b", "c"), Arrays.asList("c")).isEmpty();
        System.out.println("ModTransfer OK");
    }
}
