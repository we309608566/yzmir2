# 第一阶段引擎落地记录

## 模块边界
1. 引擎主循环与状态机：Mir2EngineStateMachine。
2. 会话与消息：InProcessMessageBus、Mir2SessionAdapter、LocalSimulationSession；同进程队列承载本地模拟/M2/LAN 消息。
3. 资源与场景：Mir2ResourceProvider、Mir2SceneRenderer。
4. 世界与玩法：Mir2LocalWorld 提供测试怪物生成、攻击扣血、死亡掉落、拾取进包。
5. 音频：Mir2AudioEngine 接口。
6. OpenGL ES：Mir2GlRenderer 接口；RenderLayer、SpriteRenderSpec 提供 L0-L3、缩放、锚点、深度及 2.5D 投影字段。
7. SQLite：Mir2SaveStore 角色表与背包表，背包写入使用事务。

## 第一阶段画布坐标约定
- 场景逻辑画布固定为原版 `800×600` 虚拟坐标；第一阶段不做动态逻辑分辨率适配。
- 地图投影、角色锚点、UI、摇杆和触摸热区均在该虚拟坐标系内定义。
- Android 屏幕只作为显示视口：按宽高比等比缩放并居中，剩余区域留黑边；触摸输入先逆变换回 `800×600` 坐标。
- 后续设备适配作为独立阶段处理，不修改当前原版场景坐标。

## 当前真实状态
现有 Mir2GameView 仍是 Canvas 实际绘制后端。本阶段新增 GLES 替换契约，不把接口误报为已完成 GLES 实现。MAP/WIX/WIL 解码和现有地图视口保留。素材根路径仍为 /storage/emulated/0/mir2，文件匹配应大小写不敏感。

## 后续集成
将本地世界/SQLite 接入游戏 HUD 的攻击拾取控件；随后以 GLSurfaceView + GLES 2.0 替换 Canvas 后端；LAN 房主/客机和双源补丁继续复用统一消息协议。
