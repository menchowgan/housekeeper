# Housekeeper · Votre inventaire sur le plan de votre logement

[English](README.md) · [简体中文](README.zh-CN.md) · [Français](README.fr.md)

![Docker Compose](https://img.shields.io/badge/Docker-Compose-167dd1) ![License MIT](https://img.shields.io/badge/License-MIT-51647b)

**Dans quel tiroir sont les piles ? Que faut-il manger en premier ?** Cliquez sur un meuble du plan pour voir son contenu ou consultez les dates de péremption sur le tableau de bord.

Installez Housekeeper sur votre ordinateur ou votre NAS avec Docker. Chaque personne du foyer dispose de son propre compte pour gérer le même inventaire. Le plan, la recherche et le suivi des dates fonctionnent sans clé IA.

[Démarrage rapide](#démarrage-rapide) · [Installation sur NAS](docs/deployment.md) · [Guide](docs/guide.fr.md) · [Compiler pour Mac](desktop/README.md) · [Signaler un problème](https://github.com/menchowgan/housekeeper/issues)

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

## Du ticket de caisse au plan du logement

| Au quotidien | Dans Housekeeper |
| --- | --- |
| 🛒 Ranger les courses | Photographiez le ticket ou les articles. Vérifiez la liste, placez le lait au réfrigérateur et le café au placard, puis validez le tout. |
| 🏠 Retrouver ses affaires | Dessinez les pièces, placez les meubles et choisissez du carrelage ou du parquet. Cliquez sur une pièce ou un meuble pour voir son contenu. |
| 🍓 Préparer le dîner | Consultez les dates de péremption. Activez l’accès au stock et les outils de localisation, puis cliquez sur le réfrigérateur pour demander à l’IA quels aliments utiliser en premier. |
| 🎙️ Modifier le stock à la voix | Dites « Retire trois fraises du réfrigérateur ». Vérifiez le passage de **8 à 5** avant de confirmer. |
| 👥 Ranger à plusieurs | Invitez vos proches. Si deux personnes modifient la même fiche, la seconde peut garder son brouillon ou recharger la dernière version. |

**L’IA est facultative.** Elle nécessite un compte membre ou administrateur. La reconnaissance de photos exige aussi le droit de modifier le stock du foyer et un modèle de vision configurable séparément du modèle de conversation.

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
  API --> Redis["Redis · Expiration des invitations et cache des plans"]
  API --> Vector["PostgreSQL · pgvector"]
  API --> Models["Conversation, vision, extraction et vectorisation"]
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

- [ ] Listes de courses et alertes de stock faible
- [ ] Notifications programmées hors du navigateur
- [ ] Recettes selon les ingrédients disponibles
- [ ] Intégration de MCP et de Home Assistant

## Contributions et licence

Housekeeper vous a aidé à retrouver un objet ? Une ⭐ fait toujours plaisir. [Racontez votre expérience](https://github.com/menchowgan/housekeeper/issues/new), du premier tiroir inventorié aux difficultés rencontrées sur votre NAS.

Consultez le [guide de contribution](CONTRIBUTING.md) pour installer et tester le projet. Le logiciel est distribué sous [licence MIT](LICENSE).
