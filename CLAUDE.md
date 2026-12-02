# Wenn — mémo pour Claude

Appli Android de suivi de cycle pour une seule utilisatrice réelle (la copine de
l'utilisateur), en mode **Duo** avec son partenaire (ou **Solo**, tout en local).
Utilisateur non technique qui relaie des retours/captures. **Toujours répondre
en français, court et direct.** Pas de sur-ingénierie : deux utilisatrices.

## Stack
Kotlin + Jetpack Compose, Material 3 Expressive (couleurs dynamiques), Room,
DataStore, OkHttp, WorkManager, FCM (data-only), Glance (widgets). Versions dans
`gradle/libs.versions.toml` ; BOM Compose épinglée à 2026.09.00 (les suivantes
exigent android-37.2), material3 forcé hors BOM. Projet Gradle à la racine (`app/`).

## Carte `app/src/main/java/io/karelisio/wenn/`
- racine : `WennApp` (init), `AppContainer` (dépendances), `MainActivity`,
  `WidgetReceivers` (mêmes noms de classes que la v1 : widgets posés conservés)
- `domain/` : modèles, constantes, prédiction (`CyclePredictions`), phases,
  stats de Tendances, format de sauvegarde JSON v1/v2 — logique pure, testée
- `data/` : Room (`WennDatabase`), `SoloRepository`/`DuoRepository` derrière
  `CycleRepository`, `DuoStore` (copie serveur + file + curseur), `TokenStore`
  (jeton chiffré Keystore), `SettingsStore` ; `remote/` client du Worker
- `sync/` : `SyncEngine` + `SyncLogic` (pure, testée), `SyncWorker`, FCM
- `widget/` : deux widgets Glance (jours restants, Orbite), état recalculé
- `reminder/` : rappel de règles (AlarmManager, reprogrammé au démarrage)
- `update/` : MAJ in-app (Release GitHub → PackageInstaller) ; `crash/` : dernier plantage
- `ui/` : calendar (grille, feuille du jour), trends, settings, onboarding,
  screens (mode, appairage), nav, components, permissions, theme

## Backend (inchangé)
Cloudflare Worker `wenn-api` + D1 `wenn-db` dans `worker/` (contrat d'API à ne
pas casser, voir README ; Orbit en dépend). L'ancien projet Supabase sert encore
à Orbit : ne jamais toucher ses tables. Migrations D1 : toujours un **nouveau**
fichier `worker/migrations/000N_*.sql`, jamais modifier un fichier appliqué.

## Règles clés
- Jamais de donnée de cycle dans les logs (appli comme Worker).
- Partenaire en lecture seule (+ mots doux) : vérifié par le Worker, pas que l'UI.
- Sync Duo : copie serveur + file d'écritures, `POST /sync` par lots de 200,
  last-write-wins sur `updated_at` ; 401 = appareil délié → tout purger.
- Widgets : recalculés depuis la date du jour à chaque rendu, enveloppés de try/catch.
- `versionCode` = maj×1e6 + min×1e3 + patch, jamais `run_number`.
- Room : toute évolution du schéma = monter la version + écrire une migration.

## Release et Git
- Publication seulement sur `main` et si le tag `v$(cat VERSION)` n'existe pas :
  pour publier, monter `VERSION`. Notes = section `## Non publié` de
  `CHANGELOG.md` (ajouter une puce par changement visible), archivées ensuite par
  la CI sur `main` → conflit possible : `git fetch && git merge origin/main`
  avant de pousser (garder les puces locales sous `## Non publié`).
- Branche de travail propre à chaque session (`git branch --show-current`).
  Lancer `build-android.yml` (workflow_dispatch) sur la branche, attendre le vert
  avant tout push sur `main`. Jamais pousser sur `main` sans l'accord de l'utilisateur.
- Commandes : `./gradlew assembleDebug lint testDebugUnitTest` ;
  `node --test scripts/*.test.mjs` ; dans `worker/` : `npx tsc --noEmit && npm test`.
- Commits sans mention de modèle (attribution en fin de message seulement).
