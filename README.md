# Housekeeper · Home inventory and AI assistant

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Vue 3](https://img.shields.io/badge/Vue-3-42b883) ![Spring Boot Java 21](https://img.shields.io/badge/Spring_Boot-Java_21-568d36) ![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-287ca1) ![PostgreSQL pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169a1) ![Redis 7](https://img.shields.io/badge/Redis-7-DC382D) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

Where did you put the spare batteries? What needs eating today? Housekeeper links your inventory to rooms and furniture on a floor plan. Run it on your own computer or NAS, with optional AI and voice controls. Everyone in your household can use a separate account to manage the same inventory and floor plans.

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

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

## What you can do

- **Share one inventory.** Invite people in **Settings → Family sharing**. Everyone can see where things are stored. Household roles control who can change quantities or edit the layout.
- **Find items on the floor plan.** Move furniture freely or snap it to the grid. The plan fits and centers itself when you finish editing. Select the kitchen to browse the room or the fridge to see just its contents.
- **Check stock at a glance.** The overview shows total units, items due soon and overdue stock. Search by item or furniture name, then filter by room and expiry. Choose 5, 15 (default) or 20 records per inventory page. **Select this page** limits bulk deletion to the current page.
- **Ask about a location.** With inventory access and **Spatial tools** enabled, select the fridge and ask “What expires here this week?” You can also preview a marked location from a chat reply.
- **Review AI changes.** Say “Use three strawberries from the fridge.” Check the proposed change from eight to five before confirming. You can also change expiry dates, add a reminder or review a batch of purchases.
- **Choose what the assistant can use.** Configure inventory access, model assignments, prompt presets, summaries and optional memory retrieval. Review or delete saved memories.

Custom reminders use Beijing time and appear only while the site is open.

For hands-free chat, configure **Settings → Model settings**, then enable **Plugins → Continuous voice chat**. Use HTTPS or localhost and allow microphone access. Your browser may process speech online. Selected AI providers receive the content needed for enabled features.

## Family sharing

1. Each person registers an account on the same Housekeeper instance.
2. An owner or household manager opens **Settings → Family sharing**, enters the exact username, selects **Find user**, chooses a role and sends the invitation.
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
  API --> Redis["Redis · Invitation expiry queue"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Chat / extraction / embeddings"]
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

- [ ] Receipt and photo import
- [ ] Shopping lists and low-stock alerts
- [ ] Scheduled notifications outside the browser
- [ ] Recipes based on available ingredients
- [ ] MCP and Home Assistant integration

## Contributing and license

See [Contributing](CONTRIBUTING.md) for local setup and tests. Released under the [MIT License](LICENSE).
