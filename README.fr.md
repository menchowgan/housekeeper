# Housekeeper · Inventaire du foyer et assistant IA

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Vue 3](https://img.shields.io/badge/Vue-3-42b883) ![Spring Boot Java 21](https://img.shields.io/badge/Spring_Boot-Java_21-568d36) ![MySQL 8.4](https://img.shields.io/badge/MySQL-8.4-287ca1) ![PostgreSQL pgvector](https://img.shields.io/badge/PostgreSQL-pgvector-4169a1) ![Redis 7](https://img.shields.io/badge/Redis-7-DC382D) ![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

Où sont les piles de rechange ? Que faut-il manger aujourd’hui ? Housekeeper relie chaque objet aux pièces et aux meubles de votre logement. Hébergez le site sur votre ordinateur ou votre NAS et activez l’assistant vocal si vous le souhaitez. Chaque personne du foyer peut utiliser son propre compte pour gérer le même inventaire et les mêmes plans.

[中文使用指南](docs/guide.zh-CN.md) · [English user guide](docs/guide.en.md) · [Guide en français](docs/guide.fr.md)

![Vue d’ensemble avec les stocks, le plan meublé et les alertes de péremption](docs/screenshots/overview-fr.png)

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

- **Partager un inventaire.** Invitez vos proches dans **Réglages → Partage familial**. Tout le monde peut retrouver un objet. Le rôle dans le foyer détermine qui peut modifier le stock ou les plans.
- **Retrouver un objet sur le plan.** Déplacez les meubles librement ou alignez-les sur la grille. Le plan se recentre et s’adapte au cadre en fin de modification. Sélectionnez la cuisine pour voir toute la pièce ou le réfrigérateur pour consulter son contenu.
- **Suivre le stock.** La vue d’ensemble affiche les quantités totales, les produits bientôt périmés et ceux déjà périmés. Recherchez un objet ou un meuble, puis filtrez par pièce et par date. L’inventaire affiche 5, 15 (par défaut) ou 20 lignes par page. Pour une suppression groupée, **Sélectionner cette page** se limite à la page affichée.
- **Interroger l’IA depuis le plan.** Activez l’accès au stock et les **Outils de localisation**, puis sélectionnez le réfrigérateur et demandez « Quels produits périment cette semaine ? ». Vous pouvez aussi afficher un emplacement sur le plan depuis une réponse de l’IA.
- **Vérifier avant de valider.** Dites « Retire trois fraises du réfrigérateur ». Vérifiez le passage de huit à cinq avant de confirmer. Vous pouvez aussi modifier une date, créer un rappel ou vérifier plusieurs achats à la fois.
- **Choisir les informations accessibles à l’IA.** Réglez l’accès au stock, les modèles, les consignes, les résumés et la mémoire. Vous pouvez consulter, modifier et supprimer les souvenirs enregistrés.

Les rappels personnalisés utilisent l’heure de Pékin et ne s’affichent que si le site est ouvert.

Pour parler à l’assistant, configurez **Réglages → Modèle** et activez **Extensions → Conversation vocale continue**. Utilisez HTTPS ou localhost et autorisez le microphone. Le navigateur peut traiter la voix en ligne. Les fournisseurs IA choisis reçoivent les informations nécessaires aux fonctions activées.

## Partage familial

1. Chaque personne crée un compte sur la même instance de Housekeeper.
2. Le propriétaire ou le gestionnaire ouvre **Réglages → Partage familial**, saisit l’identifiant complet, clique sur **Rechercher**, choisit un rôle et envoie l’invitation.
3. Le destinataire ouvre **Invitations reçues** dans le menu du compte et clique sur **Rejoindre le foyer** dans les sept jours. Le partage commence dès l’acceptation. L’expéditeur peut annuler une invitation en attente.

| Rôle dans le foyer | Droits |
| --- | --- |
| Invité en lecture seule | Consulter les objets, les pièces, les meubles et les plans |
| Membre | En plus, ajouter, modifier et supprimer des objets et ajuster les quantités |
| Gestionnaire | En plus, gérer les pièces, les plans, les imports, les exports, les membres et les invités |
| Propriétaire | Tous les droits du foyer, y compris le changement de nom et la nomination ou la révocation des gestionnaires |

**Arrivée et départ.** Chaque compte appartient à un seul foyer à la fois. Vos objets et plans personnels sont masqués sans être fusionnés. Vous les retrouvez si vous quittez le foyer ou si on vous en retire. Les objets ajoutés au foyer partagé y restent. Les autres onglets s’actualisent à votre départ. Sur les autres appareils, les plans partagés affichés font l’objet d’une vérification des droits toutes les 15 secondes.

**IA et confidentialité.** Le rôle dans le foyer ne donne pas accès à l’IA. Les comptes ayant le rôle système MEMBER ou ADMIN peuvent interroger le stock partagé avec leurs propres réglages. Les droits du foyer s’appliquent aussi aux modifications proposées par l’IA. Discussions, souvenirs, rappels personnels, clés et réglages des extensions restent propres à chaque compte. Vous conservez vos anciennes conversations après votre départ.

<details>
<summary>Voir les réglages du partage familial avec des comptes fictifs</summary>

![Partage familial et rôles des membres](docs/screenshots/family-fr.png)

</details>

## Aperçu

Les captures du site utilisent un inventaire fictif et des conversations simulées. Cliquez sur une image pour l’agrandir.

<details>
<summary>Plan du logement · Assistant IA · Conversation vocale continue · Extensions · Gérer la mémoire</summary>

### Plan du logement

![Plan du logement avec carrelage, parquet et terrazzo](docs/screenshots/plan.png)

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
  API --> MySQL["MySQL · Inventaire et membres"]
  API --> Redis["Redis · Expiration des invitations"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Conversation, extraction et vectorisation"]
```

[Sauvegardez vos données](docs/backup.md) avant la mise à niveau. Par défaut, chaque compte existant reçoit un foyer personnel et conserve ses objets et ses plans. Les invitations deviennent invalides dès leur échéance. Redis programme leur suppression et une vérification en base toutes les minutes rattrape les éventuels oublis. Consultez la [documentation du partage et du nettoyage](docs/api.md#single-household-sharing).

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
