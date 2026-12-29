# Housekeeper · Home inventory and AI assistant

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Vue 3](https://img.shields.io/badge/Vue-3-42b883) ![Spring Boot Java 21](https://img.shields.io/badge/Spring_Boot-Java_21-568d36) ![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-287ca1) ![PostgreSQL pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169a1) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

Where did you put the spare batteries? What needs eating today? Housekeeper links your inventory to rooms and furniture on a floor plan. Run it on your own computer or NAS, with optional AI and voice controls.

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

![Overview](docs/screenshots/overview-en.png)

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

- **Locate items.** Draw a plan over a background image. Click a room to browse its contents or a named cabinet to check one shelf.
- **Track quantities and dates.** Filter by location, find expiring food and manage separate batches. Custom reminders appear in the open site, in Beijing time. Closing the site stops alerts.
- **Review AI changes.** Say “Use three strawberries from the fridge.” Check the proposed change from eight to five before confirming. You can also change expiry dates, add a reminder or review a batch of purchases.
- **Choose what the assistant can use.** Configure inventory access, model assignments, prompt presets, summaries and optional memory retrieval. Review or delete saved memories.

For hands-free chat, configure **Settings → Model settings**, then enable **Plugins → Continuous voice chat**. Use HTTPS or localhost and allow microphone access. Your browser may process speech online. Selected AI providers receive the content needed for enabled features.

## Screenshots

Screenshots use sample inventory and simulated conversations. Open an image to inspect it.

<details>
<summary>Floor plan · AI assistant · Continuous voice chat · Plugins · Manage memory</summary>

### Floor plan

![Floor plan](docs/screenshots/plan.png)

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
  API --> MySQL["MySQL"]
  API --> Redis["Redis"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Chat / extraction / embeddings"]
```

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
