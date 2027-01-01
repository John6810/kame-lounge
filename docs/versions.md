# Kame Lounge · Versions et compilation

[Présentation](../README.md) · [Guide](../app/README.md)

## Versions

| Version | Code Android | Évolution | Installation |
| --- | ---: | --- | --- |
| [2.5.1](https://github.com/John6810/kame-lounge/releases/tag/v2.5.1) | 27 | Nouveau nom, nouvelle bannière et menus Kame Lounge. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.5.1/Kame-Lounge-v2.5.1.apk) |
| [2.5](https://github.com/John6810/kame-lounge/releases/tag/v2.5) | 26 | Raccourcis cinéma, choix de la source, épingles HDMI absentes, diagnostic Home et réveil, restauration par catégorie. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.5/KAME-V2.5.apk) |
| [2.4](https://github.com/John6810/kame-lounge/releases/tag/v2.4) | 25 | Soirée à deux, filtres de recherche, éditions, diagnostic et sauvegardes par profil. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.4/KAME-V2.4.apk) |
| [2.3](https://github.com/John6810/kame-lounge/releases/tag/v2.3) | 24 | Mode cinéma, thèmes, changement rapide de profil, gestion des épingles et sauvegardes. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.3/KAME-V2.3.apk) |
| [2.2.1](https://github.com/John6810/kame-lounge/releases/tag/v2.2.1) | 23 | Correction de la détection HDMI tardive et du retour des épingles après la veille. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.2.1/KAME-V2.2.1.apk) |
| [2.2](https://github.com/John6810/kame-lounge/releases/tag/v2.2) | 22 | Profils, rangées personnalisables et épingles pour les applications et les entrées HDMI. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.2/KAME-V2.2.apk) |
| [2.1](https://github.com/John6810/kame-lounge/releases/tag/v2.1) | 21 | Navigation à la télécommande, service du bouton Home et retour au réveil. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.1/KAME-V2.1.apk) |
| [2.0](https://github.com/John6810/kame-lounge/releases/tag/v2.0) | 20 | Accueil Android TV, fiches, reprises, favoris et recherche. | [APK](https://github.com/John6810/kame-lounge/releases/download/v2.0/KAME-V2.apk) |

## Compiler sur PC

Utiliser PowerShell 7 sur Windows avec le JDK 17, la plateforme Android 34 et les Build Tools 34. Placer les outils dans `tools/` à la racine du dépôt ou définir la variable d’environnement `KAME_TOOLS` avec le chemin absolu de leur dossier.

| Dossier | Contenu |
| --- | --- |
| `jdk-17…/` | Un seul dossier commençant par `jdk`, avec `bin/javac.exe` |
| `android-34/` | Le fichier `android.jar` de la plateforme |
| `android-14/` | Les Build Tools 34 avec aapt, d8 et zipalign |

Dans `app/`, lancer `./build.ps1`. Le script compile le code Java, prépare les ressources et produit un APK aligné **non signé** sous `build/`. Pour une installation locale, signer cette compilation avec sa propre clé. Android exige la signature d’origine pour mettre à jour une installation existante.

## Vérifier une publication

Les APK des [publications GitHub](https://github.com/John6810/kame-lounge/releases) sont les originaux signés. Comparer leur empreinte SHA-256 avec le fichier `SHA256SUMS.txt` de la version correspondante. La commande `apksigner verify --print-certs` permet de vérifier la signature et de lire le certificat public.

## À propos des sources

L’historique public a été reconstitué par version. Le code Java, les manifestes et les ressources des applications sont conservés. Les scripts de compilation sont adaptés à un environnement sans clé de publication. Les visuels de l’interface sont issus du simulateur PC, avec des données fictives.

Dans `app/`, lancer `./test.ps1` pour exécuter les 18 suites de tests PC avec des données fictives.
