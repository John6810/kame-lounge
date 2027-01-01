# Kame Lounge 2.5.1

Android TV 8 et versions suivantes · `local.kame.cinema` · Version 2.5.1

[Voir les 59 aperçus PC](Galerie-Kame-Lounge-2.5.1.html) · [Lire les résultats des 18 suites](Tests-V2.5.1.txt)

Le menu ouvert affiche **Kame Lounge** et le menu compact affiche **KL**. Dans les réglages Android, le service d’accessibilité apparaît sous **Kame Lounge • Bouton Home**.

## Utiliser la télécommande

| Action | Parcours |
|---|---|
| Choisir un profil | Depuis les cartes de l’accueil, Retour puis Haut. Gauche et droite sélectionnent, OK confirme. |
| Activer la présentation cinéma | Réglages → Personnalisation → Mode cinéma. Le thème Glacier se choisit sur la ligne suivante, Couleur du profil. |
| Ouvrir les actions d’une carte | Maintenir OK. Sur la première rangée, Haut permet aussi de rejoindre les boutons. Gauche et droite déplacent la sélection. Bas revient à la carte. |
| Choisir une source depuis le bandeau cinéma | Choisir Sources lorsqu’il y a plusieurs destinations. Haut et bas parcourent les propositions, OK ouvre celle qui est affichée, Retour annule. Le nombre compte les destinations, y compris les épisodes différents d’une même plateforme. |
| Reprendre directement | La touche Lecture ouvre le lien publié sur la carte. Une plateforme peut ouvrir sa fiche au lieu du lecteur. Kame Lounge mémorise le choix d’une plateforme par série et par profil après une ouverture réussie. La priorité s’applique uniquement à une destination compatible. |
| Partager un titre | Dans le bandeau cinéma, rejoindre le dernier bouton « + Soirée à deux ». Le bouton « − Soirée à deux » le retire. En mode classique, utiliser la fiche puis « Soirée à deux · Classement anime ». La sélection est commune aux quatre profils, les listes personnelles restent séparées. |
| Ajouter à sa liste personnelle | Menu sur une carte ou bouton Ma liste dans le bandeau ou la fiche. |
| Gérer les titres indisponibles | Réglages → Médiathèque → Listes · À identifier. Gauche et droite passent entre Ma liste et Soirée à deux. Choisir l’édition, garder le titre pour plus tard ou confirmer son retrait. La confirmation part sur Annuler. |
| Rattacher d’anciens choix | Fiche → Soirée à deux · Classement anime → Retrouver les anciens choix. L’option apparaît pour une édition datée compatible lorsqu’un choix sans année est en attente. Vérifier l’année avant de confirmer. |
| Corriger le classement | Dans les options du titre, « Classer comme anime » propose Auto, Oui et Non. Le choix reste personnel. |
| Masquer une reprise | Maintenir OK, puis sélectionner l’épisode ou la série. Retour comme touche suivante annule pendant 6,5 secondes. Ensuite, passer par Réglages → Médiathèque → Reprises masquées. Si l’épisode ne peut pas être distingué, Kame Lounge refuse le masquage individuel. |
| Rechercher | Haut depuis la première ligne ou Bas depuis la dernière ligne atteint les résultats. Retour revient au clavier. Menu sur le clavier ouvre les filtres. En l’absence de genres ou d’années exploitables, le panneau l’indique. Réinitialiser puis Afficher les résultats efface les filtres. |
| Conserver une épingle HDMI absente | Épingler l’entrée voulue, puis Réglages → Entrées et Home → Garder les épingles HDMI absentes. Une entrée manquante apparaît grisée. OK relance la détection. La commutation requiert une entrée confirmée. Un changement d’identité demande une réassociation dans Gérer les épingles. |
| Déplacer un favori | Maintenir OK sur une application favorite, choisir Déplacer puis gauche ou droite. OK enregistre et Retour annule. |
| Choisir la destination Home | Réglages → Entrées et Home → Position au retour Home. « Reprendre » est le choix initial de Commun. « Dernière tuile » conserve la sélection pendant la session. « En haut » choisit la première carte visible. |
| Vérifier le retour automatique | Réglages → Système → Diagnostic Kame Lounge. Deux lignes distinguent les dernières demandes de retour Home et de retour au réveil. Une confirmation suppose que la demande a été reçue et que l’accueil a repris la main. |

## Données et limites

- Le service d’accessibilité de Kame Lounge assure le retour depuis Google TV. « Afficher Kame Lounge au réveil » est commun aux quatre profils. Les deux états de diagnostic restent sur cet appareil, sans titre visionné ni liste d’événements. Un retour peut rester non confirmé si l’application est interrompue.
- Le diagnostic compte les titres distincts publiés par Jellyfin, Crunchyroll et ADN dans le catalogue Android TV. Un titre peut figurer sur plusieurs plateformes. Les comptes des applis et le suivi de lecture Android TV restent partagés. Ces profils ne sont pas un contrôle parental.
- Les métadonnées manquantes peuvent provenir d’un aperçu correspondant de la même plateforme. Sans donnée de genre, Kame Lounge affiche « Genre indisponible ». Les choix de plateforme, les masquages et le classement anime suivent l’édition lorsque les identifiants concordent. Les anciennes copies sans preuve suffisante peuvent demander un rattachement manuel.
- Après Home, l’arrivée tardive d’un catalogue peut repositionner « Reprendre » ou « En haut » si la personne n’a pas déjà navigué. Un nouvel appui sur la télécommande ou une action d’accessibilité rend la sélection à la personne.
- Le chargement d’images prévoit trois lectures et une place supplémentaire pour la sélection. Une lecture qui n’aboutit pas est annulée logiquement après neuf secondes. Si quatre lecteurs restent bloqués malgré l’interruption, les nouvelles images attendent qu’une place se libère. Les tentatives suivantes sont espacées. Le cache d’images en mémoire est limité à 24 Mio.

## Sauvegarde et restauration

Depuis Réglages → Système → Sauvegarde et restauration, on peut conserver deux copies privées complètes avec rotation et une copie individuelle par profil. Les copies allégées de repli ont des emplacements séparés. Une copie individuelle exclut les noms et données communes. Les copies privées disparaissent si les données de l’application sont effacées ou si elle est désinstallée.

La restauration ciblée propose le profil d’origine en premier. Choisir une ou plusieurs catégories parmi affichage, accueil, favoris et épingles, Ma liste et historique local. La comparaison et l’annulation suivent le périmètre choisi. Les options communes et la sélection partagée ne changent que lors d’une restauration globale. Les valeurs par défaut de Commun et des profils personnels sont prises en compte lors d’une copie croisée.

Kame Lounge lit les copies 2.3, 2.4 et 2.5 et conserve le format de la 2.5. Les nouveaux exports portent le nom `Kame-Lounge-2.5.1-AAAAMMJJ-HHMMSS.kame`. Garder une copie précédente pour un éventuel retour à une ancienne version. Chaque copie est limitée à 2 Mio et chaque collection à 4 096 valeurs. La taille de la copie et celle de l’annulation sont vérifiées avant confirmation. En cas de dépassement, utiliser la copie d’un seul profil.

Les fichiers exportés sont **non chiffrés**. Les exports allégés excluent les historiques, masquages, préférences de plateforme, classements manuels et données de rattachement. Si le sélecteur de fichiers de la TV ne fonctionne pas, Kame Lounge propose une copie privée sur la TV. Cette copie ne protège pas contre la perte ou la réinitialisation de la TV.

[Compilation et versions](../docs/versions.md)
