# 拾居 Housekeeper · 家庭库存与 AI 助手

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Vue 3](https://img.shields.io/badge/Vue-3-42b883) ![Spring Boot Java 21](https://img.shields.io/badge/Spring_Boot-Java_21-568d36) ![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-287ca1) ![PostgreSQL pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169a1) ![Redis 7](https://img.shields.io/badge/Redis-7-DC382D) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

备用电池放在哪个抽屉？冰箱里什么该先吃？拾居把物品和家里的房间、家具关联起来，让你在平面图上找东西，也能直接开口问。可以部署在自己的电脑或 NAS 上，手动管理库存无需配置 AI。家人可以用各自的账号共同管理库存、分区和户型。

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

![家庭概览中的库存统计、家具布局和到期提醒](docs/screenshots/overview-zh-CN.png)

## 快速启动

准备好 Git、Docker Engine、Compose v2.20+ 和 BuildKit，在兼容 POSIX 的终端执行以下命令。

```sh
git clone https://github.com/menchowgan/housekeeper.git
cd housekeeper
./stack prod
```

在运行服务的电脑上打开 [拾居](http://127.0.0.1:35173)，选择 **注册账户**。先在 **房屋分区** 新增“厨房”，再到 **物品清单** 添加第一件物品。

默认仅本机可访问。从手机或另一台电脑访问请看 [NAS 部署说明](docs/deployment.md)。用 `./stack prod ps` 查看状态，用 `./stack prod down` 停止服务并保留数据卷。

## 主要功能

- **和家人共用一份清单。** 在 **设置 → 家庭共享** 邀请家人。每个人都能查看物品放在哪里，能否修改库存或编辑户型由家庭角色决定。
- **在平面图上找东西。** 拖动家具自由摆放，也可以开启网格吸附。结束编辑后，户型会等比例缩放并居中。点厨房看整个分区，点冰箱只看里面的物品。
- **快速查库存。** 家庭概览显示物品总量、临期和过期数量。按物品名或家具名搜索，再按分区和日期筛选。清单默认每页 15 条，可选 5、15 或 20 条，批量删除时“全选本页”只选中当前页。
- **从家具直接问 AI。** 开启库存访问和「空间工具集」后，可以点冰箱问“这里什么快过期了？”，也可以在聊天里查看 AI 标出的位置。
- **先确认，再修改。** 说“冰箱里的草莓减掉三个”，核对卡片上的 8 → 5 再确认。也能修改到期日、添加提醒或逐项检查批量入库清单。
- **管理 AI 可用的信息。** 按需设置库存访问、模型分工、提示词预设、上下文总结与记忆召回。已保存的记忆可以查看、编辑或删除。

自定义提醒按北京时间在网页内提示，关闭网页后不会推送。

要连续对话，先配置 **设置 → 模型设置**，再开启 **插件管理 → 连续语音对话**。通过 HTTPS 或 localhost 访问并允许麦克风权限。浏览器可能联网处理语音，启用的 AI 功能会把所需内容发送给所选服务商。

## 家庭共享

1. 家人先在同一套拾居服务上各自注册账号。
2. 家庭所有者或管理员打开 **设置 → 家庭共享**，输入对方的完整用户名，点击 **查找用户**，选择权限并发送邀请。
3. 对方从右上角账号菜单进入 **收到的邀请**，在 7 天内点击 **加入家庭**。接受后才开始共享，发送方可在接受前撤销邀请。

| 家庭角色 | 可以做什么 |
| --- | --- |
| 只读访客 | 查看物品、分区、家具和平面图 |
| 普通成员 | 另可添加、修改和删除物品，调整库存 |
| 家庭管理员 | 另可管理分区、平面图、导入导出、普通成员和访客 |
| 家庭所有者 | 拥有全部家庭权限，可修改家庭名称、任免管理员 |

**加入和退出。** 每个账号同时只属于一个家庭。加入后，个人库存和布局会暂时隐藏，不会自动合并。退出或被移除后会恢复个人数据，在共享期间添加的物品留在原家庭。已打开的其他标签页会同步刷新。其他设备上正在显示的共享平面图每 15 秒复核一次权限。

**AI 与隐私。** 家庭角色不会授予 AI 使用资格。系统会员和管理员可用自己的模型查询共享库存，AI 提交的修改同样受家庭权限限制。聊天记录、长期记忆、自定义提醒、密钥和插件设置各自独立。退出后，自己的历史对话仍会保留。

<details>
<summary>查看家庭共享设置截图（演示账号）</summary>

![家庭共享设置与成员权限](docs/screenshots/family-zh-CN.png)

</details>

## 界面预览

截图来自实际网站，库存和对话均为演示数据。点击图片可查看大图。

<details>
<summary>房屋平面图 · AI 助手 · 连续语音对话 · 插件管理 · 记忆管理</summary>

### 房屋平面图

![铺设瓷砖、木地板和水磨石的房屋平面图](docs/screenshots/plan.png)

### AI 助手

![AI 助手](docs/screenshots/assistant.png)

### 连续语音对话

![连续语音对话](docs/screenshots/voice.png)

### 插件管理

![插件管理](docs/screenshots/plugins.png)

### 记忆管理

![记忆管理](docs/screenshots/memory.png)

</details>

## 系统架构

```mermaid
flowchart LR
  UI["Vue 3 · TypeScript"] --> API["Spring Boot"]
  UI --> Voice["浏览器语音接口"]
  API --> MySQL["MySQL · 家庭库存与成员关系"]
  API --> Redis["Redis · 邀请到期队列"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["对话、记忆提取与向量化"]
```

升级已有实例前请先[备份数据](docs/backup.md)。默认启动时系统会为已有账号建立个人家庭，保留原有库存及平面图。邀请到期立即失效，Redis 调度清理任务，后台每分钟检查并补删遗漏记录。详见[家庭共享接口与清理机制](docs/api.md#single-household-sharing)。

## 文档导航

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

技术文档（英文）

- [部署与 NAS](docs/deployment.md)
- [备份与迁移](docs/backup.md)
- [系统架构](docs/architecture.md)
- [后端开发规范与合并检查清单](docs/backend-development.md)
- [接口说明](docs/api.md)
- [AI 与提示词](docs/ai-configuration.md)
- [记忆与检索](docs/ai-memory.md)
- [插件开发](docs/plugins.md)
- [参与贡献](CONTRIBUTING.md)

## 路线图

下列功能为候选方向，尚未发布。

- [ ] 图片与购物小票识别入库
- [ ] 购物清单和低库存预警
- [ ] 浏览器关闭后的定时消息推送
- [ ] 根据库存推荐菜谱
- [ ] MCP 和 Home Assistant 集成

## 贡献与许可

欢迎提交问题和改进。开发与测试流程见[贡献指南](CONTRIBUTING.md)。项目采用 [MIT 许可证](LICENSE)。
