# Steam 下载自动选线

- `RoutePolicy.java` 根据已完成分块的速度、并发负载和近期失败情况选择节点。
- `RouteBridge.java` 将下载会话、重试和结束事件传给策略和统计组件。
- `RouteStats.java` 计算最近 8 秒的下载速度和预计剩余时间。

只有这三个类及其内部类会打入 `classes7.dex`。其余 Java 文件用于离线测试。

[构建和测试方法](../README.md) · [补丁接入点](../route_patch.py) · [下载测试版](https://github.com/super-lsp/SourceAndroid/releases/tag/v0.1.9-zh-CN-route.1)
