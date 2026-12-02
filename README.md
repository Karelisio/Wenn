# Wenn 🌸

Application Android de suivi de cycle menstruel, pensée pour être utilisée **à
deux** : les données (règles, douleurs, symptômes, humeur, notes) sont
synchronisées entre le téléphone de la titulaire du cycle et celui de son/sa
partenaire. Un mode **Solo** garde tout sur le téléphone.

- **Appli (v2)** : Kotlin + Jetpack Compose, Material 3 Expressive (couleurs
  dynamiques du fond d'écran), Room, DataStore, OkHttp, WorkManager, FCM, widgets
  Glance. Projet Gradle à la racine (module `app/`), versions dans
  [`gradle/libs.versions.toml`](./gradle/libs.versions.toml).
- **Backend** : Cloudflare Worker + D1 (dossier [`worker/`](./worker)), push FCM
  data-only pour la synchro temps réel, appairage par code (pas de compte).

> La v1 (React + Capacitor) a été remplacée par cette réécriture native : voir
> [Passage de la v1 à la v2](#passage-de-la-v1-à-la-v2).

## Sommaire

- [Fonctionnalités](#fonctionnalités)
- [Modèle de comptes](#modèle-de-comptes)
- [Build local](#build-local)
- [Backend (Worker + D1)](#backend-worker--d1)
- [Lien avec Orbit — API `/orbit/*`](#lien-avec-orbit--api-orbit)
- [CI/CD et release](#cicd-et-release)
- [Signature Android — génération du keystore](#signature-android--génération-du-keystore)
- [Secrets GitHub à configurer](#secrets-github-à-configurer)
- [Passage de la v1 à la v2](#passage-de-la-v1-à-la-v2)
- [Sécurité & vie privée](#sécurité--vie-privée)

## Fonctionnalités

- Saisie du jour dans une feuille (`ModalBottomSheet`) : flux (spotting / léger
  / moyen / abondant), douleurs (3 niveaux), symptômes et humeur (options fixes
  ou texte libre), note libre ; « mots doux » laissés par le/la partenaire.
- Calendrier mensuel : règles (teinte selon la quantité), prédiction projetée
  sur plusieurs cycles, fenêtre fertile, ovulation, résumé emoji de chaque jour,
  en-tête « orbite » (jour du cycle, phase, jours restants).
- Prédiction du prochain cycle et de l'ovulation à partir de l'historique
  (robuste aux spotting et aux cycles atypiques), identique à celle du Worker.
- Tendances : courbes de régularité du cycle, du flux et des douleurs.
- Rappel avant les prochaines règles (AlarmManager, reprogrammé au démarrage du
  téléphone et quand la prédiction change).
- Deux widgets d'écran d'accueil (Glance) : **Jours restants** et **Orbite**
  (anneau + point qui avance au fil du cycle), recalculés à partir de la date
  du jour à chaque rafraîchissement, même sans rouvrir l'appli.
- Mode **Solo** (100 % local) ou **Duo** (espace partagé appairé par code,
  synchronisé, utilisable hors connexion), au choix à l'accueil.
- Réglages : thème clair / sombre / système, taille de l'affichage (par
  téléphone), sauvegarde JSON (export / restauration, fichiers v1 acceptés),
  couple lié, lien Orbit, mise à jour in-app (Release GitHub téléchargée puis
  installée via `PackageInstaller`), rapport du dernier plantage.
- Animations « signature », onboarding et splash animé (réduits si les
  animations sont désactivées dans Android).

## Modèle de comptes

Pas de compte ni d'e-mail : chaque téléphone est **appairé** à un espace Duo et
s'authentifie auprès du Worker avec un jeton aléatoire (seule son empreinte
SHA-256 est stockée côté serveur).

- **Titulaire** (`owner`) : crée l'espace sur son téléphone, peut tout lire et
  tout modifier (règles, douleurs, symptômes, humeur, notes), renommer
  l'espace et le lier à Orbit.
- **Partenaire** (`partner`) : accès en **lecture seule** aux données de cycle, et
  peut ajouter des « mots doux » visibles par la titulaire, sans jamais pouvoir
  modifier les données de cycle (vérifié par le Worker, pas seulement l'UI).

La liaison se fait par un **code à 6 chiffres** (valable 10 minutes, une seule
fois) généré dans Réglages → Couple lié : « Lier mon/ma partenaire » (titulaire)
ou « Ajouter un autre de mes appareils » (chacun·e). Quitter l'espace côté
titulaire efface définitivement l'historique Wenn (après confirmation
explicite) ; délier l'appareil ou quitter l'espace efface aussi la copie locale.

## Build local

Prérequis : **JDK 21** et le **SDK Android** (plateforme 37 ; `local.properties`
avec `sdk.dir=…`, ou `ANDROID_HOME`). Tout passe par le wrapper Gradle :

```bash
./gradlew assembleDebug                 # APK de debug : app/build/outputs/apk/debug/
./gradlew lint testDebugUnitTest        # lint + tests JVM (domaine, sync, sauvegarde…)
node --test scripts/*.test.mjs          # tests du script de changelog de la CI
```

Sans `app/google-services.json` (gitignoré), l'appli se construit sans push FCM.
Un APK release signé se construit avec `./gradlew assembleRelease` et les
variables `ANDROID_KEYSTORE_PATH`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (c'est ce que fait la CI).

Worker : `cd worker && npm ci && npx tsc --noEmit && npm test` (local :
`npx wrangler d1 migrations apply wenn-db --local` puis `npx wrangler dev`).

## Backend (Worker + D1)

Le dossier [`worker/`](./worker) contient l'API (`wenn-api`, base D1 `wenn-db`),
déployée par [`.github/workflows/worker-deploy.yml`](./.github/workflows/worker-deploy.yml)
à chaque push sur `main` touchant `worker/` (migrations D1 puis `wrangler deploy`).

- Schéma : [`worker/migrations/`](./worker/migrations) (une migration par fichier,
  appliquée par la CI, jamais modifiée après coup).
- Sync last-write-wins : chaque ligne porte `updated_at` (heure de la saisie,
  bornée à l'heure serveur), `deleted_at` (suppression douce) et `rev` (curseur
  de pull). L'app garde une copie locale et une file des écritures hors ligne,
  envoyées par lots à `POST /sync`.
- Temps réel : après chaque écriture, le Worker envoie un message FCM data-only
  `{type:"sync"}` aux autres appareils de l'espace (aucune donnée dedans).
- Données de santé : chaque requête est authentifiée par jeton, CORS limité aux
  origines de l'app, aucune donnée de cycle dans les logs.

> L'ancien projet Supabase reste en place pour Orbit (ses tables `orbit_*` y
> vivent toujours) ; [`supabase/schema.sql`](./supabase/schema.sql) n'est plus
> utilisé par Wenn.

## Lien avec Orbit — API `/orbit/*`

Réglages → **Lier à Orbit** (titulaire) génère un jeton `orb_…` en **lecture
seule**, limité au résumé du cycle. « Nouveau jeton » révoque l'ancien,
« Délier » le supprime.

| Méthode | Route | Corps | Réponse |
| --- | --- | --- | --- |
| `GET` | `/orbit/summary` | — | résumé ci-dessous |
| `POST` | `/orbit/register` | `{"fcm_token": "…"}` | `{"ok": true}` |
| `DELETE` | `/orbit/register` | `{"fcm_token": "…"}` | `{"ok": true}` |

En-tête `Authorization: Bearer orb_…` sur chaque appel (401 : jeton inconnu ou
révoqué → redemander un jeton). Exemple de résumé :

```json
{
  "today": "2026-12-02",
  "phase": "folliculaire",
  "cycle_day": 5,
  "next_period_start": "2026-12-26",
  "days_until_next_period": 24,
  "last_period_start": "2026-11-28",
  "average_cycle_length": 28,
  "average_period_length": 5,
  "ovulation_date": "2026-12-12",
  "fertile_window_start": "2026-12-07",
  "fertile_window_end": "2026-12-13",
  "updated_at": "2026-12-01T10:01:00.000Z"
}
```

`phase` ∈ `menstruation`, `folliculaire`, `ovulation` (fenêtre fertile),
`luteale`, `retard` (règles prévues dépassées), ou `null` sans données (de même
que les dates). `today` est la date du jour dans le fuseau de la titulaire. À
chaque modification du cycle, le Worker envoie un FCM data-only
`{"type":"cycle"}` aux jetons enregistrés : Orbit relit alors `/orbit/summary`.

## CI/CD et release

[`.github/workflows/build-android.yml`](./.github/workflows/build-android.yml)
tourne à chaque push sur `main` et à la demande (`workflow_dispatch`, sur
n'importe quelle branche). Un seul run à la fois par branche, jamais annulé. Il :

1. teste le script de changelog (`node --test`) ;
2. s'arrête net si l'un des quatre secrets de signature manque ;
3. lit la version dans [`VERSION`](./VERSION) : `versionName` = `X.Y.Z`,
   `versionCode` = X × 1 000 000 + Y × 1 000 + Z (toujours croissant : Android
   refuse une MAJ dont le code baisse) ;
4. décode le keystore et `google-services.json`, lance
   `./gradlew testDebugUnitTest lint assembleRelease`, vérifie que l'APK est
   signé et porte la bonne version, et le publie en **artifact** (30 jours) ;
5. **publie** seulement sur `main` et si le tag `vX.Y.Z` n'existe pas encore :
   Release GitHub avec l'APK (tag créé sur le commit construit), puis archivage
   du changelog sur `main`.

**Pour publier une version** : monter `VERSION` (ex. `2.0.1`) et ajouter une
puce par changement visible sous `## Non publié` dans
[`CHANGELOG.md`](./CHANGELOG.md). Ces puces forment les notes de la Release
(affichées dans Réglages → Mises à jour ; « Corrections et améliorations
internes. » si la section est vide). Après la Release, la CI les range sous
`## vX.Y.Z — DATE` et pousse ce commit sur `main` (voir
[`scripts/release-changelog.mjs`](./scripts/release-changelog.mjs)) : fusionner
`origin/main` avant de pousser à nouveau. Sans changement de `VERSION`, un push
sur `main` ne fait qu'un build.

L'APK est toujours signé avec la **même clé** que la v1 : il s'installe
par-dessus sans désinstallation.

## Signature Android — génération du keystore

À faire **une seule fois**, en local (garde précieusement le fichier généré et
son mot de passe : ils ne doivent **jamais** être perdus, sous peine de ne plus
pouvoir publier de mise à jour sur le même `applicationId`) :

```bash
keytool -genkeypair -v \
  -keystore wenn-release.keystore \
  -alias wenn-key \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype PKCS12
```

`keytool` te demandera un mot de passe de keystore, un mot de passe de clé
(peut être identique) et quelques informations (nom, organisation...).

Encode ensuite le fichier en base64, pour le stocker en secret GitHub :

```bash
base64 -w0 wenn-release.keystore > wenn-release.keystore.base64
# macOS : base64 -i wenn-release.keystore -o wenn-release.keystore.base64
```

Copie le **contenu** de `wenn-release.keystore.base64` dans le secret
`ANDROID_KEYSTORE_BASE64` (voir ci-dessous). Ne commite **jamais** le fichier
`.keystore` ni sa version base64 dans le dépôt (ils sont exclus par `.gitignore`).

## Secrets GitHub à configurer

Dans **Settings > Secrets and variables > Actions** :

| Secret | Description |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Contenu base64 du fichier `wenn-release.keystore` |
| `ANDROID_KEYSTORE_PASSWORD` | Mot de passe du keystore |
| `ANDROID_KEY_ALIAS` | Alias de la clé (`wenn-key` dans l'exemple ci-dessus) |
| `ANDROID_KEY_PASSWORD` | Mot de passe de la clé |
| `GOOGLE_SERVICES_JSON` | `google-services.json` de l'app `io.karelisio.wenn` (projet Firebase `wenn-a4925`), en base64 — facultatif, mais sans lui pas de push |
| `CLOUDFLARE_API_TOKEN` | Jeton Cloudflare (Workers + D1 en écriture) pour `worker-deploy.yml` |
| `CLOUDFLARE_ACCOUNT_ID` | Facultatif si le jeton n'accède qu'à un compte |
| `FCM_SERVICE_ACCOUNT` | JSON du compte de service Firebase du projet `wenn-a4925`, recopié en secret du Worker |

## Passage de la v1 à la v2

La v2 s'installe par-dessus la v1 (même `applicationId`, même clé, widgets posés
conservés), mais ne relit pas les données de la WebView de la v1. Simplifications
assumées :

- **Solo** : les données de la v1 ne sont pas migrées automatiquement. Avant la
  MAJ, exporter en JSON depuis la v1 (Réglages → Sauvegarde) ; après, dans la v2 :
  Réglages → Sauvegarde → « Restaurer une sauvegarde ».
- **Duo** : l'historique est sur le serveur, mais chaque téléphone doit être
  **réappairé** avec un code de récupération (ci-dessous). La file hors ligne de
  la v1 n'est pas reprise : synchroniser (ouvrir la v1 avec du réseau) avant la MAJ.
- Le rappel de règles activé et le dernier plantage enregistré par la v1 ne sont
  pas repris : réactiver le rappel dans Réglages.
- Pas de transition animée partagée cellule → feuille : la saisie du jour
  s'ouvre dans une `ModalBottomSheet`.

### Codes de récupération (Duo)

Un code par membre, inséré à la main dans la table `pairing_codes` de la D1
`wenn-db`. Les codes y sont stockés **en clair** (6 chiffres, clé primaire,
usage unique : supprimés par `POST /pair/join`) ; seuls les jetons d'appareil
sont hachés. `expires_at` est en **millisecondes** epoch, sans plafond côté
Worker : on choisit la durée (7 jours ci-dessous ; les essais ratés restent
limités à 10 par IP et par 10 minutes). Un code dont `member_id` est renseigné
rattache le nouvel appareil à ce membre, avec son rôle (titulaire ou partenaire).

1. Lister les membres :

   ```bash
   cd worker
   npx wrangler d1 execute wenn-db --remote --command \
     "SELECT m.household_id, m.id AS member_id, m.role, h.name FROM members m JOIN households h ON h.id = m.household_id"
   ```

2. Insérer un code par membre (choisir deux codes à 6 chiffres différents) :

   ```bash
   npx wrangler d1 execute wenn-db --remote --command \
     "INSERT INTO pairing_codes (code, household_id, member_id, expires_at) VALUES
      ('<CODE_TITULAIRE>', '<household_id>', '<member_id owner>', (CAST(strftime('%s','now') AS INTEGER) + 7*86400) * 1000),
      ('<CODE_PARTENAIRE>', '<household_id>', '<member_id partner>', (CAST(strftime('%s','now') AS INTEGER) + 7*86400) * 1000)"
   ```

3. Sur chaque téléphone, après la MAJ : accueil → **Duo** → **« J'ai un code »**
   → saisir son code. Surtout pas « Je suis la titulaire du cycle », qui créerait
   un nouvel espace vide.
4. Vérifier que les codes ont été consommés
   (`SELECT code FROM pairing_codes WHERE member_id IS NOT NULL`). Les anciennes
   lignes `devices` de la v1 deviennent inutiles (leur jeton FCM est réattribué
   au nouvel appareil par `PUT /device/fcm`) ; on peut les supprimer en filtrant
   sur `created_at` antérieur à la MAJ.

## Sécurité & vie privée

- Chaque requête au Worker est authentifiée par un jeton d'appareil (256 bits
  aléatoires, seule l'empreinte SHA-256 est stockée) ; le Worker applique
  lui-même les droits (la partenaire ne peut jamais écrire le cycle, chacun ne
  voit que son espace). Les codes d'appairage expirent en 10 minutes et les
  essais ratés sont limités par IP.
- Le jeton Orbit est séparé, en lecture seule et limité au résumé du cycle.
- CORS limité aux origines de l'app ; aucune donnée de cycle dans les logs ;
  les messages FCM ne contiennent aucune donnée (`{type:"sync"}` / `{type:"cycle"}`).
- Aucune donnée n'est accessible à un tiers : pas d'accès sans jeton, pas de
  partage par défaut.
- Le keystore de signature et les secrets (Cloudflare, Firebase) ne transitent jamais en
  clair dans le dépôt : ils sont fournis uniquement via les secrets GitHub
  Actions (CI).
