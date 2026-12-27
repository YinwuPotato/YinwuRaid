# YinwuRaid · 倒置信标与灾厄袭击

**v1.2.4** · [下载 YinwuRaid-1.2.4.jar](https://github.com/YinwuPotato/YinwuRaid/releases/download/v1.2.4/YinwuRaid-1.2.4.jar) · [最新发布](https://github.com/YinwuPotato/YinwuRaid/releases/latest) · Java 21 · Paper / Folia 1.21.8 · [LGPL-3.0](LICENSE)

通过倒置信标获得高等级不祥之兆，进入村庄触发多波次袭击。玩家可用灾厄之种强化装备，并按村民职业领取奖励。

## v1.2.4 更新 · 灾厄强化结算与信标定位

- 强化按钮只在实际完成强化后提供成品。关闭界面或退出时归还未消耗的输入和未领取的成品，背包放不下的部分掉落在玩家脚边。
- 新发放的两种灾厄之种带有物品数据标记。兼容原有紫色名称的灾厄之种 I、II 成书，普通附魔书无法作为种子。
- 信标位置跟随每次打开的界面。激活前重新检查结构，扣除对应材料后保留余量和原物品数据。

将单件装备和一份灾厄之种放入强化界面。点击强化后，再次点击领取成品。建议升级前结束正在进行的袭击，并让玩家先关闭旧界面。

## 快速开始

1. 将 `YinwuRaid-1.2.4.jar` 放入 `plugins/` 目录
2. 重启服务器
3. 搭建**倒置信标**结构，右键信标消耗材料（下界之星 / 不祥之瓶）激活
4. 获得高等级**不祥之兆**效果（6-10 级）→ 进入村庄自动触发灾厄袭击

发布包内含 [YinwuPluginLib 1.0.4](https://github.com/YinwuPotato/YinwuPluginLib)，无需单独安装共享库。可选安装 [YinwuForge](https://github.com/YinwuPotato/YinwuForge) 获取锻造材料、[YinwuEnchant](https://github.com/YinwuPotato/YinwuEnchant) 获取自定义附魔书，或使用 MythicMobs 生成自定义怪物。

## 倒置信标搭建

把信标放在木桶、箱子或陷阱箱正上方。以信标为中心，从下往上逐层铺满下表所列方块。每完成一层，信标提升一级。

| 相对高度 | 方块 | 尺寸 | 灾厄等级 |
|---|---|---|---|
| Y + 1 | 铁块 | 3 × 3 | 7 |
| Y + 2 | 金块 | 5 × 5 | 8 |
| Y + 3 | 钻石块 | 7 × 7 | 9 |
| Y + 4 | 下界合金块 | 9 × 9 | 10 |

默认激活需 1 颗下界之星。四层都使用绿宝石块时可触发 6 级彩蛋袭击，消耗 64 瓶不祥之瓶。结构和消耗见 [raid/config.yml](src/main/resources/raid/config.yml)，怪物与村民奖励分别见 [raid/](src/main/resources/raid/) 和 [rewards/](src/main/resources/rewards/)。

## 功能概览

| 模块 | 说明 |
|------|------|
| **倒置信标** | 自定义多层信标结构检测，触发灾厄效果 |
| **灾厄之种** | 升级装备已有附魔等级，突破原版上限 |
| **多波次袭击** | 每波含幻术师，支持精英怪、Boss 机制 |
| **村民奖励** | 职业绑定奖励池（14 职业 + 默认），英雄等级越高越好 |
| **灾厄效果** | 粒子迷雾（白/绿）、BossBar、音效 |
| **MythicMobs** | 可选联动，用于生成自定义生物 |

## 命令

主命令 `/yinwuraid`，别名 `/yr`。

| 命令 | 说明 | 权限 |
|------|------|------|
| `/yinwuraid help` | 查看帮助 | `yinwu.raid.use` |
| `/yinwuraid reload` | 重载配置 | `yinwu.raid.admin` |
| `/yinwuraid give <玩家> <物品ID> [数量]` | 给予测试物品（SEED1 / SEED2 灾厄之种） | `yinwu.raid.admin` |
| `/yinwuraid debug <子命令>` | 调试命令（info / config / stats / beacon / spawn / trigger / reloadbeacon） | `yinwu.raid.admin` |

> `debug trigger [level]` 可手动触发指定等级（7-10）的灾厄袭击；`debug spawn <生物> [数量]` 可生成测试怪物。`give` 支持的物品 ID：`SEED1`、`SEED2`（灾厄之种 I / II）。

## 架构

```
YinwuRaid
├── beacon/              # 倒置信标（结构检测 / 交互 / 灾厄强化）
├── raid/                # 袭击核心（调度/刷怪/BossBar/迷雾/Buff）
├── reward/              # 村民赠礼奖励
├── effect/              # 灾厄效果
├── gui/                 # 信标 / 强化 GUI
├── command/             # 命令处理
├── api/                 # RaidAPI 服务实现
├── config/              # 26 个配置类
└── YinwuRaidPlugin      # 主类
```

## 设计原则

- **交互** — 通过事件监听处理信标激活、强化与物品归还
- **区域调度** — 信标结构检查由信标所在区域处理，玩家界面和背包操作由玩家调度器执行
- **配置** — 使用 `/yr reload` 重新读取配置

## 从源码构建

使用 JDK 21 和 Maven 3.9，按 Paper API 1.21.8 编译。仓库内的 [父 POM](parent/pom.xml) 管理编译和打包配置。

首次构建，请先将 [YinwuPluginLib 1.0.4](https://github.com/YinwuPotato/YinwuPluginLib) 和它的父 POM 安装到本地 Maven 仓库。已有对应版本时可直接执行第二组命令。

```bash
git clone --branch v1.0.4 --depth 1 https://github.com/YinwuPotato/YinwuPluginLib.git
cd YinwuPluginLib
mvn -N -f parent/pom.xml install
mvn clean install
cd ..

git clone --branch v1.2.4 --depth 1 https://github.com/YinwuPotato/YinwuRaid.git
cd YinwuRaid
mvn clean package
```

生成的文件为 `target/YinwuRaid-1.2.4.jar`。请使用完整 JAR，`original-` 开头的文件不包含运行库。

## 相关链接

- 仓库：[github.com/YinwuPotato/YinwuRaid](https://github.com/YinwuPotato/YinwuRaid)
- 关联：[YinwuForge](https://github.com/YinwuPotato/YinwuForge) | [YinwuEnchant](https://github.com/YinwuPotato/YinwuEnchant)
- 作者：Qumingjam

## 许可证

本项目采用 [GNU LGPL v3](LICENSE)。配套的 GNU GPL v3 全文见 [COPYING](COPYING)。
