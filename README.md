<a href="https://john6810.github.io/kame-lounge/"><img src="docs/kame-lounge.png" width="100%" alt="Kame Lounge — un lanceur pour Android TV"></a>

<p align="center">
  <strong><a href="https://john6810.github.io/kame-lounge/">Explorer la vitrine</a></strong>
  &nbsp; · &nbsp; <a href="https://john6810.github.io/kame-lounge/#interface">Visiter les cinq écrans</a>
  &nbsp; · &nbsp; <a href="https://john6810.github.io/kame-lounge/#telecommande">Découvrir les commandes</a>
</p>

## L’idée derrière Kame Lounge

Je voulais pouvoir reprendre une série, retrouver un film mis de côté ou passer à la console depuis le même écran. J’ai construit Kame Lounge autour de ces trois gestes, avec la télécommande comme seul point de départ.

[![Mode cinéma, sélection du titre Le ciel de minuit](app/apercus/25-accueil.png)](https://john6810.github.io/kame-lounge/#accueil)

## Du canapé à l’écran

| [![Choix de la plateforme](app/apercus/25-sources.png)](https://john6810.github.io/kame-lounge/#sources) | [![Sélecteur de profils](app/apercus/profils-rapides.png)](https://john6810.github.io/kame-lounge/#profils) |
| --- | --- |
| **Choisir la bonne reprise**<br>Pour un même titre, le sélecteur distingue une reprise d’épisode de l’ouverture d’une fiche de série. | **Retrouver ses repères**<br>Un profil commun et trois profils personnels permettent de choisir ses rangées, ses favoris et son thème. |
| [![Sélection Soirée à deux](app/apercus/soiree-24.png)](https://john6810.github.io/kame-lounge/#soiree) | [![Épingle HDMI pour la console](app/apercus/25-ps5-presente.png)](https://john6810.github.io/kame-lounge/#entrees) |
| **Préparer la soirée**<br>Une liste partagée rassemble les titres à voir ensemble. Chacun garde aussi sa propre liste. | **Passer à la console**<br>Une entrée HDMI peut rester épinglée à l’accueil, même quand sa détection prend du temps. |

*Tous les visuels de cette présentation proviennent du simulateur PC et utilisent un catalogue fictif.*

## Sous le capot

L’interface est dessinée en Java avec Android Canvas. Le catalogue est construit à partir des titres publiés par les applications sur Android TV. Le simulateur PC reproduit les déplacements et les appuis de la télécommande pour vérifier le comportement des écrans.

[Guide de l’application](app/README.md) · [Résultats des 18 suites PC](app/Tests-V2.5.1.txt) · [Versions et compilation](docs/versions.md)

[**Télécharger la version 2.5.1**](https://github.com/John6810/kame-lounge/releases/tag/v2.5.1) · [Toutes les versions](https://github.com/John6810/kame-lounge/releases)
