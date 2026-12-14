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
- PC 客户端源码核实的默认逻辑画布为 **1024×768**；WinForms 设计器的 800×600 只是窗体初始客户区，运行时由默认启动参数覆盖。
- 若后续读取到启动器传入的 `ClientParamStr` 屏幕尺寸，则启动器参数优先于 1024×768 默认值。
- `Mir2GameView` 使用 1024×768 逻辑坐标，按 PC `IntegerFit` 规则等比缩放并居中；触摸输入先逆变换回逻辑坐标。
- 绘制、View 尺寸变化和触摸事件共用同一 viewport 变换计算，避免旋转/布局尺寸变化后的旧坐标缓存造成命中偏移。

## 当前真实状态
- `Mir2GameView` 仍使用 Canvas 实际绘制；`Mir2GlRenderer` 目前是接口，不是可运行的 GLES 后端。
- MAP/WIX/WIL 解码与地图场景绘制路径保留；地图加载线程通过安全发布将完整场景交给 UI 渲染线程。
- SQLite 角色存档已接入单机游戏生命周期：进入地图时尝试恢复同地图的有效可行走坐标，Activity 暂停时保存角色地图与坐标；真实背包尚未接入存档。
- 应用 ID 为 `com.mir2.android`，当前 PR 构建版本为 `0.0.4` / versionCode 15；已添加石雕龍风格启动图标资源。
- 素材根路径仍为 /storage/emulated/0/mir2，文件匹配应大小写不敏感。

## 后续集成
将本地世界/SQLite 接入游戏 HUD 的攻击拾取控件；随后以 GLSurfaceView + GLES 2.0 替换 Canvas 后端；LAN 房主/客机和双源补丁继续复用统一消息协议。


## 尺寸研究结论（2026-12-14）
- 用户提出的 800×600 原本是待验证猜测；现在已找到更匹配的 PC 客户端源码仓库：`we309608566/LyoMir2Client`。其 README 明确说明这是“盛大版热血传奇客户端”，运行时使用周年客户端的 `Data`、`Map`、`Wav` 资源，与本项目的十周年素材来源相符。
- `MirClient/Main.Designer.cs` 的 WinForms 设计器初始客户区为 800×600，但这不是最终运行画布：`MirClient/Main.cs` 的 `CreateDefaultStartupInfo()` 默认设置 `ScreenWidth=1024`、`ScreenHeight=768`；`ApplyStartupScreenSettings()` 随后用启动参数覆盖窗体 `ClientSize`。
- 启动结构 `MirClient.Protocol/Startup/MirStartupInfoRaw.cs` 含 `nScreenWidth` 与 `nScreenHegiht` 字段，`MirStartupInfo.FromRaw()` 将其解码为场景屏幕尺寸；因此若由启动器传入 ClientParamStr，实际分辨率可被启动器覆盖。
- `MirClient/Main.cs` 的绘制循环以启动信息的 `ScreenWidth/ScreenHeight` 作为逻辑尺寸；没有启动器覆盖时使用 1024×768。其 `D3D11ViewTransform.Create(..., IntegerFit)` 保持宽高比并居中显示，非整数倍时允许小数缩放。
- 因此，当前 Android 单机模拟流程没有传入原 PC 启动参数时，采用 **1024×768 作为默认逻辑画布** 有源码依据；未来接入启动参数后，再允许其覆盖默认值。当前 `Mir2GameView` 已按 1024×768 默认画布绘制，并将触摸坐标逆变换回逻辑坐标。
- 旧参考 `legend176/LegendOfMir2_VC` 的 `Define.h` 另有游戏裁剪区 800×492、登录尺寸 640×480；这是不同代码版本，不应覆盖本次找到的周年客户端配套源码结论。
- 另一个 `cocos2dx_LegendOfMir_pc_mobile` 仓库的 Cocos 配置也设为 1024×768，但它是独立参考项目，不作为当前 Android 工程的修改目标。
- 用户的 `we309608566/mir2` 仓库仍作为资源来源；当前检查到的资源仓库文件树未包含 PC 启动源码。原版尺寸依据来自独立 PC 客户端源码仓库 `LyoMir2Client`。
- 待进一步确认：周年客户端实际启动器在目标电脑上生成的 ClientParamStr 是否传入非默认分辨率；如有，应以启动器传入值覆盖 1024×768 默认值。


## 本轮验证安排
- `.github/workflows/android-pr-validation.yml` 在 PR 上运行 JVM 单元测试、Debug APK 构建并上传 APK artifact；该流程不合并 main、不发布 Release、不递增版本号。
- `.github/workflows/android-emulator-smoke.yml` 在 PR 上安装并启动应用，采集启动截图和 logcat。
- 以 GitHub Actions 对最新 PR head 的最终结果作为构建/模拟器验证依据；未完成的任务不标记为通过。
