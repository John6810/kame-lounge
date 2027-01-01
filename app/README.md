# KAME Cinémathèque 2.4

Android TV 8 et versions suivantes · `local.kame.cinema` · Version 2.4

[Galerie de 39 aperçus PC](Galerie-KAME-2.4.html) · [Résultats des 14 suites](Tests-V2.4.txt)

## Télécommande

| Pour… | Commande |
|---|---|
| Choisir un profil | Depuis les cartes de l’accueil, Retour puis Haut. Gauche et droite sélectionnent, OK confirme. |
| Changer la destination de Home | Réglages → Entrées et Home → Position au retour Home. OK fait défiler les trois choix. |
| Retrouver la série en cours | « Reprendre » sélectionne la première carte de cette rangée. En son absence, KAME revient à la première rangée visible. Ce choix est initialement actif sur Commun. |
| Garder sa place | « Dernière tuile » conserve la position durant la session. C’est le choix initial des profils personnels. « En haut » sélectionne la première carte de la première rangée disponible. |
| Personnaliser l’accueil | Réglages → Personnalisation. Gauche et droite changent de section. Haut et bas parcourent les options. Les réglages de rangées, de taille de texte, d’animation, du menu, de format d’affiches, du mode cinéma et du thème sont propres au profil. |
| Utiliser le mode cinéma | La flèche du bas signale la prochaine rangée disponible. Le bandeau privilégie la vignette horizontale fournie par la plateforme. L’affiche verticale seule reste entière dans le bandeau. |
| Choisir une plateforme | OK sur une carte ouvre sa fiche. Gauche et droite changent de source ou d’épisode. Après un choix explicite puis l’ouverture de la fiche dans une application, KAME mémorise la plateforme par série et par profil. La préférence ne doit pas substituer un autre épisode ni supprimer une reprise. Un filtre de recherche explicite reste prioritaire. |
| Lancer le titre affiché | Lecture ou Lecture/Pause. La destination dépend des liens publiés. Selon l’application, cela peut ouvrir une fiche ou le lecteur. |
| Ajouter à sa liste personnelle | Menu sur une carte média ou bouton dédié dans la fiche. Pour les anciennes éditions incertaines, passer par Réglages → Médiathèque → Ma liste · À identifier. |
| Organiser une soirée | Fiche → Soirée à deux · Classement anime → Ajouter à Soirée à deux. Refaire le parcours pour retirer le titre. Cette sélection commune est visible depuis les quatre profils dans Ma liste et sur l’accueil lorsque la rangée Ma liste est activée. Elle ne fusionne pas les listes personnelles. |
| Corriger un classement | Dans les mêmes options, sélectionner Classer comme anime. Oui et Non forcent un choix local. Auto revient au classement du catalogue. |
| Masquer une reprise | Maintenir OK sur la reprise et aller à droite. Choisir cet épisode ou la série pour les contenus épisodiques. Retour comme prochaine touche annule le masquage pendant 6,5 secondes. Ensuite, passer par Réglages → Médiathèque → Reprises masquées. Les historiques des plateformes ne sont pas modifiés. |
| Rechercher | Haut depuis la première ligne ou Bas depuis la dernière ligne du clavier donne accès aux résultats disponibles. Retour depuis les résultats ramène au clavier. « COEUR » trouve « Cœur ». |
| Filtrer | Menu sur le clavier ou bouton Filtres. Gauche et droite parcourent plateforme, genre, année ou durée sur la ligne sélectionnée. Valider Afficher les résultats. Retour annule les changements en attente. Après Réinitialiser, valider Afficher les résultats. Les filtres sont remis à zéro au changement de profil. |
| Déplacer un favori | Maintenir OK sur une application favorite, choisir Déplacer, puis gauche ou droite. OK enregistre et Retour annule. Le rafraîchissement du catalogue attend la fin de la modification si l’application est toujours présente. |
| Gérer les épingles | Maintenir OK sur une application ou une entrée, puis choisir Épingler. Réglages → Entrées et Home permet de déplacer ou de réassocier une épingle, même si sa source est momentanément absente. |
| Vérifier le fonctionnement | Réglages → Système → Diagnostic KAME. Il affiche l’état du service, le retour au réveil, les entrées détectées, le nombre de titres et le cache d’images en mémoire. |

## Sauvegardes et compatibilité

Le menu **Réglages → Système → Sauvegarde et restauration** propose deux copies privées datées. Chaque sauvegarde manuelle remplace la plus ancienne une fois l’écriture vérifiée. Elles disparaissent en cas de désinstallation ou d’effacement des données. Une restauration individuelle permet de choisir le profil à reprendre et le profil de destination. Les options communes, les noms et la liste Soirée à deux restent en place lors d’une restauration individuelle. L’annulation reprend le périmètre de la dernière restauration.

Le lecteur prend en charge les copies V2.3. Le format V2.4 ajoute les choix de destination Home, les plateformes par série, les corrections de classement et la liste commune. Les confirmations d’édition peuvent employer la nouvelle clé `k24-choice`. Une version antérieure ne connaît pas ces nouvelles données. Conserver une copie V2.3 si un retour à cette version est envisagé.

L’export fichier est **non chiffré**. Le mode complet inclut les quatre profils et l’historique local, dont les applications récentes et les titres masqués. Les exports allégés excluent cet historique, les préférences de plateforme et les corrections de classement. L’export du profil actif seul est allégé et exclut le nom et les données communes. Conserver les fichiers dans un emplacement privé. Les limites sont de 4 096 valeurs par liste et de 2 Mio pour le fichier entier.

Si Android propose un sélecteur factice, absent ou annulé, KAME oriente vers les copies internes. L’accès à un fichier externe dépend d’un sélecteur fonctionnel. Un export est relu avant confirmation. En cas d’interruption, les options de récupération permettent de réessayer et, si le journal est illisible, de l’isoler après confirmation ou de choisir une copie complète vérifiée.

[Compilation et versions](../docs/versions.md)
