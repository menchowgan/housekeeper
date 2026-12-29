# Housekeeper · Inventaire du foyer et assistant IA

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Vue 3](https://img.shields.io/badge/Vue-3-42b883) ![Spring Boot Java 21](https://img.shields.io/badge/Spring_Boot-Java_21-568d36) ![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-287ca1) ![PostgreSQL pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169a1) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

Où sont les piles de rechange ? Que faut-il manger aujourd’hui ? Housekeeper relie chaque objet aux pièces et aux meubles de votre logement. Hébergez le site sur votre ordinateur ou votre NAS et activez l’assistant vocal si vous le souhaitez.

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

![Vue d’ensemble](docs/screenshots/overview-fr.png)

## Démarrage rapide

Dans un terminal POSIX avec Git, Docker Engine, Compose v2.20+ et BuildKit, exécutez les commandes suivantes.

```sh
git clone https://github.com/menchowgan/housekeeper.git
cd housekeeper
./stack prod
```

Ouvrez [Housekeeper](http://127.0.0.1:35173) sur la machine hôte. Choisissez **Inscription**, créez la pièce « Cuisine », puis ajoutez un objet dans **Inventaire**. Aucune clé IA n’est nécessaire pour gérer le stock.

Par défaut, seul l’hôte peut accéder au site. Pour un autre appareil, consultez le [guide NAS](docs/deployment.md). Vérifiez les services avec `./stack prod ps` et arrêtez-les avec `./stack prod down` en conservant les volumes.

## Fonctionnalités

- **Retrouver un objet.** Dessinez le plan sur une image de fond. Cliquez sur la cuisine pour voir son contenu ou sur le réfrigérateur pour consulter son stock.
- **Suivre les quantités et les dates.** Filtrez par emplacement ou échéance et distinguez les lots. Les rappels utilisent l’heure de Pékin et ne s’affichent que si le site est ouvert.
- **Vérifier avant de valider.** Dites « Retire trois fraises du réfrigérateur ». Vérifiez le passage de huit à cinq avant de confirmer. Vous pouvez aussi modifier une date, créer un rappel ou vérifier plusieurs achats à la fois.
- **Choisir les informations accessibles à l’IA.** Réglez l’accès au stock, les modèles, les consignes, les résumés et la mémoire. Vous pouvez consulter, modifier et supprimer les souvenirs enregistrés.

Pour parler à l’assistant, configurez **Réglages → Modèle** et activez **Extensions → Conversation vocale continue**. Utilisez HTTPS ou localhost et autorisez le microphone. Le navigateur peut traiter la voix en ligne. Les fournisseurs IA choisis reçoivent les informations nécessaires aux fonctions activées.

## Aperçu

Les captures du site utilisent un inventaire fictif et des conversations simulées. Cliquez sur une image pour l’agrandir.

<details>
<summary>Plan du logement · Assistant IA · Conversation vocale continue · Extensions · Gérer la mémoire</summary>

### Plan du logement

![Plan du logement](docs/screenshots/plan.png)

### Assistant IA

![Assistant IA](docs/screenshots/assistant.png)

### Conversation vocale continue

![Conversation vocale continue](docs/screenshots/voice.png)

### Extensions

![Extensions](docs/screenshots/plugins.png)

### Gérer la mémoire

![Gérer la mémoire](docs/screenshots/memory.png)

</details>

## Architecture

```mermaid
flowchart LR
  UI["Vue 3 · TypeScript"] --> API["Spring Boot"]
  UI --> Voice["API vocales du navigateur"]
  API --> MySQL["MySQL"]
  API --> Redis["Redis"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Conversation, extraction et vectorisation"]
```

## Documentation

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

Guides techniques en anglais

- [Déploiement et NAS](docs/deployment.md)
- [Sauvegarde et migration](docs/backup.md)
- [Architecture](docs/architecture.md)
- [API](docs/api.md)
- [IA et consignes](docs/ai-configuration.md)
- [Mémoire et recherche](docs/ai-memory.md)
- [Extensions](docs/plugins.md)
- [Contribuer](CONTRIBUTING.md)

## Feuille de route

Pistes envisagées pour de futures versions.

- [ ] Import de photos et de tickets de caisse
- [ ] Listes de courses et alertes de stock faible
- [ ] Notifications programmées hors du navigateur
- [ ] Recettes selon les ingrédients disponibles
- [ ] Intégration de MCP et de Home Assistant

## Contributions et licence

Consultez le [guide de contribution](CONTRIBUTING.md) pour installer et tester le projet. Le logiciel est distribué sous [licence MIT](LICENSE).
