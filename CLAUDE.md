# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概览

Fabric 服务端模组 `cleaner`（包 `com.chikika`，入口 `com.chikika.Cleaner`），面向 Minecraft Java **26.4.1**、Java **25**、Fabric Loader 0.20.1、Fabric API 0.170.1+26.4.1、Loom 1.20-SNAPSHOT（版本见 `gradle.properties`）。

- 定时把已加载维度里的 `ItemEntity` 收进全服共享的「公共垃圾桶」，玩家用 `/trash` 打开界面**可取出也可放入物品**。
- 每次定时清理先清空上一轮垃圾桶残留，再放入这一轮新收的掉落物；垃圾桶数据跨重启保留。
- 纯服务端功能，无 mixin、无客户端源码（`src/client` 只是空的遗留目录）；`fabric.mod.json` 只有 `main` 入口，必须保证不装 mod 的原版客户端能正常进入和操作界面。不要引入需要客户端安装的自定义界面/网络包/资源。
- 构建产物为 `build/libs/cleaner-1.1.0.jar`（部署用不带 `-sources` 的 jar）。

## 常用命令

- 构建（编译 + jar + sources jar）：`./gradlew build`
- 清理构建：`./gradlew clean build`
- 启动开发服务器：`./gradlew runServer`
- 查看 26.4.1 映射源码以确认 API：`./gradlew genSources`，或查看 `~/.gradle/caches` 中的反编译源码
- 没有自动化测试框架或 `test` 任务；`./gradlew build` 只做编译和打包，功能验证需按下方「验证」在真实服务端手动完成。
- CI（`.github/workflows/build.yml`）在 JDK 25 上运行 `./gradlew build` 并上传 `build/libs/`。

## 架构

入口 `Cleaner.onInitialize()` 只负责注册事件，所有状态集中在 `CleanerManager`：

- `ServerLifecycleEvents.SERVER_STARTED` / `SERVER_STOPPED` → `CleanerManager` 加载/释放静态状态（`server`、`config`、`trash`、计时器）。
- `ServerTickEvents.END_SERVER_TICK` → `CleanerManager.onServerTick`（计时、警告、清理，全部在主线程）。
- `CommandRegistrationCallback` → `CleanerCommands`。

**`CleanerManager`：配置、计时与清理**

- 配置在 `<服务端目录>/config/cleaner.json`，由 `config/CleanerConfig` 读写：`enabled`（默认 `true`）、`interval_seconds`（默认 300，钳制 10–300）、`warning_seconds`（默认 10，钳制 0–interval，0 关闭）、`skip_named_items`（默认 `false`）。
- 上限 300 秒是因为原版掉落物 6000 tick（300 秒）后消失；清理实际在 `interval_ticks - 2`（`CLEANUP_SAFETY_MARGIN_TICKS`）触发，避免周期开始时的掉落物被原版先销毁。`enabled=false` 或 `server.isPaused()` 时 tick 直接返回（无人暂停时计时自然暂停）。
- 警告只广播一次（`warningSent`），且仅当 `hasItemsToClean()` 为真（垃圾桶非空或存在可清理的掉落物）。
- `performCleanup()` 顺序固定：关闭在线玩家打开的 `TrashMenu`（随后单独提示已刷新）→ `trash.clear()` 清上一轮 → 遍历 `server.getAllLevels()`，只扫描各维度已加载实体（`level.getAllEntities()`，不触发区块加载），先快照 `ItemEntity` 列表再逐个拷贝 `ItemStack` 并 `discard()` → `mergeStacks()` 用 `ItemStack.isSameItemSameComponents` 合并并按最大堆叠数拆分 → `trash.replaceWith()` → 强制保存 → 广播结果。没有新掉落物时仍会清空旧垃圾桶。`skip_named_items` 跳过 `getCustomName() != null` 的掉落物。
- `/cleaner now` 与 `/cleaner reload` 需要权限等级 2（`CommandPermissionLevels.LEVEL_GAMEMASTERS`），控制台可用；`now` 走同一 `performCleanup` 并重置计时（即使 `enabled=false`），`reload` 重新读取配置并重置计时。

**`trash/TrashData`：持久化数据**

- 主世界 `SavedData`，类型 id `cleaner:trash`，通过 `SavedDataType` + `Codec` 读写（`ItemStack.CODEC`，保留完整数据组件），不要手拼旧版 NBT。
- 每页固定 54 格（`SLOTS_PER_PAGE`），稀疏保存非空槽位 `slot -> ItemStack`，`pageCount` 一并保存。取走或放入物品只改对应槽位，不压缩索引、不减少页数；页数在一轮清理周期内保持稳定，超过 54 格的清理物品靠页索引保存而不是丢弃，玩家只能在当前页已有槽位放入。
- `setStack` / `removeFromSlot` / `clear` / `replaceWith` 都会 `setDirty()`。

**`trash/TrashContainer` + `trash/TrashMenu`：界面与存取**

- 每个打开的菜单持有自己按页索引的 `TrashContainer` 视图，底层共享同一个 `TrashData`。`getItem` 实时读取共享数据，原版菜单每 tick 的 `broadcastChanges` 会把其他玩家取走/放入后的变化同步给各自客户端（下一个服务端 tick 内），所以无需额外同步代码。
- `TrashMenu` 直接继承 `AbstractContainerMenu`，菜单类型 `MenuType.GENERIC_9x6`；槽位 0–53 为垃圾桶（普通 `Slot`，`TrashContainer.canPlaceItem` 允许放置），54–89 为玩家背包。不再拦截点击输入，左键/右键取放、Shift+左键双向移动、数字键交换、拖拽、双击收集、Q 丢弃等按原版容器行为工作；`quickMoveStack` 支持垃圾桶↔背包双向移动。
- `TrashContainer.setItem` 同时接受空堆（取出/清空）与非空堆（放入）。`setChanged()` 故意为空：变更通过 `markChanged()` 显式通知，避免无变化的点击触发保存。`TrashMenu.clicked()` 用 `beginChangeBatch()`/`endChangeBatch()` 把一次点击内的多次修改合并为一次保存（一次点击最多一次 `onChanged.run()`）。
- 有效取走或放入都会调用 `data.setDirty()` 并立即同步保存（`CleanerManager.saveTrashNow()` → `overworld().getDataStorage().scheduleSave().join()`），防止取走/放入后关界面/掉线/崩溃造成复制或丢失。新增任何修改垃圾桶数据的路径都必须保证同样立即持久化。
- `/trash [page]` 对所有玩家开放，页码钳制到 `1..pageCount`，标题通过翻译键带页码/总页数。

**`CleanerTranslations`：消息本地化**

- 语言文件在 `src/main/resources/assets/cleaner/lang/{zh_cn,en_us}.json`，服务端启动时自行从 classpath 读取，按玩家客户端语言选 fallback（默认 `zh_cn`），通过 `Component.translatableWithFallback` 发送。
- 客户端不装本 mod，原版客户端收不到 lang 资源，实际显示的是服务端选好的 fallback 文本；客户端装了本 mod 时还能用翻译键。新增或修改消息时两个语言文件都要更新，代码统一用 `CleanerTranslations.component(player, key, args...)`，不要写死文本。

## 26.4.1 API 注意事项

- 资源标识符是 `net.minecraft.resources.Identifier`（不是 `ResourceLocation`）；原版掉落物实体的 `ItemStack` 使用数据组件，存档用 codec。
- 清理只能遍历已加载实体；不要使用会加载区块的 API。
- 改动菜单、点击处理、`SavedData`、命令注册等 API 前，先用 `./gradlew genSources` 或缓存源码确认 26.4.1 实际签名，不要照搬 1.20/1.21 写法。


## 验证

无自动化测试，改动或部署后在真实服务端手动验收（确认 `logs/latest.log` 无 cleaner 相关报错/崩溃）：

- 丢带附魔/改名的物品，等一个周期或 `/cleaner now`：地面实体消失，`/trash` 中物品完整且可取出；超过 54 格时 `/trash 2` 等分页正常且不丢物品。
- 左键/右键/Shift+左键/数字键交换/拖拽都能取出和放入；放入与垃圾桶已有同类物品会合并，放入/取出的数量正确；双击收集、Q 丢弃不会复制或丢失物品。
- 两名玩家同时打开 `/trash`：A 取走或放入后 B 下一 tick 看到变化，且 B 拿不到同一物品。
- 下一轮清理：旧残留（含玩家放入的物品）清空、新掉落物出现，开着的垃圾桶界面被关闭并提示；清理前 10 秒有提醒，`warning_seconds=0` 无提醒。
- 重启服务器后（下一轮清理前）垃圾桶内容仍在，已取走或放入的物品不会复活或丢失。
