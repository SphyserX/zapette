# Zapette

Appli Android « Télé » : les chaînes de la TNT en direct dans une seule appli, depuis leurs pages
officielles. Chaque chaîne s'ouvre dans une WebView sur sa page de direct ; le lecteur officiel lit
la vidéo avec ses pubs et son DRM. L'appli ne lit aucun flux, ne bloque aucune pub et ne voit aucun
mot de passe : on se connecte soi-même dans les pages des chaînes.

État : version de test. Android 8.0 ou plus, téléphones et tablettes, ARM 32 et 64 bits.

## Installer sur un appareil

1. Sur l'appareil, ouvrir la page [Releases](https://github.com/SphyserX/zapette/releases/latest)
   et télécharger le fichier `.apk`.
2. L'ouvrir. Android demande d'autoriser le navigateur à installer des applis : accepter.
3. Ou, depuis un ordinateur avec le câble USB et le débogage USB activé :
   `adb install -r zapette-0.1.0.apk`

## Comptes et plein écran

L'accueil montre l'émission en cours sur chaque chaîne, avec son image et son heure de fin.

Le bouton **Comptes** de l'accueil indique si chaque compte est connecté et ouvre la page de connexion officielle de TF1+, france.tv, M6+ et RMC+.
La session est commune à toutes les chaînes d'un même site.

Une chaîne affiche son numéro et son nom, puis passe en plein écran dès que sa vidéo démarre. La page du
site n'apparaît que si elle attend quelque chose : cookies, connexion ou message. Retour ramène à la liste des chaînes.

## Mettre à jour

L'appli vérifie les Releases au démarrage (au plus toutes les 6 heures). Si une version plus récente
existe, un bandeau « Nouvelle version disponible » apparaît avec un bouton **Mettre à jour** :
l'appli télécharge l'APK et ouvre la fenêtre d'installation d'Android. La première fois, Android
demande d'autoriser « Télé » à installer des applis. Les connexions sont conservées.

Une mise à jour ne s'installe que si elle est signée avec la même clé que l'appli installée.

## Compiler

Prérequis : JDK 17 et le SDK Android (platform 35, build-tools 35.0.0). Créer `local.properties`
avec `sdk.dir=<chemin du SDK>`, puis :

```sh
sh gradlew testDebugUnitTest assembleRelease
```

L'APK signé est dans `app/build/outputs/apk/release/`. Sans `keystore.properties`, Gradle produit
un APK non signé, qui ne s'installe pas par-dessus une version signée.

Sur la machine Linux de développement, `bash tools/build-linux.sh` compile depuis une copie locale
(le dossier synchronisé ne supporte ni liens symboliques ni bit exécutable).

## Signature

`keystore/tele-release.jks` et `keystore.properties` (racine du projet) ne sont jamais dans git.
Garder une copie de ces deux fichiers hors de cet ordinateur : sans eux, aucune mise à jour ne
pourra plus s'installer sur les appareils.

## Publier une version

1. Augmenter `versionCode` et `versionName` dans `app/build.gradle.kts`.
2. `bash tools/release.sh` : compile, teste, puis crée la Release GitHub `v<versionName>`
   avec l'APK.

## Corriger le lien d'une chaîne

Les chaînes sont dans `app/src/main/assets/channels.json` :

```json
{ "id": "tf1", "number": 1, "name": "TF1", "url": "https://www.tf1.fr/tf1/direct",
  "mode": "webview", "package": "fr.tf1.mytf1", "color": "#0B4EA2", "guide": "TF1.fr", "enabled": true }
```

- `url` : page officielle du direct, en `https://` uniquement.
- `mode` : `webview` (dans l'appli) ou `external` (ouvre l'appli officielle `package`, sinon le
  navigateur). Passer une chaîne en `external` si sa page refuse de lire dans l'appli.
- `guide` : identifiant de la chaîne dans le guide des programmes (format XMLTV).
- `enabled` : `false` pour masquer une chaîne.

Un fichier invalide est refusé en entier. Après modification : recompiler et publier une version.

## Guide des programmes

Les programmes viennent du projet bénévole [XML TV Fr](https://github.com/racacax/XML-TV-Fr)
(fichier TNT de xmltvfr.fr, publié une fois par jour). L'appli le lit directement, le garde quelques
jours sur l'appareil et télécharge les images depuis les adresses qu'il indique. L'adresse est dans
`AppConfig.kt` (`GUIDE_URL`). Sans guide, l'accueil affiche les chaînes seules.

## Dépannage

TF1+ affiche « Un bloqueur de publicité empêche la lecture » quand le réseau filtre les pubs (DNS privé,
Pi-hole, AdGuard) : il faut exclure l'appareil du filtrage.

`adb logcat -s Tele` affiche les erreurs de chargement et les demandes DRM refusées.

## Licence

[PolyForm Noncommercial 1.0.0](LICENSE.md) : réutilisation, modification et forks autorisés,
usage commercial interdit (vente comprise).
