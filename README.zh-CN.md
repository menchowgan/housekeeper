# 拾居 Housekeeper · 家庭库存与 AI 助手

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Vue 3](https://img.shields.io/badge/Vue-3-42b883) ![Spring Boot Java 21](https://img.shields.io/badge/Spring_Boot-Java_21-568d36) ![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-287ca1) ![PostgreSQL pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169a1) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

备用电池放在哪个抽屉？冰箱里什么该先吃？拾居把物品和家里的房间、家具关联起来，让你在平面图上找东西，也能直接开口问。可以部署在自己的电脑或 NAS 上，手动管理库存无需配置 AI。

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

![家庭概览](docs/screenshots/overview-zh-CN.png)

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

- **看图找物品。** 可以用已有户型图作底图，画出房间并绑定分区。点厨房查看全部物品，点冰箱只看冰箱里的库存。
- **管理数量与日期。** 按位置、到期状态筛选，分批记录不同保质期的食品。自定义提醒按北京时间在网页内提示，关闭网页后不会推送。
- **先确认，再修改。** 说“冰箱里的草莓减掉三个”，核对卡片上的 8 → 5 再确认。也能修改到期日、添加提醒或逐项检查批量入库清单。
- **管理 AI 可用的信息。** 按需设置库存访问、模型分工、提示词预设、上下文总结与记忆召回。已保存的记忆可以查看、编辑或删除。

要连续对话，先配置 **设置 → 模型设置**，再开启 **插件管理 → 连续语音对话**。通过 HTTPS 或 localhost 访问并允许麦克风权限。浏览器可能联网处理语音，启用的 AI 功能会把所需内容发送给所选服务商。

## 界面预览

截图来自实际网站，库存和对话均为演示数据。点击图片可查看大图。

<details>
<summary>房屋平面图 · AI 助手 · 连续语音对话 · 插件管理 · 记忆管理</summary>

### 房屋平面图

![房屋平面图](docs/screenshots/plan.png)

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
  API --> MySQL["MySQL"]
  API --> Redis["Redis"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["对话、记忆提取与向量化"]
```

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
