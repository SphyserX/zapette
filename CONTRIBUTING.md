# Participer

Les questions, les bugs et les idées passent par les [issues](https://github.com/SphyserX/zapette/issues).
Pour un changement important, ouvrez d'abord une issue : on se met d'accord avant que vous passiez du temps dessus.

## Les limites du projet

Zapette ouvre les pages officielles des chaînes, rien d'autre. Une proposition est refusée si elle :

- extrait ou rediffuse un flux vidéo ;
- contourne un DRM, un compte obligatoire ou une restriction de pays ;
- bloque ou saute les publicités ;
- se fait passer pour un autre navigateur ;
- lit, enregistre ou transmet un mot de passe ;
- ajoute un traceur, des statistiques ou un serveur ;
- rend l'appli payante ou y ajoute de la publicité ;
- ajoute le logo d'une chaîne.

L'appli s'adresse à quelqu'un qui n'est pas à l'aise avec la technique : un écran, une action, des phrases simples.

## Mettre le projet en route

Il faut un JDK 17 ou 21 et le SDK Android (platform 37, build-tools 36.0.0).

```sh
git clone https://github.com/SphyserX/zapette.git
cd zapette
echo "sdk.dir=/chemin/vers/Android/Sdk" > local.properties
sh gradlew assembleDebug
```

L'APK est dans `app/build/outputs/apk/debug/`. Il est signé avec votre clé de test : désinstallez d'abord la version
officielle, ou utilisez un émulateur.

## Tester

```sh
sh gradlew testDebugUnitTest lintDebug      # sans appareil
sh gradlew connectedDebugAndroidTest        # avec un appareil ou un émulateur
```

Le script qui tourne dans les pages des chaînes (`app/src/main/assets/player.js`) se teste à part, dans Chromium, sur des
pages d'exemple, sans appareil et sans contacter les sites. Il faut Node 22 ou plus récent :

```sh
cd tests/player
npm ci
npx playwright install chromium              # la première fois
npm test
```

Chaque état listé en tête de `player.js` doit avoir au moins un cas. Un test marqué `todo` montre un défaut connu.

Les tests JVM simulent Android : ils ne prouvent rien sur la lecture d'une chaîne. Un changement du lecteur
(`PlayerActivity`, `AutoFullscreen`, `player.js`) s'essaie sur un appareil, avec au moins une chaîne de chaque site.

GitHub relance la compilation, le lint et les tests, dont ceux du script, sur chaque proposition, sauf ceux qui ouvrent de vraies pages :
`PlayerDeviceTest` et `AutoFullscreenDeviceTest`. Lancez-les vous-même si vous touchez au lecteur, depuis une connexion en
France, sur un appareil ou un émulateur avec accélération graphique.

## Où se trouve quoi

| Fichier | Rôle |
|---|---|
| `app/src/main/assets/channels.json` | les chaînes : adresse, couleur, guide |
| `ChannelStore`, `Channel` | la lecture de cette liste, dans l'appli puis sur la branche `main` |
| `AppConfig` | les adresses et les délais |
| `MainActivity`, `ChannelRow`, `LastChannel` | l'accueil et la dernière chaîne regardée |
| `Guide`, `Previews` | les programmes et leurs images |
| `PlayerActivity`, `PlayerScreen` | la page d'une chaîne et ce qui l'entoure |
| `AutoFullscreen`, `assets/player.js` | le plein écran : ce que voit l'appli, ce qui se passe dans la page |
| `Ui`, `SystemBars` | les éléments communs aux écrans |
| `Account`, `AccountsActivity` | les comptes et leur état |
| `Updater`, `Release` | les mises à jour |

## Proposer un changement

1. Partez de `main`, sur une branche à vous.
2. Un sujet par proposition, avec un test quand c'est possible.
3. Textes affichés en français, dans `strings.xml`. Commentaires du code en anglais, qui disent ce que fait le code.
4. Pas de nouvelle dépendance dans l'appli sans en parler avant.
5. Message de commit : une ligne qui dit ce qui change.

En proposant du code, vous acceptez qu'il soit publié sous la [licence du projet](LICENSE.md).
