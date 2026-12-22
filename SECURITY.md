# Sécurité

Seule la dernière version publiée est suivie.

## Signaler un problème

Ouvrez une [issue](https://github.com/SphyserX/zapette/issues/new) avec `[Sécurité]` dans le titre. Les issues sont
publiques : dites quelle partie est touchée et ce qu'on risque, sans mot de passe, sans donnée personnelle et sans mode
d'emploi pour exploiter la faille. Les détails se règlent ensuite dans l'échange.

## Ce que fait l'appli

- Les mots de passe se tapent dans les pages officielles des chaînes. L'appli ne les lit pas et ne les enregistre pas.
- Les sessions restent sur l'appareil. Elles sont exclues de la sauvegarde Google et du transfert vers un autre téléphone.
- Tout passe par HTTPS. Aucun traceur, aucune statistique, aucun serveur du projet.
- L'appli contacte : les sites des chaînes, `xmltvfr.fr` et les serveurs d'images qu'il indique pour le guide, GitHub
  pour les mises à jour et la liste des chaînes.
- Une mise à jour est téléchargée depuis GitHub seulement, comparée à l'empreinte SHA-256 donnée par GitHub, puis
  refusée par Android si elle n'est pas signée avec la clé du projet.

## Vérifier un APK

Empreinte SHA-256 du certificat de signature :

```
6a113407f44f6c1d00064abbb80dda48b5a0238c7b7368518e05cefb221fccd0
```

```sh
apksigner verify --print-certs zapette-X.Y.Z.apk
```
