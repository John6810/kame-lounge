# KAME Cinémathèque 2.2.1

Android TV 8 et versions suivantes · `local.kame.cinema` · Version 2.2.1

## Retour des entrées HDMI au réveil

KAME écoute les ajouts, retraits, mises à jour et changements d’état des entrées Android TV. En cas d’événements rapprochés, une seule lecture est demandée après 220 ms de calme. À la reprise, une lecture immédiate et des vérifications à 1,5, 4,5, 10, 20 et 35 secondes couvrent aussi les périphériques qui reviennent sans événement. L’écoute est suspendue lorsque l’activité est arrêtée. Un résultat tardif de l’ancienne session est ignoré.

Pendant cette période, une entrée épinglée précédemment visible peut rester affichée avec la mention « Détection… ». Le nom vient de la mémoire de l’activité. On ne peut pas activer ce raccourci tant qu’Android ne reconnaît pas le même identifiant. Si l’appareil reste absent, la carte se masque après la dernière vérification valide et son épingle reste enregistrée pour une prochaine détection. KAME n’envoie aucune commande d’allumage HDMI. Un périphérique dont l’identifiant change peut nécessiter un nouvel épinglage.

## Prise en main

| Action | Télécommande |
| --- | --- |
| Personnaliser l’accueil | Réglages → Rangées de l’accueil. Haut et bas sélectionnent la rangée. Gauche la remonte, droite la descend. OK la masque ou la réaffiche. |
| Restaurer la disposition | Dernière ligne de cet écran. La restauration garde les épingles et les favoris. Si l’accueil est vide, OK ouvre directement cet écran. |
| Épingler une application ou une entrée HDMI | Maintenir OK ou appuyer sur Menu, puis choisir Épingler. La même action permet de détacher la carte. |
| Déplacer un favori | Dans Favoris ou Applications favorites, maintenir OK, puis choisir Déplacer. Gauche et droite modifient l’aperçu. OK enregistre. Retour annule. |
| Passer à un autre profil | Réglages → Profils locaux. Choisir Commun ou un des trois profils personnels. Le dernier choix reste actif à la réouverture. |
| Renommer un profil personnel | Activer le profil, revenir dans Profils locaux, puis choisir Renommer le profil actif. |
| Suivre un titre | Appuyer sur Menu sur sa carte ou utiliser le bouton de sa fiche. |
| Changer de source ou d’épisode | Dans une fiche, utiliser gauche et droite. La plateforme, la saison, l’épisode et le rang sont indiqués quand les données existent. |

La rangée Épinglés est distincte des applications favorites. Les rangées sans contenu et les raccourcis indisponibles se cachent automatiquement. Ils reviennent quand leurs éléments redeviennent disponibles. Si une rangée a été masquée volontairement, il faut la réafficher dans les réglages.

## Données et limites

- **Commun** réutilise le fichier de préférences de la V2.1. Ma liste utilise une nouvelle entrée, `list22`, initialisée à partir de `list`. L’ancienne entrée est conservée. Elle ne reçoit pas les nouvelles modifications.
- Les trois profils facultatifs ont chacun leurs favoris, leur historique local d’ouverture, leur liste, leurs épingles, l’ordre des rangées et leurs options d’affichage. Il n’y a ni compte ni code de verrouillage. Les mêmes comptes de streaming et les informations de reprise Android TV restent partagés.
- L’option **Toujours afficher KAME au réveil** reste commune. Elle conserve sa valeur en cas de mise à jour. Elle est désactivée sur une installation neuve. Elle dépend du service d’accessibilité déjà utilisé pour Home.
- L’identité des titres utilise des empreintes locales des identifiants et des liens des fournisseurs. KAME réessaie les entrées absentes ou ambiguës à chaque chargement. Si une requête échoue, la migration par titre est suspendue. Des homonymes avec des métadonnées identiques peuvent encore se confondre. Une ancienne clé sans identifiant ne permet pas toujours de reconnaître la bonne édition.
- Deux épisodes numérotés séparément peuvent conserver le même lien. La destination réelle dépend de l’application de streaming. Elle peut ouvrir la fiche de la série.
- Quand KAME passe en arrière-plan, les lectures d’images en cours peuvent se terminer et la file attend la reprise pour en commencer de nouvelles. Le service vérifie que l’écran est interactif avant de demander l’ouverture de KAME.

[Compilation et versions](../docs/versions.md)
