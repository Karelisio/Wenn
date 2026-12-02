# Wenn — mémo pour Claude

App de suivi de cycle menstruel pour une seule utilisatrice réelle (la copine de
l'utilisateur), en mode **Duo** avec son partenaire. Utilisateur non technique :
il relaie des retours/screenshots de sa copine, teste peu lui-même. **Toujours
répondre en français, court et direct.**

## Stack

- React + TypeScript + Vite, `HashRouter` (nécessaire pour Capacitor : pas de
  serveur pour gérer les routes côté fichier `file://`).
- Capacitor 7 (Android + iOS). Android est la plateforme réellement utilisée et
  testée par les utilisatrices ; iOS compile mais n'est quasiment jamais vérifié.
- Backend : Cloudflare Worker `wenn-api` + D1 `wenn-db` (dossier `worker/`,
  calqué sur celui de Mago), push FCM data-only, appairage par code (pas de
  compte). L'ancien projet Supabase n'est plus utilisé par Wenn mais **reste en
  place pour Orbit** (tables `orbit_*`) : ne jamais le supprimer ni toucher à
  ses tables.
- Material Design 3 / Material You (thème dynamique à partir du fond d'écran
  Android, ou d'une image choisie sur iOS/web).
- `recharts` pour les graphiques de Tendances.
- CI/CD : GitHub Actions build + signe l'APK, auto-tag et release à chaque push
  sur `main` ; `worker-deploy.yml` déploie le Worker (migrations D1 + wrangler)
  quand `worker/` change.

## Repo map

```
src/
  context/       CoupleContext (mode Duo : sync avec le Worker), SoloContext (mode
                 Solo, localStorage), CycleDataContext (façade commune aux deux),
                 AuthContext (appareil appairé : jeton + rôle), ModeContext,
                 ThemeModeContext (clair/sombre/système), UiScaleContext (taille
                 d'affichage, réglage par appareil comme ThemeModeContext)
  pages/         Calendar, Trends, Settings, Login (appairage par code), ModeSelect
  components/    DaySheet (saisie du jour), BottomNav, WidgetSync (pousse les
                 données vers les widgets Android), OrbitMark (logo)
  lib/           cyclePredictions (prédiction cycle/ovulation), backup + backupFormat
                 (export/import JSON, validation des entrées), appUpdate (mise à
                 jour in-app), widgetSync, materialYou, wallpaperColor,
                 notifications, api (client du Worker), push (FCM), offlineQueue (file des
                 écritures hors ligne, mode Duo), localStore, crashLog (dernière
                 fermeture brutale, lu par Réglages)
  types/index.ts Types + constantes partagées (emoji, labels, options de saisie)

android/app/src/main/java/io/karelisio/wenn/
  MainActivity.java        enregistre les plugins Capacitor custom
  WidgetDataPlugin.java    pont JS -> widgets (SharedPreferences + refresh)
  WennWidgetProvider.java  widget "jours restants" (texte)
  WennOrbitWidgetProvider.java  widget "Orbite" (anneau + point, motif de l'icône)
  ApkInstallerPlugin.java  lance l'installeur système pour l'APK téléchargé
  WallpaperColorPlugin.java lit la couleur dominante du fond d'écran (thème)
  CrashLogPlugin.java      enregistre la dernière fermeture brutale (installé en
                           premier dans MainActivity, lu par Réglages)

worker/               API Wenn (Cloudflare Worker) : src/index.ts (routes), sync.ts
                      (validation + LWW, testé), cycle.ts (prédiction pour Orbit,
                      comparée à l'app par le smoke-test), fcm.ts, migrations/ (D1)
supabase/schema.sql   ANCIEN schéma Supabase (plus utilisé par Wenn, gardé pour mémoire ;
                      le projet sert encore à Orbit)
VERSION               version annoncée (bump mineur/majeur, voir CI)
CHANGELOG.md           source des notes de version (voir workflow ci-dessous)
```

## Modèle de données / comptes

- **Solo** : aucun compte, tout en `localStorage` (`SoloContext`).
- **Duo** : un espace (`households`, ex-`couples`) avec une **titulaire**
  (`owner`) et au plus un·e **partenaire** (`partner`). Chaque appareil est
  appairé par un code à 6 chiffres (`POST /pair/code` → `/pair/join`, 10 min,
  usage unique) et reçoit un jeton Bearer (seul le SHA-256 est en base). La
  titulaire lit/écrit tout ; le/la partenaire lit tout et ajoute des mots doux
  (`partner_notes`), jamais le cycle — **vérifié par le Worker**
  (`worker/src/sync.ts`), pas seulement l'UI.
- `CycleDay` (table `cycle_days`, id = `household_id:date`) : `flow`
  (spotting/léger/moyen/abondant), `vaginal_pain` (label affiché "Douleurs", 3
  niveaux léger/moyen/abondant, sans spotting), `symptoms[]` (JSON en base ;
  inclut sécrétions, rapport sexuel, autre douleur), `mood`, `note`. `symptoms`
  et `mood` acceptent aussi du texte libre en plus des options fixes (bouton
  "Ajouter" dans `DaySheet.tsx`) : le discriminant est `(OPTIONS as readonly
  string[]).includes(valeur)` — une valeur absente de la liste fixe est une
  entrée libre, affichée sur le calendrier avec un marqueur générique (📝
  symptôme, 💭 humeur).
- Les ids de la migration Supabase ont été gardés (household = ancien couple,
  membre = ancien compte) : copie locale et file d'attente d'avant la mise à
  jour sont réutilisées telles quelles.
- `POST /leave` : partenaire → se délie ; **titulaire → supprime tout l'espace
  Wenn** (cycle, mots doux, appareils, lien Orbit), après « SUPPRIMER » tapé.
  Les données Orbit (autre backend) ne sont plus touchées.
- **Orbit** : jeton `orb_…` lecture seule (Réglages → Lier à Orbit, titulaire),
  `GET /orbit/summary` (phase, jour du cycle, prochaines règles…),
  `POST`/`DELETE /orbit/register` (jeton FCM d'Orbit) ; chaque écriture du
  cycle envoie un FCM `{type:"cycle"}` aux jetons Orbit. Contrat complet dans
  le README (section « Lien avec Orbit »). Un jeton Orbit est refusé partout
  ailleurs (403).
- Données de santé : jamais de donnée de cycle dans les `console.*` du Worker
  (routes, tables, statuts seulement), CORS limité aux origines de l'app.

## Widgets Android (deux, au choix dans le sélecteur de widgets)

Les deux lisent les mêmes `SharedPreferences` (`WennWidgetPrefs`), écrites par
`WidgetDataPlugin.update()` côté natif, appelé depuis `WidgetSync.tsx` (monté
dans `AppShell`, donc actif en Solo comme en Duo via `CycleDataContext`) à
chaque changement de prédiction :
- `daysRemaining` (int) → widget texte classique.
- `cycleProgress` (float 0–1, position dans le cycle moyen) → widget "Orbite",
  qui dessine un anneau + un point positionné par angle via `Canvas`/`Bitmap`
  (un `RemoteViews` ne peut pas héberger de vue custom ni animer en continu —
  le point avance d'un cran à chaque rafraîchissement, pas en temps réel).

Toute nouvelle donnée à exposer à un widget suit ce chemin : calculer dans
`WidgetSync.tsx` → ajouter un champ à `WidgetDataPlugin.update()` (JS + Java) →
lire depuis `SharedPreferences` dans le(s) `AppWidgetProvider`.

Les deux entiers ci-dessus ne sont plus qu'un repli : le JS pousse aussi
`nextPeriodStart`/`lastPeriodStart`/`averageCycleLength`, et
`WennWidgetProvider.readState()` recalcule jours restants et progression à
partir de la date du jour à chaque rendu (`updatePeriodMillis` = 1 h), avec
exactement les mêmes calculs que le JS — sinon le widget restait figé tant
que l'app n'était pas rouverte. Comme dans Orbit, **chaque mise à jour de
widget est enveloppée `try { … } catch (Throwable ignored)`** (le rendu tourne
dans le processus de l'app), `CrashLogPlugin` (installé en premier dans
`MainActivity`) garde la dernière fermeture brutale pour Réglages, et un
`ErrorBoundary` entoure la racine React.

## Sync et hors ligne (mode Duo)

`lib/api.ts` ne lève jamais : `{ data, error, status }`, status 0 sans réseau.
`CoupleContext` garde une **copie serveur** (`saveDuoCache`, avec le curseur
`rev`) et affiche par-dessus les écritures encore en file (`offlineQueue.ts`) :
toute saisie passe par la file puis `POST /sync` (lots de 200, une sync à la
fois). Une écriture envoyée sort de la file dès que le serveur répond (acceptée,
plus ancienne → `stale`, ou refusée) ; sans réponse elle reste. Last-write-wins
sur `updated_at` = heure de la saisie (bornée à l'heure serveur) ; une écriture
partielle est fusionnée avec la ligne existante, y compris dans un même lot.
Déclencheurs de sync : montage, `online`, retour au premier plan, push FCM
`{type:"sync"}` (Android, seulement si le build embarque `google-services.json`
→ `VITE_FCM_ENABLED=1`, sinon l'enregistrement planterait côté natif). Un 401
= appareil délié ou espace supprimé → tout est effacé du téléphone. La
permission `ACCESS_NETWORK_STATE` est nécessaire pour `navigator.onLine` et
l'événement `online`. `npm run check` (tsc + `scripts/smoke-test.ts`) avant
chaque push ; dans `worker/` : `npx tsc --noEmit && npm test` (test local :
`npx wrangler d1 migrations apply wenn-db --local` puis `npx wrangler dev`).

## Mise à jour in-app — piège CORS déjà résolu, ne pas régresser

`src/lib/appUpdate.ts` télécharge l'APK avec `CapacitorHttp.request()`, **pas**
`fetch()`. Les assets de release GitHub (`release-assets.githubusercontent.com`
/ Azure Blob) ne renvoient **aucun** header CORS ; un `fetch()` dans la WebView
Capacitor échoue silencieusement ("Failed to fetch") même si la requête réussit
côté réseau. `CapacitorHttp` passe par le pont natif et contourne le problème.
Si un futur refactor réintroduit `fetch()` ici, le téléchargement recassera.

## Workflow Git/CI — à suivre à chaque changement

La branche de travail est `ccr-a5e3c7b7-kl81os` (nom propre à
cette session de travail — vérifier avec `git branch --show-current` au début
d'une nouvelle session et mettre à jour les 3 occurrences ci-dessous si ça a
changé). Le push sur
`main` déclenche le build + un **auto-tag patch** + une **Release GitHub**
(APK signé). Le workflow lit la section `## Non publié` de `CHANGELOG.md`
comme notes de release, et **seulement après** un APK signé construit et la
Release publiée (tag créé sur le commit construit), archive ces puces sous
`## vX.Y.Z — DATE` et **repousse ce commit directement sur `main`** avec son
propre identifiant git (`scripts/release-changelog.mjs`, testé par le
smoke-test). `versionCode` = majeur×1 000 000 + mineur×1 000 + patch (v1.0.20 →
1000020) : **ne jamais revenir à `run_number`** (codes bien plus petits →
Android refuserait la mise à jour comme un retour en arrière). Pour un bump
mineur/majeur, écrire la version dans `VERSION` : si elle dépasse le dernier
tag, le prochain push sur `main` la publie.

Conséquence : **toute deuxième session de push sur `main` dans la même
fenêtre de travail entre en conflit sur `CHANGELOG.md`.** Séquence standard :

1. Avant de commiter une modif utilisateur-visible, ajouter une puce sous
   `## Non publié` dans `CHANGELOG.md` (c'est ce que la copine verra dans
   Réglages → Mises à jour).
2. Commiter, pousser sur la branche de travail (jamais directement sur `main`).
3. Lancer le workflow sur cette branche :
   `mcp__github__actions_run_trigger` (workflow `build-android.yml`,
   `ref: ccr-a5e3c7b7-kl81os`), attendre ~110s, vérifier le
   run via `mcp__github__actions_list` (`conclusion: success`). Ne jamais
   pousser sur `main` sans ce vert — le code natif Android ne peut pas être
   testé autrement depuis cet environnement.
4. `git fetch origin main`. Si `origin/main` a avancé (commit "Changelog :
   vX.Y.Z" de la CI) : `git merge origin/main --no-edit`, résoudre le conflit
   dans `CHANGELOG.md` en gardant les puces locales de `## Non publié` suivies
   immédiatement du `## vX.Y.Z` entrant (pas de ligne vide ni de doublon),
   `git add CHANGELOG.md && git commit --no-edit`, revalider (`npx tsc
   --noEmit`).
5. Pousser sur la branche de travail **et** sur `main`
   (`git push origin ccr-a5e3c7b7-kl81os:main`).

## Migrations D1 — un fichier par évolution

`worker/migrations/000N_*.sql`, appliquées par `worker-deploy.yml`
(`wrangler d1 migrations apply wenn-db --remote`, table de suivi
`d1_migrations`). Ne jamais modifier une migration déjà appliquée : en ajouter
une nouvelle. Les MCP Cloudflare/Supabase sont disponibles dans les sessions
(requêtes D1, lecture du projet Supabase partagé — ne jamais écrire dans ses
tables : Orbit les utilise).

## Style de commit / conventions

- Commits et code sans mention de modèle Claude ; l'attribution va dans les
  lignes `Co-Authored-By`/`Claude-Session` fournies par le système, en fin de
  message.
- Pas de sur-ingénierie : cette app sert deux utilisatrices, pas un produit à
  grande échelle — préférer la solution la plus directe.
