# Vesper Home – fork de Pilou

Fork du launcher Android TV **Vesper Home 1.7.2** (licence MIT) : `origin` = LePilou/vesper-home,
`upstream` = KC900/vesper-home. Java pur, sans Gradle ; sources dans `launcher/src/com/vesper/home/`.

## But du fork

Remplacer l'intégration Nuvio/Stremio par **Wholphin** (client Jellyfin Android TV,
paquet `com.github.damontecres.wholphin`, v1.1.2 sur la TV) comme lecteur et source de
« Continuer à regarder », puis ajouter **Seerr** (demandes de films/séries). Les fiches
films/séries restent alimentées par TMDB.

## La TV

- Google TV, Android 14, 1,7 Go de RAM.
- ADB sans fil : `192.168.1.26`, port variable (il change à chaque activation du débogage sans fil).
- adb : `/opt/android/sdk/platform-tools/adb`. L'appairage est fait par Pilou.

## Build

Depuis la racine du dépôt :

```sh
JAVA_HOME=/opt/android/jdk-21 ANDROID_HOME=/opt/android/sdk BUILD_TOOLS=37.0.0 ./launcher/build.sh
```

- APK signé : `launcher/build/VesperHome.apk` (hors Git).
- Build + tests de non-régression : même commande avec `./launcher/check.sh`.
- La commande `zip` n'est pas nécessaire : `launcher/zip_add.py` (python3 zipfile) ajoute `classes.dex`.
- Pas de plateforme android-30 ici : le build prend la plus récente (android-37.0).
- Version : `android:versionName` du manifeste, au format `1.7.2-pilou.N` → versionCode 107020 + N.

## Signature

- Clé propre à Pilou : `keystore/pilou-release.jks`, mot de passe dans `keystore/signing.properties`.
- `keystore/` est **hors Git** (.gitignore), droits 700/600. **À sauvegarder** ailleurs (gestionnaire
  de mots de passe ou support chiffré) : sans elle, impossible d'installer une mise à jour par-dessus.
- `launcher/sign.sh` l'utilise par défaut. Ne jamais afficher le mot de passe.
- `launcher/kit.keystore` (clé publique d'upstream) n'est pas utilisé.

## Règles

- Respecter `/opt/projet/CLAUDE.md`.
- Aucun secret dans le dépôt : adresses et clés Jellyfin, Seerr, TMDB sont saisies sur la TV.
- Installer sur la TV (adb) **seulement à la demande de Pilou**.
- Pousser sur GitHub **seulement à la demande de Pilou**.
- Garder la possibilité de fusionner upstream : modifications locales et ciblées, pas de refonte ;
  marquer les changements par un commentaire « fork Pilou ».
- Le programme de mise à jour intégré est désactivé (`Updater.ENABLED = false`) : il proposerait
  les versions officielles, signées avec une autre clé.
- Toute chaîne ajoutée doit l'être dans toutes les langues (`launcher/strings_check.py` bloque le build).
- Ne jamais committer `keystore/`, les APK ni `launcher/build/`.

## Plan

0. Préparer le fork : build sans `zip`, clé de signature, updater désactivé, version `-pilou`. *(fait)*
1. Wholphin comme lecteur : correction des dates Watch Next de Wholphin (secondes), lancement par
   recherche Wholphin, retrait de Nuvio/Stremio des lecteurs proposés. *(fait)*
2. Client Jellyfin : connexion au serveur (saisie sur la TV), correspondance TMDB → itemId, lecture
   directe dans Wholphin (action `PLAYBACK` + `itemId`/`position`). *(fait, validé sur la TV)*
3. « Continuer à regarder » et rangées depuis Jellyfin : « Épisodes suivants » et « Récemment ajoutés »
   comme faces de la rangée Ma liste (l'accueil n'a pas la hauteur pour deux rangées de plus).
   *(fait, validé sur la TV)*
4. Seerr : demander un film ou une série depuis la fiche (badge de statut, choix des saisons puis du serveur
   Sonarr/Radarr ; seul `serverId` est envoyé, Seerr prend les profils/dossiers de ce serveur, anime compris).
   *(fait, validé sur la TV)*
5. Ménage : retrait de Nuvio, Stremio, Addons, du guide TV et des traductions devenues inutiles.
   Gardés : le modèle `Nuvio.Item` (classe `Nuvio` = lecteur Watch Next, nom historique), le catalogue public de
   secours de `Streaming` (si TMDB manque). *(fait, 1.7.2-pilou.8, à valider sur la TV)*
