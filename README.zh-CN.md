# 拾居 Housekeeper · 可以点开的家庭物品地图

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

**备用电池放在哪个抽屉？冰箱里什么该先吃？** 在拾居里，点开平面图上的家具就能翻看里面的物品，首页还能看到哪些食物快过期了。

用 Docker 把拾居部署在自己的电脑或 NAS 上，全家用各自的账号管理同一份库存。画户型、查物品、看到期日期都不需要 AI 密钥。

[快速启动](#快速启动) · [NAS 部署](docs/deployment.md) · [使用指南](docs/guide.zh-CN.md) · [Mac 客户端构建](desktop/README.md) · [反馈问题](https://github.com/menchowgan/housekeeper/issues)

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

## 从一张小票到一张家庭地图

| 日常场景 | 在拾居里怎么做 |
| --- | --- |
| 🛒 超市采购回来 | 拍下小票或物品照片，核对识别结果，给牛奶选冰箱、给咖啡豆选橱柜，确认后一起入库。 |
| 🏠 家人找不到东西 | 画出房间、摆上家具，给厨房铺瓷砖、客厅铺木地板。点房间看全部物品，点家具看里面放了什么。 |
| 🍓 做饭前清点冰箱 | 在首页查看临期食品。开启库存访问和空间工具集后，还能点冰箱问 AI “这里什么该先吃？” |
| 🎙️ 双手正忙 | 说“冰箱里的草莓减掉三个”，核对确认卡上的 **8 → 5**，确认后才修改库存。 |
| 👥 两个人同时整理 | 邀请家人共享库存。若两人编辑同一条记录，后提交的人会收到冲突提示，可以保留草稿或加载最新数据。 |

**AI 按需开启。** AI 功能需要会员或管理员账号。拍照入库还需要家庭库存写入权限和支持图片的视觉模型，可与聊天模型分开配置。

自定义提醒按北京时间在网页内提示，关闭网页后不会推送。

要连续对话，先配置 **设置 → 模型设置**，再开启 **插件管理 → 连续语音对话**。通过 HTTPS 或 localhost 访问并允许麦克风权限。浏览器可能联网处理语音，启用的 AI 功能会把所需内容发送给所选服务商。

## 家庭共享

1. 家人先在同一套拾居服务上各自注册账号。
2. 家庭所有者或管理员打开 **设置 → 家庭共享**，输入对方的用户名，点击 **查找用户**，选择权限并发送邀请。查找不区分大小写。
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
  API --> Redis["Redis · 邀请到期队列与平面图缓存"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["对话、视觉识别、记忆提取与向量化"]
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

- [ ] 购物清单和低库存预警
- [ ] 浏览器关闭后的定时消息推送
- [ ] 根据库存推荐菜谱
- [ ] MCP 和 Home Assistant 集成

## 贡献与许可

如果拾居帮你找到了家里的东西，欢迎点个 ⭐。也欢迎[告诉我们你的使用场景](https://github.com/menchowgan/housekeeper/issues/new)，比如你想管理的第一件物品，或在 NAS 上部署时遇到的问题。

欢迎提交问题和改进。开发与测试流程见[贡献指南](CONTRIBUTING.md)。项目采用 [MIT 许可证](LICENSE)。
