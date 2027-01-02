# Guide d’utilisation de Housekeeper

[Retour au README](../README.md) · [简体中文](guide.zh-CN.md) · [English](guide.en.md)

Pour découvrir le site, suivez l’exemple des deux briques de lait. Si vous disposez déjà de fichiers exportés, consultez directement la section [Transférer vos données](#transférer-vos-données) avant de saisir des objets.

## Rôles

Les nouveaux utilisateurs disposent de la vue d’ensemble, des objets, du filtrage par date limite, des pièces, des plans et des transferts JSON. Les membres ont aussi accès à l’assistant IA, à ses réglages, aux rappels personnalisés et à toutes leurs extensions. Les administrateurs peuvent en plus gérer les utilisateurs et surveiller le système. Le changement de rôle prend effet à la requête suivante et conserve les données du compte.

## Profil

Ouvrez Paramètres → Profil ou sélectionnez votre photo. Choisissez une image JPG, PNG ou WebP de 5 Mo maximum et vérifiez le recadrage centré. Un pseudo vide affiche votre identifiant. Choisissez une suggestion ou appuyez sur Entrée pour ajouter un centre d’intérêt, dans la limite de 12. Enregistrez le profil pour le synchroniser. Votre identifiant reste inchangé. Les intérêts ne sont pas envoyés automatiquement à l’IA.

## Premiers pas

Ouvrez l’adresse fournie par votre administrateur. Connectez-vous ou choisissez **Inscription**. Les identifiants sont uniques et ne distinguent pas la casse. Un nouveau mot de passe doit contenir 8 à 128 caractères, dont une majuscule, une minuscule, un chiffre et un caractère spécial. Chaque compte possède son propre inventaire, ses plans et ses réglages IA. La barre supérieure permet de changer de langue et de thème. La **Vue d’ensemble** présente le stock, les derniers ajouts et les échéances. Vous pouvez gérer votre inventaire sans configurer l’IA.

### Ranger deux briques de lait au réfrigérateur

1. Dans **Pièces → Ajouter une pièce**, saisissez « Cuisine » et enregistrez.
2. Ouvrez **Plan du logement → Nouveau plan**. Nommez le plan « Maison », choisissez **Modifier** et dessinez une pièce. Sélectionnez la forme, puis choisissez « Cuisine » dans **Associer une pièce**.
3. Placez un meuble dans la cuisine, nommez-le « Réfrigérateur » et cliquez sur **Enregistrer le plan**. Pour un classement par pièce uniquement, passez directement de l’étape 1 à l’étape 4.
4. Dans **Inventaire → Ajouter un objet**, saisissez « Lait », indiquez une quantité de 2 et choisissez la cuisine puis le réfrigérateur. Recopiez la date limite figurant sur l’emballage et enregistrez. Le choix du meuble est facultatif.
5. Recherchez « Lait » dans **Inventaire**. Revenez au plan et quittez le mode édition. Cliquez sur la cuisine pour afficher tous les objets de la pièce ou sur le réfrigérateur pour voir son contenu.

Si une pièce du plan ne réagit pas au clic, vérifiez **Associer une pièce**, puis enregistrez le plan. Le nom inscrit sur le dessin ne suffit pas à le relier à l’inventaire.

## Rechercher et mettre à jour le stock

- Dans **Inventaire**, recherchez un objet ou un meuble par son nom. Combinez les filtres de pièce et d’échéance. Ouvrez une fiche pour modifier la quantité, l’emplacement ou la date. Si deux briques ont des dates différentes, créez deux fiches.
- La quantité doit être un entier positif. Après avoir utilisé une brique, passez de 2 à 1. Supprimez la fiche quand il ne reste plus de lait.
- Dans **Inventaire** ou **Pièces**, choisissez **Suppression groupée**. Vérifiez les fiches cochées et leur nombre avant de confirmer. **Tout sélectionner** porte sur la liste affichée. La suppression d’une fiche retire toutes ses unités.
- Si vous supprimez une pièce, ses objets restent dans **Sans pièce** et le lien avec le plan disparaît. Si vous recréez la pièce sous le même nom, associez-la de nouveau au plan.

## Échéances et rappels

La page **Échéances** affiche les objets dont la date limite est dépassée, ceux qui arrivent à échéance aujourd’hui et ceux des sept prochains jours. Les objets sans date limite ne figurent pas automatiquement dans cette liste.

Pour ajouter une tâche, configurez l’assistant comme indiqué ci-dessous, puis dites « Rappelle-moi d’acheter du lait demain à 20 heures ». Vérifiez le texte et l’heure sur la fiche, puis choisissez **Confirmer le rappel**. Vérifiez sa présence dans **Échéances → Rappels personnalisés**. Une fois la tâche effectuée, cliquez sur **Terminer et retirer**.

> Une réponse comme « Je m’en souviendrai » ne garantit pas la création du rappel. Vérifiez la liste. Un rappel sans heure reste une tâche à faire. Tant que le site est ouvert, il vérifie les échéances environ toutes les 15 secondes, à l’heure de Pékin (UTC+8). Une fois le site fermé, vous ne recevez aucune notification sur le téléphone. Les tâches en attente restent visibles à la prochaine connexion.

## Assistant IA

1. Dans **Réglages → Modèle**, choisissez le fournisseur et le modèle de conversation principal. Saisissez la clé API si nécessaire, puis cliquez sur **Enregistrer les réglages**. Ne copiez pas la clé dans les consignes ou les messages.
2. Dans **Réglages → Assistant IA**, activez **Autoriser l’accès au stock** pour utiliser les outils de gestion du stock et proposer des rappels. Les données utiles sur les objets, leurs emplacements et leurs dates peuvent être transmises au fournisseur choisi.
3. Ouvrez **Assistant IA → Nouvelle discussion**. Demandez « Combien de briques de lait reste-t-il au réfrigérateur ? » puis essayez une modification.

| Objectif | Exemple de demande | Points à vérifier |
| --- | --- | --- |
| Ajouter plusieurs objets | « Ajoute six œufs dans la cuisine et deux boîtes de mouchoirs dans le salon. » | Ajustez chaque nom, quantité et pièce, puis choisissez **Tout ajouter au stock**. |
| Retirer une unité | « Retire une brique de lait du réfrigérateur. » | Vérifiez le lot et le passage de 2 à 1. |
| Modifier une date | « Modifie la date limite du lait au réfrigérateur pour vendredi prochain. » | Vérifiez la date exacte sur la fiche. |

Si la proposition est incorrecte, annulez-la et précisez la correction. Envoyer une nouvelle question annule l’opération en attente. Si la quantité tombe à zéro, cliquez sur **Confirmer la suppression**. Si le stock a changé depuis la proposition, vérifiez la quantité actuelle et renouvelez votre demande.

### Commandes vocales

Utilisez un navigateur compatible avec la reconnaissance vocale, via HTTPS ou localhost. Autorisez l’accès au microphone. Le navigateur peut traiter la voix et les réponses en ligne.

- **Maintenir pour parler** permet de dicter un message. Relâchez le bouton, vérifiez le texte et envoyez-le.
- Dans **Réglages → Extensions**, activez **Lecture vocale** pour écouter un exemple, régler le débit ou arrêter la lecture. Ce navigateur conserve vos préférences pour le compte actif.
- Activez **Conversation vocale continue**, puis cliquez sur **Démarrer la conversation** dans la discussion. Votre message part automatiquement dès que vous avez fini de parler. L’écoute s’interrompt pendant la lecture et reprend ensuite. Vous pouvez laisser **Lecture vocale** désactivée. Dites « fin de conversation » ou cliquez sur **Terminer la conversation** pour quitter.
- Pour une modification de quantité ou de date, ou pour un rappel, dites « confirmer » ou « annuler ». Le mode continu envoie ces commandes automatiquement. Pour les ajouts, déplacements et suppressions, utilisez les boutons de la fiche.

### Personnaliser l’assistant

- Dans **Répartition des tâches IA**, choisissez les modèles par tâche. Dans **Recherche et budget**, testez la recherche de souvenirs et ajustez le nombre de résultats, le seuil de similarité et la répartition du contexte.
- Dans **Réglages → Assistant IA**, activez au besoin **Mémoire** ou **Résumé de la conversation**. Utilisez **Gérer la mémoire** pour consulter, modifier ou supprimer des souvenirs. Lors de la suppression d’une discussion, vérifiez si vous souhaitez aussi supprimer les souvenirs associés.
- Dans **Consignes**, modifiez les préréglages et les groupes, puis choisissez **Tout enregistrer**. Une discussion peut suivre le préréglage par défaut ou utiliser son propre préréglage.

## Centre des extensions

Dans **Réglages → Extensions**, filtrez par navigateur ou serveur. Les préférences du navigateur sont locales. Les paramètres du serveur sont liés au compte.

Activez **Activité du foyer** et sélectionnez les catégories à suivre. Ajoutez un objet, puis choisissez **Actualiser → Historique** dans le centre. Un ajout groupé de trois fiches produit une seule exécution avec un compteur de trois. Seules les 100 dernières exécutions sont conservées. Effacer l’historique conserve les totaux. Les périodes de désactivation ne sont pas comptabilisées rétroactivement.

## Transférer vos données

Exportez les fichiers JSON depuis le compte d’origine. Sauvegardez les données de destination, connectez-vous au bon compte et importez les fichiers dans cet ordre.

| Ordre | Menu | Marche à suivre |
| --- | --- | --- |
| 1 | Plan du logement → Importer / exporter | Exportez le plan actuel ou tous les plans. Importez-les en premier pour retrouver les pièces et les meubles. |
| 2 | Inventaire → Importer / exporter | Exportez toutes les pièces et tous les objets. À destination, sélectionnez le fichier, vérifiez les nombres affichés et cliquez sur **Importer**. |
| 3 | Réglages → Consignes | Importez les préréglages ou les groupes. Relisez-les et choisissez **Tout enregistrer**. |

Chaque fichier de plan ou d’inventaire doit être au format JSON UTF-8 et ne pas dépasser 5 Mio. L’export de l’inventaire ignore les filtres et conserve uniquement les adresses des images des objets. L’import réutilise les pièces de même nom et ignore les fiches identiques. Une quantité ou une date différente peut créer une nouvelle fiche. Si plusieurs meubles correspondent, consultez le bilan et sélectionnez le bon meuble manuellement.

Réimporter le plan d’origine peut rétablir les liens manquants si le nom du plan est unique des deux côtés et que le reste du dessin est identique. Les préréglages importés sont copiés et les groupes rejoignent le préréglage actif. Les fichiers ne contiennent ni les identifiants de connexion, ni les discussions, ni les rappels, ni les clés API. Conservez une sauvegarde complète à part.
