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
- **原版画布尺寸尚未确认**，禁止将 800×600、800×492 或 640×480 直接写成十周年客户端的最终尺寸。
- `Mir2GameView` 当前保留旧工程的临时 800×480 渲染基准，仅用于避免本次误改继续影响画面；它也不是已验证的原版尺寸。
- 后续应按登录、选服、选角、游戏场景分别读取原版源码/配置/窗口初始化与控件坐标，形成场景尺寸证据表，再抽象成可配置 viewport。
- 设备像素与逻辑坐标分离的方案可以保留，但缩放、裁剪、居中规则必须等场景尺寸和原版显示策略确认后再定。

## 当前真实状态
现有 Mir2GameView 仍是 Canvas 实际绘制后端。本阶段新增 GLES 替换契约，不把接口误报为已完成 GLES 实现。MAP/WIX/WIL 解码和现有地图视口保留。素材根路径仍为 /storage/emulated/0/mir2，文件匹配应大小写不敏感。

## 后续集成
将本地世界/SQLite 接入游戏 HUD 的攻击拾取控件；随后以 GLSurfaceView + GLES 2.0 替换 Canvas 后端；LAN 房主/客机和双源补丁继续复用统一消息协议。


## 尺寸研究结论（2026-12-14）
- 用户的 800×600 是待验证猜测，不是既定参数。
- `legend176/LegendOfMir2_VC` 的 `LegendOfMir2_Client/Define.h` 定义 `_CLIP_WIDTH=800`、`_CLIP_HEIGHT=492`，并另定义 `_LOGIN_SCREEN_WIDTH=640`、`_LOGIN_SCREEN_HEIGHT=480`。这证明该参考版本区分游戏裁剪区和登录界面，但不能外推到十周年客户端。
- 用户的 `we309608566/mir2` 资源仓库包含 Data/WIX/WIL/MAP 等资源，但当前检查到的跟踪文件树没有 `Mir2Config.ini`、`_LOGIN_SCREEN_WIDTH`、`_CLIP_WIDTH` 等可确认窗口尺寸的原版配置/源码证据。
- 另一个参考仓库 `we309608566/cocos2dx_LegendOfMir_pc_mobile` 的 `client/config.json` 与 `client/MirApp/config.json` 都将 Cocos 项目初始窗口设为 1024×768；`ConfigParser.cpp` 在配置缺失时默认 960×640。这是该 Cocos 工程自己的窗口/设计尺寸，不能当作十周年原版客户端尺寸，但证明同一传奇相关工程也存在独立的项目画布设定。
- 当前 Android 工程的测试依赖为 JUnit 4.13.2；已为 MAP 解码器补充尺寸上限和瓦片总量上限测试。
- `we309608566/yzmir2` 是当前 Android Kotlin 工程；本轮已撤销将 `Mir2GameView` 强制固定为 800×600 的改动。临时 800×480 仅为旧代码的过渡回退，不能作为原版结论。
- 待查证材料：十周年客户端 EXE/DLL 的窗口创建与 DirectDraw/Direct3D 初始化、配置文件（如 Mir2Config.ini/Mir2Test.ini 或该版本实际配置名）、登录/游戏窗口客户区截图与资源坐标配置。
