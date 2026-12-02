# Wenn 🌸

Application de suivi de cycle menstruel, pensée pour être utilisée **à deux** : les
données (règles, douleurs, symptômes, humeur, notes) sont synchronisées en temps réel
entre le téléphone de la titulaire du cycle et celui de son/sa partenaire.

- **Frontend** : React + TypeScript (Vite)
- **App native** : Capacitor (Android + iOS), avec notifications locales fiables
  même app fermée (`@capacitor/local-notifications`), widgets d'écran d'accueil
  Android, et mise à jour installable directement depuis l'app
- **Backend** : Cloudflare Worker + D1 (dossier [`worker/`](./worker)), push FCM
  data-only pour la synchro temps réel, appairage par code (pas de compte)
- **Design** : Material Design 3, thématisation dynamique "Material You" (suit le
  fond d'écran sur Android, ou une image choisie sur iOS/web)

## Sommaire

- [Fonctionnalités](#fonctionnalités)
- [Modèle de comptes](#modèle-de-comptes)
- [Mise en route (développement local)](#mise-en-route-développement-local)
- [Backend (Worker + D1)](#backend-worker--d1)
- [Lien avec Orbit — API `/orbit/*`](#lien-avec-orbit--api-orbit)
- [Application native (Capacitor)](#application-native-capacitor)
- [Widgets d'écran d'accueil (Android)](#widgets-décran-daccueil-android)
- [CI/CD — GitHub Actions](#cicd--github-actions)
- [Signature Android — génération du keystore](#signature-android--génération-du-keystore)
- [Secrets GitHub à configurer](#secrets-github-à-configurer)
- [Sécurité & vie privée](#sécurité--vie-privée)

## Fonctionnalités

- Enregistrement des règles (intensité du flux : spotting / léger / moyen /
  abondant)
- Suivi des douleurs (3 niveaux léger/moyen/abondant), des symptômes (crampes,
  fatigue, maux de tête, ballonnements, seins sensibles, acné, dos douloureux,
  nausées, sécrétions, rapport sexuel, autre douleur) et de l'humeur (emoji) —
  symptôme et humeur acceptent aussi un texte libre en plus des options
  proposées (ex. une douleur ou une humeur spécifique)
- Notes libres par jour, et « mots doux »/rappels laissés par le/la partenaire
- Calendrier visuel mensuel : règles (couleur plus marquée selon la quantité de
  sang), prédiction (projetée sur plusieurs cycles à venir), fenêtre fertile,
  ovulation, et un résumé en emoji de ce qui a été renseigné chaque jour
  (symptômes, humeur, entrées libres)
- Prédiction du prochain cycle et de la fenêtre d'ovulation à partir de
  l'historique (robuste aux spotting et aux cycles inhabituellement longs/courts)
- Tendances : graphiques en courbes de la régularité du cycle, du flux, des
  douleurs, et un comparatif des deux
- Notifications natives avant le début des règles prévues, qui se recalent
  automatiquement si la date prévue change
- Deux widgets d'écran d'accueil Android au choix (voir plus bas), qui se
  rafraîchissent seuls même sans ouvrir l'app
- Mode **Solo** (aucun compte, données 100 % locales) ou **Duo** (espace partagé appairé par code,
  synchronisé en temps réel, utilisable hors connexion), au choix au premier
  lancement et modifiable depuis Réglages
- Réglage « Taille de l'affichage » (Petite à Très grande), propre à chaque
  téléphone — utile quand la densité d'écran diffère entre les deux appareils
- Thème clair / sombre / système, en plus de la thématisation Material You ;
  barre d'état masquée dans l'app
- Sauvegarde : export/import JSON de l'historique (mots doux compris, entrées
  invalides ignorées sans effacer le reste), et mirroir local silencieux en
  mode duo (filet de sécurité en cas de perte du téléphone)
- Vérification, téléchargement et installation des mises à jour directement
  depuis Réglages (pas de passage par le navigateur)
- Accessibilité : calendrier entièrement annoncé par un lecteur d'écran, zoom
  navigateur autorisé
- Un rapport de la dernière fermeture brutale de l'app s'affiche dans Réglages
  pour aider à diagnostiquer un bug

> La V1 ne couvre volontairement pas les fonctionnalités liées à la fertilité au-delà
> de l'estimation indicative de la fenêtre fertile affichée dans le calendrier.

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

## Mise en route (développement local)

```bash
npm install
npm run dev   # vise le Worker de prod (VITE_API_URL pour un autre, voir .env.example)
```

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

## Application native (Capacitor)

```bash
npm run build
npx cap sync

# Android (nécessite Android Studio / SDK)
npx cap open android

# iOS (nécessite macOS + Xcode)
npx cap open ios
```

Les notifications locales (`@capacitor/local-notifications`) sont programmées via
le système d'alarme natif (AlarmManager sur Android, `UNUserNotificationCenter`
sur iOS) : elles se déclenchent même si l'application est fermée, et se
recalent automatiquement si la date prévue des règles change. La permission
est demandée automatiquement lors de l'activation des rappels dans **Réglages**.

Les mises à jour (Réglages → Mises à jour) sont téléchargées via le pont réseau
natif de Capacitor (`CapacitorHttp`, pas `fetch()`) : les assets de release
GitHub ne renvoient pas d'en-têtes CORS, ce qu'une requête `fetch()` classique
dans la WebView refuserait silencieusement. L'APK est ensuite installé via
l'installeur système (`ApkInstallerPlugin`).

Autres particularités natives : la barre d'état (heure, batterie) est masquée
dans l'app ; les polices sont embarquées dans le bundle (pas de dépendance à
Google Fonts au lancement) ; et un rapport de la dernière fermeture brutale
(`CrashLogPlugin`) s'affiche dans Réglages pour faciliter le diagnostic.

## Widgets d'écran d'accueil (Android)

Deux widgets sont disponibles au choix dans le sélecteur de widgets Android
(appui long sur l'écran d'accueil > Widgets > Wenn) :

- **Jours restants** : le nombre de jours avant les prochaines règles, en texte.
- **Orbite** : reprend le motif de l'icône de l'app (anneau + point). Le point
  avance dans l'anneau au fil du cycle, comme une aiguille d'horloge lente (un
  widget ne peut pas animer en continu, il se rafraîchit à chaque changement de
  donnée), avec le nombre de jours restants affiché au centre.

Les deux se mettent à jour automatiquement à chaque changement de données (Solo
comme Duo), et recalculent eux-mêmes jours restants et progression à partir de
la date du jour à chaque rafraîchissement périodique (~1h), même si l'app n'est
pas rouverte pendant plusieurs jours.

## CI/CD — GitHub Actions

Le workflow [`.github/workflows/build-android.yml`](./.github/workflows/build-android.yml)
se déclenche à chaque push sur `main` et à chaque tag `v*` (ex. `v1.0.0`), ou
manuellement (`workflow_dispatch`). Un seul run à la fois par branche, jamais
annulé en cours de route. Il :

1. installe les dépendances (`npm ci`, Node 22) et s'arrête avec un message
   clair si l'un des quatre secrets de signature manque ;
2. détermine la version à publier (rien n'est encore créé ni poussé) ;
3. lance `npm run check` (types + tests de la logique pure) ;
4. décode `google-services.json` (secret `GOOGLE_SERVICES_JSON`, facultatif :
   sans lui, pas de push FCM), build le frontend React (`npm run build`) puis
   synchronise Capacitor ;
5. décode le secret `ANDROID_KEYSTORE_BASE64`, build l'APK Android **release,
   signé** (`./gradlew assembleRelease`), supprime le keystore du runner et
   vérifie que l'APK est bien signé ;
6. publie l'APK comme **artifact téléchargeable** (30 jours) sur chaque run ;
7. sur `main` (ou un tag `v*`) seulement : publie la **GitHub Release** avec le
   fichier `.apk` attaché (le tag est créé à ce moment-là, sur le commit
   construit), puis, sur `main`, archive le changelog (voir ci-dessous).

L'APK étant toujours signé avec la **même clé**, il peut être installé par-dessus
une version précédente sans désinstallation, sur les deux téléphones.

**Versioning, changelog & mise à jour in-app.** Chaque push sur `main` publie
le tag `v*` suivant (patch +1 depuis le dernier tag existant), seulement une
fois l'APK signé construit : un build raté ne laisse ni tag ni release.
L'APK porte `versionName` = `X.Y.Z` et `versionCode` = X × 1 000 000 + Y × 1 000
+ Z (toujours croissant : ne jamais revenir à un code plus petit, Android
refuserait d'installer la mise à jour). Les notes de la Release GitHub sont
extraites de la section `## Non publié` de [`CHANGELOG.md`](./CHANGELOG.md)
(« Corrections et améliorations internes. » si elle est vide) : ajoute une puce
sous cette section à chaque changement visible pour l'utilisatrice avant de
pousser sur `main`. Après la Release, le workflow range ces puces sous
`## vX.Y.Z — DATE` et repousse sur `main` (un `git pull` peut donc être
nécessaire avant un nouveau push) ; une puce ajoutée entre-temps reste sous
`## Non publié` pour la version suivante (voir `scripts/release-changelog.mjs`). Le bouton **Réglages → Mises à jour** compare la version installée à la
dernière Release publiée, affiche ces notes, et propose le téléchargement si
elle diffère. Pour un vrai bump majeur/mineur (ex. `v2.0.0`), pousse le tag
le fichier [`VERSION`](./VERSION) (ex. `1.1.0`) : s'il annonce une version plus
récente que le dernier tag, le prochain push sur `main` la publie, puis les
auto-tags repartent d'elle. Pousser le tag soi-même marche aussi :

```bash
git tag vX.Y.Z
git push origin vX.Y.Z
```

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

Dans **Settings > Secrets and variables > Actions** du dépôt, crée les secrets
suivants (noms exacts, sensibles à la casse) :

| Secret                     | Description                                                      |
| --------------------------- | ------------------------------------------------------------------ |
| `ANDROID_KEYSTORE_BASE64`   | Contenu base64 du fichier `wenn-release.keystore` généré ci-dessus |
| `ANDROID_KEYSTORE_PASSWORD` | Mot de passe du keystore (`-storepass` lors de la génération)      |
| `ANDROID_KEY_ALIAS`         | Alias de la clé (`wenn-key` dans l'exemple ci-dessus)               |
| `ANDROID_KEY_PASSWORD`      | Mot de passe de la clé (`-keypass`, peut être identique au précédent) |

Facultatifs mais nécessaires pour le temps réel et le Worker :

| Secret | Description |
| --- | --- |
| `GOOGLE_SERVICES_JSON` | `google-services.json` de l'app Android `io.karelisio.wenn` (projet Firebase `wenn-a4925`), encodé en base64 |
| `CLOUDFLARE_API_TOKEN` | Jeton Cloudflare (Workers + D1 en écriture) pour `worker-deploy.yml` |
| `CLOUDFLARE_ACCOUNT_ID` | Facultatif si le jeton n'accède qu'à un compte |
| `FCM_SERVICE_ACCOUNT` | JSON du compte de service Firebase du projet `wenn-a4925`, recopié en secret du Worker |

Une fois les quatre secrets de signature renseignés, chaque run produit un APK signé
téléchargeable depuis l'onglet **Actions > Build Android APK > Artifacts**, et
chaque push sur `main` (ou tag `v*`) publie en plus une **Release** GitHub avec
l'APK attaché.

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
