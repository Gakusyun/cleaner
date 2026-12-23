# Cleaner 模组开发任务说明（给实现 Agent）

## 1. 目标

为 Minecraft Java 版 **26.4.1** 的 Fabric 服务端实现一个「掉落物清理 + 公共垃圾桶」模组。
模组只需要在服务端运行，**不要求客户端安装**（原版客户端即可进入并正常使用界面）。

功能概述：

- 每隔一段时间自动清理世界中的掉落物（`ItemEntity`），**不是销毁**，而是收进一个全服共享的“公共垃圾桶”。
- 玩家用指令 `/trash` 打开公共垃圾桶界面，从里面拿取物品（**只能取，不能放**）。
- 到下一次定时清理时，公共垃圾桶里上一轮还没被拿走的物品会被清空，并换成这一轮新收进来的掉落物。
- 垃圾桶数据跨服务器重启保留。

## 2. 模板与项目信息

- 模板目录：`/home/Gakusyun/cleaner`（Fabric 官方 example mod 结构）
- mod id：`cleaner`；Java 包：`com.chikika`；主入口类：`com.chikika.Cleaner`
- Minecraft：`26.4.1`；Fabric Loader：`0.20.1`；Java：`25`（`build.gradle` 已设置 `release = 25`）
- Fabric API：`0.170.1+26.4.1`；Loom：`1.20-SNAPSHOT`
- 模板使用 `splitEnvironmentSourceSets()`，含 `src/client`；本模组是纯服务端功能，可删除/忽略客户端入口与客户端 mixin，并清理 `fabric.mod.json` 中对应的 client 入口、client mixin 配置（保持 `environment` 为 `*` 或按需，但不要因缺少客户端类导致加载报错）。
- 需要修改 `fabric.mod.json` 里的占位 name/description/authors 等；模板里的 `ExampleMixin`、`ExampleClientMixin`、`Hello Fabric world!` 日志等示例代码应删除或替换为实际实现。
- 版本号维持 `1.0.0` 或按需更新，产物 jar 为 `cleaner-<version>.jar`。

## 3. 功能需求（必须）

### 3.1 定时清理

- 默认每 **300 秒**（5 分钟）清理一次，可配置。
- 到点后按顺序执行：
  1. 先清空上一轮公共垃圾桶中残留的全部物品（真正删除）。
  2. 扫描**所有已加载维度**（`server.getAllLevels()`，包括 overworld / the_nether / the_end 等）中的掉落物实体（`ItemEntity`）。
  3. 读取每个掉落物的 `ItemStack`（保留完整组件/NBT：附魔、自定义名称、耐久、custom_data 等），然后移除该实体（`discard()`）。
  4. 将物品合并进新的公共垃圾桶列表（只有「相同物品 + 相同组件」才合并；按该物品最大堆叠数拆分/合并）。
- 只处理已加载的实体，**不要为了清理去加载区块**。
- 计时基于服务端 tick（20 tick = 1 秒）；服务器因无人暂停 tick（`pause-when-empty-seconds`）时计时自然暂停，可接受。
- 如果本轮没有清到任何掉落物：上一轮垃圾桶残留仍要在本轮开始时清空（这是需求的一部分）。

### 3.2 公共垃圾桶界面与指令

- 指令 `/trash`：任何玩家都可使用（权限等级 0），打开第 1 页公共垃圾桶界面。
- 指令 `/trash <page>`：打开指定页（可选参数，整数 ≥ 1；越界时钳制到合法页）。
- 界面为 6 行箱子（54 格/页），标题包含「公共垃圾桶」和页码（如 `公共垃圾桶 (第 1/3 页)`）。
- 翻页：每页 54 格；本轮物品超过 54 格时通过 `/trash <页码>` 翻页查看，**不得静默丢弃超出的物品**。页数在一轮清理周期内保持稳定，已取走的格子显示为空。
- 所有玩家看到的是同一个公共垃圾桶；一个玩家取走物品后，其他玩家已打开的界面应同步更新（至少下一个服务端 tick 内）。
- 清理发生时如果还有玩家开着垃圾桶界面：**推荐直接关闭这些界面**并给这些玩家一条提示，避免他们从旧界面拿取；也可刷新为新内容，但必须保证不出现物品复制或丢失。

### 3.3 只能取，不能放（重要）

垃圾桶格子只允许“取出到玩家背包/光标”，禁止任何放入/交换行为。至少覆盖以下原版操作：

- **允许**：
  - 光标为空时左键垃圾桶格：拿起整组；
  - 光标为空时右键垃圾桶格：拿起半组（向上取整，原版行为）；
  - Shift+左键垃圾桶格：整组快速移到玩家背包（放不下的部分留在垃圾桶格）；
  - 玩家在垃圾桶界面里整理自己的背包、把光标上的物品放回自己背包、关闭界面（光标物品按原版退回背包或掉落）。
- **必须取消/阻止**：
  - 光标上有物品时点击垃圾桶格（会放入或交换）；
  - Shift+左键玩家背包格试图把物品移入垃圾桶；
  - 数字键交换（swap）到垃圾桶格；
  - 拖拽分堆（quick_craft）涉及垃圾桶格；
  - 双击收集（pickup_all）涉及垃圾桶格（简单起见可一律取消）；
  - 创造模式中键复制（clone）到垃圾桶格；
  - 从垃圾桶格 Q 丢弃（throw）可直接取消。
- 任何被禁止的操作不得改变垃圾桶数据或玩家物品。
- 合法取走后要**立刻**更新全局数据并持久化，避免玩家“取走后立刻关界面/掉线/服务器崩溃”造成物品复制（例如已取走的物品还留在旧数据里）。

### 3.4 清理前提醒与消息

- 默认在清理前 **10 秒**在聊天栏提醒在线玩家（`warning_seconds`，0 表示不提醒）。为避免刷屏，可以仅当“地面有掉落物或垃圾桶非空”时提醒。
- 清理完成后如确实有清理/清空发生，向在线玩家广播结果（例如清理了多少掉落物、提示用 `/trash` 领取）。
- 消息使用中文（服务器是中文环境）。
- 可选的倒计时（BossBar / ActionBar）不是必须。

### 3.5 配置

- 配置文件位于服务端 `config/cleaner.json`（首次启动/首次使用自动生成默认值）。至少包含：
  - `enabled`（默认 `true`，是否启用定时清理）
  - `interval_seconds`（默认 `300`，清理间隔秒数，建议最小值 10）
  - `warning_seconds`（默认 `10`，清理前提醒秒数，0 = 关闭提醒）
- 可选字段：`skip_named_items`（默认 `false`，带自定义名称的掉落物是否不清理）、消息文本自定义等。
- 可选管理指令（建议实现，便于测试/运维，权限等级 ≥ 2）：
  - `/cleaner now`：立即执行一次清理（与定时清理逻辑一致）
  - `/cleaner reload`：重载配置文件
- `/trash` 对所有玩家开放；`/cleaner` 子命令仅 OP / 权限等级 2 以上可用（控制台也可用）。

### 3.6 持久化

- 公共垃圾桶内容（含物品完整组件）保存在世界存档中（如主世界的 `SavedData`，`world/data/cleaner.dat` 等），服务器重启后仍然保留，直到下一轮清理。
- 服务器正常停服或崩溃后重启，不得丢失垃圾桶里未被取走的物品，也不得出现已取走物品“复活”（复制）。
- 倒计时无需持久化（重启后从 0 重新计时可以接受）。
- 数据变化时及时标记 dirty 以便保存。

## 4. 实现建议（可自行选择等价方案）

- 注册：`Cleaner implements ModInitializer`，在 `onInitialize()` 中：
  - 用 `ServerTickEvents.END_SERVER_TICK` 处理计时、警告、清理（全部在主线程执行）。
  - 用 `CommandRegistrationCallback` 注册 `/trash` 与 `/cleaner` 指令。
  - 配置读写可用 Fabric API 自带工具或简单 JSON 解析；不要为此引入非必要依赖。
- 清理实现：遍历 `MinecraftServer#getAllLevels()`，对每个 `ServerLevel` 遍历已加载的 `ItemEntity`（注意不要用会触发区块加载的 API）；`itemEntity.getItem()` 得到 `ItemStack`，先 `copy()`，再 `itemEntity.discard()` 移除实体。
- 数据结构：垃圾桶为一个有序的 `ItemStack` 列表（或按页的 54 格数组），空格用 `ItemStack.EMPTY` 表示；**本轮周期内不要删除元素导致其他玩家界面索引错位**（取走的格子置空即可）。
- 界面实现思路（不强制）：
  - 使用原版 `ChestMenu` / `MenuType.GENERIC_9x6` + `SimpleMenuProvider` 打开界面，不需要自定义客户端界面/网络包，原版客户端即可显示。
  - 用自定义 `Container` 包装垃圾桶数据（每页 54 格）供菜单使用；或为每个打开的菜单维护容器，并在变更时同步其他已打开的菜单。
  - 点击拦截：可用 Mixin 注入 `AbstractContainerMenu` 的点击处理入口，或自定义 `ChestMenu` 子类重写点击入口；按第 3.3 节规则判断槽位（垃圾桶槽 0–53、玩家背包槽 54–89）与点击类型后取消非法操作；合法操作可放行原版逻辑或手动完成物品转移后立刻更新数据。
  - 注意区分点击界面外 / 点击玩家槽等情况，不要误拦截玩家整理背包；具体签名以 26.4.1 实际源码为准。
  - 多玩家同步：可以让所有打开的菜单共享同一个 `Container` 实例（原版菜单每 tick `broadcastChanges` 会同步容器变化），并在数据变更时触发 `broadcastChanges`；或维护已打开菜单列表逐个刷新。
  - 清理重置时：遍历在线玩家，如果其当前打开的菜单是本模组的垃圾桶菜单，先 `closeContainer()`，再替换数据。
- 26.4.1 API 注意：
  - 模板里资源标识符是 `net.minecraft.resources.Identifier`（不是旧版 `ResourceLocation`）；`fabric.mod.json` 依赖 `minecraft: "~26.4.1"`。
  - 26.4.1 的 `ItemStack` 使用数据组件（`DataComponentPatch` / `ItemStack.CODEC`），序列化请用 `ItemStack.CODEC` + `NbtOps` / `RegistryOps`，不要手拼旧版 NBT。
  - 菜单、`SavedData`、命令注册等具体方法名请先用 Loom（如 `./gradlew genSources` 或查看 `~/.gradle/caches` 中的 26.4.1 映射源码）确认，不要直接照搬 1.20/1.21 旧代码。
  - Java 25 语言级别；Fabric API `0.170.1+26.4.1`；Loom `1.20-SNAPSHOT`。

## 5. 构建、部署与验证

- 构建：`cd /home/Gakusyun/cleaner && ./gradlew build`（首次需联网下载依赖）。产物：`build/libs/cleaner-1.0.0.jar`（部署用不带 `-sources` 的 jar）。
- 部署到服务器：
  - 服务器目录：`/home/Gakusyun/skyblock`
  - 服务器运行在 tmux 会话 `skyblock`；先在控制台输入 `stop` 停服（等世界保存完毕），再按 `CLAUDE.md` 中的 Java 25 命令启动（或 `start.sh`）。
  - 把 jar 复制到 `/home/Gakusyun/skyblock/mods/`；**不要动**现有 mod（尤其名称带空格/中文括号的 jar）。
  - 部署前备份 `world/`（已有备份：`/home/Gakusyun/skyblock/backups/world-2026-12-23-before-trash`）。
  - 不要把 `server.properties` 里的 `management-server-secret` 复制到文档、日志或提交中。
  - 该服务器目录不是 git 仓库。
- 验收测试清单：
  1. 服务端正常启动，`logs/latest.log` 无 `cleaner` 相关报错/崩溃；未装 mod 的原版客户端可进入。
  2. 人工丢几组带附魔/改名的物品，等待清理间隔（或 `/cleaner now`）：地面实体消失，`/trash` 中能看到完整物品且可取出。
  3. 分别验证：左键/右键拿取、Shift+左键拿取；光标持物点击垃圾桶格、Shift+左键背包物品、数字键交换、拖拽、双击、Q 均无法把物品放进垃圾桶。
  4. 两个玩家同时打开 `/trash`，A 取走物品后 B 的界面同步更新；B 无法拿到同一件物品。
  5. 等到下一轮清理：上一轮未被取走的物品消失，新掉落物出现；清理时开着的垃圾桶界面被关闭并提示。
  6. 清理前 10 秒有提醒消息；`warning_seconds=0` 可关闭。
  7. 重启服务器后（下一轮清理前）垃圾桶内容仍在，且不会重复出现已被取走的物品。
  8. 掉落物数量超过 54 格时能正确分页（`/trash 2` 等），不丢物品。
  9. 性能：清理时只遍历已加载实体，无明显卡顿（可观察 spark/日志）。

## 6. 交付

- 修改后的 `/home/Gakusyun/cleaner` 源码、构建成功的 `cleaner-1.0.0.jar`，以及一份简短实现说明（命令、配置项、测试结果、已知限制）。
- 若任务包含部署：部署到 `/home/Gakusyun/skyblock/mods/` 并重启验证，报告实际日志与测试结果；服务器有玩家在线时先确认再重启。
