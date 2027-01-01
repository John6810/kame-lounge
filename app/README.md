# KAME Cinémathèque 2.3

Android TV 8 et versions suivantes · `local.kame.cinema` · Version 2.3

## Utilisation à la télécommande

| Je veux… | Touches ou menu |
|---|---|
| Changer de profil | Depuis les cartes de l’accueil, Retour puis Haut. Gauche et droite sélectionnent, OK confirme et Retour annule. Le repère près de l’heure correspond au profil actif. Les réglages permettent toujours de renommer les profils personnels. |
| Agrandir le visuel | Réglages → Mode cinéma. Le film ou la série occupe le bandeau, avec une seule rangée visible et un résumé accessible dans la fiche. Haut et bas permettent toujours de changer de rangée. |
| Changer la couleur | Réglages → Couleur du profil. Appuis sur OK pour passer entre Or, Glacier, Menthe et Rose. |
| Personnaliser les suggestions | Réglages → Pour toi d’après. « Ma liste » utilise les genres de ce profil. « Liste + TV » tient aussi compte de la reprise partagée. |
| Ouvrir directement un titre | Touche Lecture ou Lecture/Pause sur une carte média ou dans la fiche. La plateforme décide si le lien peut démarrer la lecture, ouvrir une fiche ou seulement ouvrir l’application. OK sur une carte conserve l’accès à la fiche. |
| Masquer une reprise | Dans Reprendre ou Animes en cours, maintenir OK puis choisir Masquer. Pour annuler, Réglages → Reprises masquées, puis choisir un élément ou Tout réafficher. Le masquage reste local et ne supprime aucun historique. |
| Choisir un épisode | Ouvrir la fiche et utiliser gauche et droite. Si la source choisie disparaît, KAME ferme la fiche et prévient avant toute nouvelle sélection. |
| Gérer Ma liste | Menu sur une carte ou bouton dans la fiche. Un ajout conserve la fiche ouverte. Pour les anciennes éditions incertaines, passer par À identifier dans Ma liste ou Réglages → Ma liste · À identifier. Choisir le titre, son édition puis confirmer. Le retrait demande aussi confirmation. |
| Trouver un titre | Recherche ignore les accents et la ponctuation. « PSYCHO PASS » trouve « Psycho-Pass ». La requête et le nombre de résultats sont exposés à l’accessibilité après une courte pause. |
| Épingler une entrée ou une application | Appui long sur OK ou Menu, puis Épingler. Gérer les épingles dans Réglages permet de changer l’ordre. OK valide un déplacement et Retour l’annule. Une entrée absente peut être retirée ou réassociée à une entrée détectée après confirmation. |
| Modifier les rangées | Réglages → Rangées de l’accueil. Gauche et droite déplacent, OK masque ou affiche. La remise à zéro de l’ordre garde les épingles. |
| Déplacer une application favorite | Dans Favoris, maintenir OK, puis Déplacer. Gauche et droite déplacent, OK enregistre et Retour annule. |
| Vérifier le retour automatique | Réglages → Service du bouton Home. Vérifier séparément le service d’accessibilité et l’option commune Toujours afficher KAME au réveil. OK ouvre les réglages Android d’accessibilité. |

## Valeurs initiales et mise à jour

La présentation classique et la couleur Or sont les valeurs par défaut. Les réglages de la 2.2.1, le profil actif, l’ordre des rangées, les favoris, les épingles et l’option de réveil sont relus dans les mêmes fichiers privés. Par défaut, Commun tient compte des reprises partagées pour les suggestions, les trois profils personnels se basent sur Ma liste. Les comptes des plateformes, les titres disponibles et le suivi Android TV restent partagés. Ces profils ne sont pas un contrôle parental.

Les entrées de Ma liste utilisent toujours `list22`. Les anciens titres devenus ambigus restent en attente jusqu’au choix explicite de la bonne édition. La V2.3 ajoute les marqueurs `k23-wait` et `k23-choice`. Une version antérieure ne connaît pas ces marqueurs. Pour les titres portant le même nom et des métadonnées identiques, la précision dépend des identifiants fournis par les applications.

## Réveil, entrées TV et affiches

La détection HDMI dispose de sa propre file de travail. À la reprise, une ancienne entrée reste inactivable jusqu’à confirmation de son identifiant. La détection utilise les événements Android et des lectures à la reprise puis à 1,5, 4,5, 10, 20 et 35 secondes. Une erreur à la dernière lecture déclenche une nouvelle tentative après 2 secondes. Si le service ne répond jamais, un délai supplémentaire de 8 secondes fait sortir du mode Détection. Une erreur persistante affiche Indisponible et propose Réessayer.

Une absence confirmée masque la carte sur l’accueil à la fin de la détection. Le gestionnaire garde son emplacement et le dernier nom connu par profil. Le nom seul ne suffit pas pour réassocier une entrée. Le gestionnaire ne commande ni l’allumage ni la commutation HDMI.

Les fiches distinguent l’origine de l’affiche et l’application chargée de la lecture. Une image peut être empruntée à une autre source du même titre avec les contrôles d’origine de cette source. Les lectures réseau et les plateformes ne sont pas sollicitées par les tests PC.

## Sauvegarde et restauration

Réglages → Sauvegarde et restauration propose une copie privée sur la TV, sa restauration, l’annulation de la dernière restauration et l’export ou l’import d’un fichier `.kame` si le système dispose d’un sélecteur. La copie privée remplace la précédente après confirmation. Elle est supprimée avec les données de l’application.

La restauration concerne les **quatre profils** et l’option commune du réveil. Un aperçu précède la confirmation. KAME conserve une copie d’annulation et un journal de récupération en cas d’interruption. Si la récupération demande de libérer de l’espace, utiliser les réglages Android puis réessayer avec OK.

Le format v1 vérifie le type des données et leur intégrité, avec une limite de 2 Mio et 4 096 valeurs par liste. Le fichier exporté est **non chiffré**. Le conserver dans un emplacement privé. Il peut contenir des noms de profils, titres, listes, réglages et raccourcis. Les comptes, mots de passe, données de lecture des plateformes, permissions et affiches sont exclus.

[Compilation et versions](../docs/versions.md)
