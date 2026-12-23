# Zapette

[![Tests](https://github.com/SphyserX/zapette/actions/workflows/tests.yml/badge.svg)](https://github.com/SphyserX/zapette/actions/workflows/tests.yml)

**Zapette**, une appli Android pour regarder les chaînes gratuites de la TNT en direct. On voit ce qui passe, on touche une
chaîne, elle s'ouvre en plein écran.

> **Projet indépendant.** Zapette n'est ni éditée, ni approuvée, ni soutenue par les chaînes citées ou leurs groupes. Elle
> ouvre leurs pages officielles, c'est tout. Les noms des chaînes appartiennent à leurs propriétaires.

<p>
  <img src="docs/accueil.png" width="260" alt="Accueil : la dernière chaîne regardée en haut, puis une ligne par chaîne avec le programme en cours">
  <img src="docs/comptes.png" width="260" alt="Écran Comptes : un bouton Se connecter par site">
</p>

*Captures avec des programmes d'exemple. Dans l'appli, chaque ligne montre aussi l'image de l'émission.*

> **L'appli peut casser à tout moment.** Elle dépend des sites des chaînes : si l'un d'eux change sa page, sa connexion ou
> son lecteur, la chaîne peut ne plus s'ouvrir, perdre le son ou rester hors du plein écran. Dans ce cas,
> [ouvrez une issue](https://github.com/SphyserX/zapette/issues/new?template=chaine.yml) en indiquant la chaîne.

## Installer

Il faut Android 8 ou plus, sur téléphone ou tablette.

1. Sur l'appareil, ouvrez la [dernière version](https://github.com/SphyserX/zapette/releases/latest) et téléchargez le
   fichier `.apk`.
2. Ouvrez-le. Android demande d'autoriser le navigateur à installer des applis : acceptez.
3. Dans Zapette, touchez **Comptes** et connectez-vous une fois à chaque site.

L'appli signale ensuite elle-même les nouvelles versions.

**Vous avez déjà « Télé » (1.0.1 ou avant) ?** L'appli a changé de nom et ne peut pas se mettre à jour toute seule cette
fois-ci. Désinstallez « Télé », installez Zapette, puis reconnectez-vous à chaque site.

## Ce qu'elle fait

- **Le programme en cours** sur chaque chaîne, avec son image et son heure de fin.
- **Le plein écran automatique** dès que la vidéo démarre. Retour ramène à la liste.
- **« Reprendre »**, en haut de l'accueil, pour revenir à la dernière chaîne regardée.
- **Une seule connexion par site**, avec l'état « Connecté » ou « Non connecté ».
- **Des mises à jour en un bouton**, vérifiées avant l'installation.

## Comment ça marche

Zapette ouvre la page de direct officielle de chaque chaîne. C'est le lecteur du site qui joue la vidéo, avec ses pubs et
ses protections. L'appli n'extrait aucun flux, ne bloque aucune pub et ne voit aucun mot de passe. Elle n'a ni traceur,
ni statistiques, ni serveur. Le détail est dans [SECURITY.md](SECURITY.md).

| Compte gratuit | Chaînes |
|---|---|
| TF1+ | TF1, TMC, TFX, LCI, TF1 Séries Films |
| france.tv | France 2, 3, 4, 5, LCP, franceinfo |
| M6+ | M6, W9, Gulli, 6ter |
| RMC+ | RMC Story, RMC Découverte, RMC Life |
| Aucun | Arte, BFMTV, CNEWS, CStar, T18, NOVO19, L'Équipe |

CStar et L'Équipe s'ouvrent sur la page de leur direct chez Dailymotion, tenue par la chaîne.

## En cas de problème

- **« Un bloqueur de publicité empêche la lecture » (TF1+)** : le réseau filtre les pubs, par un DNS privé, Pi-hole ou
  AdGuard. Excluez l'appareil du filtrage.
- **« … ne veut pas se lire ici »** : le site refuse la lecture dans l'appli. C'est arrivé avec M6+ sur une ancienne version
  d'Android System WebView : mettez ce composant à jour dans le Play Store. Sinon, le bouton ouvre l'appli officielle.
- **France 4 demande parfois un compte** : le site ne laisse libres que certains programmes.
- **Refuser les cookies** bloque TF1+ et M6+, qui demandent alors de payer.

Autre chose ? [Ouvrez une issue](https://github.com/SphyserX/zapette/issues/new/choose), sans jamais y mettre de mot de
passe.

## Participer

Les contributions sont bienvenues : [CONTRIBUTING.md](CONTRIBUTING.md) explique comment compiler, tester et proposer un
changement, et ce que le projet refuse.

### Modifier une chaîne

Tout est dans [`channels.json`](app/src/main/assets/channels.json) :

```json
{ "id": "tf1", "number": 1, "name": "TF1", "url": "https://www.tf1.fr/tf1/direct",
  "mode": "webview", "package": "fr.tf1.mytf1", "color": "#0B4EA2", "guide": "TF1.fr", "enabled": true }
```

- `url` : page officielle du direct, en `https://` uniquement.
- `mode` : `webview` (dans l'appli) ou `external` (appli officielle `package`, sinon le navigateur).
- `guide` : identifiant de la chaîne dans le guide des programmes, au format XMLTV.
- `enabled` : `false` pour masquer la chaîne.

Un fichier invalide est refusé en entier.

Les applis installées relisent ce fichier sur la branche `main`, au plus toutes les 6 heures : un changement fusionné arrive
chez tout le monde sans nouvelle version, essayez-le donc avant. Augmentez `version` à chaque changement. Une liste dont la
`version` est plus petite que celle de l'appli est ignorée.

### Publier une version

Réservé au détenteur de la clé de signature (`keystore.properties` et `keystore/`, jamais dans git). Augmentez
`versionCode` et `versionName` dans `app/build.gradle.kts`, puis lancez `bash tools/release.sh`, ou
`bash tools/release.sh --pre` pour une pré-version, que l'appli ne propose pas.

## Guide des programmes

Les programmes viennent de [XML TV Fr](https://github.com/racacax/XML-TV-Fr), un projet bénévole. L'appli lit son fichier
directement, sans copie dans ce dépôt. S'il est indisponible, l'accueil affiche les chaînes seules.

## Éditeurs et ayants droit

Vous éditez une chaîne, un site ou un contenu cité ici, et sa présence vous pose problème ?
[Ouvrez une issue](https://github.com/SphyserX/zapette/issues/new?template=ayant-droit.yml) en indiquant la chaîne ou le
contenu concerné. Sur demande de son éditeur, une chaîne est retirée de la liste, que les applis installées
relisent dans la journée, et de la version suivante.

## Gratuite, sans pub

L'appli est gratuite et le restera : pas de version payante, pas d'abonnement, pas de publicité ajoutée. Les seules pubs
sont celles des sites des chaînes, laissées telles quelles.

## Licence

[PolyForm Noncommercial 1.0.0](LICENSE.md) : vous pouvez utiliser, modifier et partager le code, sauf pour un usage
commercial.
