# Housekeeper · A self-hosted inventory on your floor plan

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

**Which drawer holds the spare batteries? What should you eat first?** Click a cabinet on your floor plan to see what’s inside, or check the dashboard for food nearing its expiry date.

Run Housekeeper on your computer or NAS with Docker. Everyone at home can use a separate account to share one inventory. Mapping rooms, finding items and tracking expiry dates work without an AI key.

[Quick start](#quick-start) · [NAS setup](docs/deployment.md) · [User guide](docs/guide.en.md) · [Build for Mac](desktop/README.md) · [Issues](https://github.com/menchowgan/housekeeper/issues)

![Home overview with inventory totals, a furnished floor plan and expiry alerts](docs/screenshots/overview-en.png)

## Quick start

From a POSIX shell with Git, Docker Engine, Compose v2.20+ and BuildKit, run the following commands.

```sh
git clone https://github.com/menchowgan/housekeeper.git
cd housekeeper
./stack prod
```

Open [Housekeeper](http://127.0.0.1:35173) on the host. Choose **Register**, create a room called Kitchen, then add your first item in **Inventory**. Core inventory works without an AI key.

The default address is local to the host. For another device, see [NAS access](docs/deployment.md). Use `./stack prod ps` to check health and `./stack prod down` to stop while retaining volumes.

## From a grocery receipt to a room on the map

| When you want to… | Try this |
| --- | --- |
| 🛒 Put groceries away | Photograph a receipt or the items. Review the suggestions, assign milk to the fridge and coffee to the cupboard, then confirm the batch. |
| 🏠 Help someone find things | Draw rooms, place furniture and pick finishes like tile or oak. Click a room for its inventory or a cabinet for just its contents. |
| 🍓 Decide what to cook | Check expiry dates on the dashboard. With inventory access and Spatial tools enabled, click the fridge and ask the assistant what to use first. |
| 🎙️ Update stock by voice | Say “Use three strawberries from the fridge.” Review **8 → 5** on the confirmation card before applying the change. |
| 👥 Organize together | Invite your household. If two people edit the same item, the second person can keep their draft or reload the latest record. |

**AI is optional.** AI features require a member or administrator account. Scanning also requires household write access and a vision model, which you can configure separately from chat.

Custom reminders use Beijing time and appear only while the site is open.

For hands-free chat, configure **Settings → Model settings**, then enable **Plugins → Continuous voice chat**. Use HTTPS or localhost and allow microphone access. Your browser may process speech online. Selected AI providers receive the content needed for enabled features.

## Family sharing

1. Each person registers an account on the same Housekeeper instance.
2. An owner or household manager opens **Settings → Family sharing**, enters the username, selects **Find user**, chooses a role and sends the invitation. Matching ignores letter case.
3. The recipient opens **Received invitations** from the account menu and selects **Join household** within seven days. Sharing starts on acceptance. The sender can revoke a pending invitation.

| Household role | Permissions |
| --- | --- |
| Read-only guest | View inventory, rooms, furniture and floor plans |
| Member | Also add, edit and delete items and adjust quantities |
| Household manager | Also manage rooms, layouts, imports, exports, members and guests |
| Owner | All household permissions, including renaming the household and appointing or removing managers |

**Joining and leaving.** Each account belongs to one household at a time. Joining hides your personal inventory and layouts without merging them. Leaving or being removed restores them. Items added to the shared household stay there. Other tabs refresh when you leave. On other devices, visible shared plans recheck access every 15 seconds.

**AI and privacy.** Household roles do not grant AI access. Users with the system role MEMBER or ADMIN can query shared stock using their own model settings. Household permissions also apply to AI changes. Chats, memories, personal reminders, keys and plugin settings remain private to each account. You keep your previous conversations after leaving.

<details>
<summary>View family sharing settings with sample accounts</summary>

![Family sharing settings and member roles](docs/screenshots/family-en.png)

</details>

## Screenshots

Screenshots use sample inventory and simulated conversations. Open an image to inspect it.

<details>
<summary>Floor plan · AI assistant · Continuous voice chat · Plugins · Manage memory</summary>

### Floor plan

![Floor plan with tile, wood and terrazzo finishes](docs/screenshots/plan.png)

### AI assistant

![AI assistant](docs/screenshots/assistant.png)

### Continuous voice chat

![Continuous voice chat](docs/screenshots/voice.png)

### Plugins

![Plugins](docs/screenshots/plugins.png)

### Manage memory

![Manage memory](docs/screenshots/memory.png)

</details>

## Architecture

```mermaid
flowchart LR
  UI["Vue 3 · TypeScript"] --> API["Spring Boot"]
  UI --> Voice["Browser speech API"]
  API --> MySQL["MySQL · Inventory and membership"]
  API --> Redis["Redis · Invitation expiry and floor plan cache"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Chat / vision / extraction / embeddings"]
```

[Back up your data](docs/backup.md) before upgrading. With default initialization, existing accounts get a personal household and keep their inventory and floor plans. Invitations become invalid at their deadline. Redis schedules deletion and a database sweep runs every minute to catch missed records. See [sharing and cleanup details](docs/api.md#single-household-sharing).

## Documentation

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

Technical guides in English

- [Deployment and NAS](docs/deployment.md)
- [Backup and migration](docs/backup.md)
- [Architecture](docs/architecture.md)
- [API](docs/api.md)
- [AI and prompts](docs/ai-configuration.md)
- [Memory and retrieval](docs/ai-memory.md)
- [Plugins](docs/plugins.md)
- [Contributing](CONTRIBUTING.md)

## Roadmap

Ideas for future releases, subject to change.

- [ ] Shopping lists and low-stock alerts
- [ ] Scheduled notifications outside the browser
- [ ] Recipes based on available ingredients
- [ ] MCP and Home Assistant integration

## Contributing and license

If Housekeeper helped you find something, consider giving it a ⭐. [Tell us what you tried](https://github.com/menchowgan/housekeeper/issues/new), from the first drawer you mapped to a snag deploying on your NAS.

See [Contributing](CONTRIBUTING.md) for local setup and tests. Released under the [MIT License](LICENSE).
