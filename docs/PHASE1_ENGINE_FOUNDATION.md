# 第一阶段引擎落地记录

## 模块边界
1. 引擎主循环与状态机：Mir2EngineStateMachine。
2. 会话与消息：InProcessMessageBus、Mir2SessionAdapter、LocalSimulationSession；同进程队列承载本地模拟/M2/LAN 消息。
3. 资源与场景：Mir2ResourceProvider、Mir2SceneRenderer。
4. 世界与玩法：Mir2LocalWorld 提供测试怪物生成、攻击扣血、死亡掉落、拾取进包。
5. 音频：Mir2AudioEngine 接口。
6. OpenGL ES：Mir2GlRenderer 接口；RenderLayer、SpriteRenderSpec 提供 L0-L3、缩放、锚点、深度及 2.5D 投影字段。
7. SQLite：Mir2SaveStore 角色表与背包表，背包写入使用事务。

## 当前真实状态
现有 Mir2GameView 仍是 Canvas 实际绘制后端。本阶段新增 GLES 替换契约，不把接口误报为已完成 GLES 实现。MAP/WIX/WIL 解码和现有地图视口保留。素材根路径仍为 /storage/emulated/0/mir2，文件匹配应大小写不敏感。

## 后续集成
将本地世界/SQLite 接入游戏 HUD 的攻击拾取控件；随后以 GLSurfaceView + GLES 2.0 替换 Canvas 后端；LAN 房主/客机和双源补丁继续复用统一消息协议。
