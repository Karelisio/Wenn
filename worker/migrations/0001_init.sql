-- Schéma Wenn sur D1 (remplace les tables Wenn du projet Supabase partagé
-- avec Orbit, qui garde les siennes là-bas).
--
-- Un espace (household = ancien « couple ») a une titulaire (owner, seule à
-- écrire le cycle) et au plus un·e partenaire (lecture + mots doux). Chaque
-- appareil appairé appartient à un membre et s'authentifie avec un jeton
-- aléatoire (seul son SHA-256 est stocké).
--
-- Sync last-write-wins : updated_at (ISO 8601 UTC, posé par l'appareil qui
-- modifie, borné à l'heure serveur) arbitre les conflits ; deleted_at =
-- suppression douce ; rev = révision serveur (compteur global sync_state.rev)
-- servant de curseur au pull.

CREATE TABLE households (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  average_cycle_length INTEGER NOT NULL DEFAULT 28,
  average_period_length INTEGER NOT NULL DEFAULT 5,
  -- Fuseau de la titulaire (envoyé par son appareil) : « aujourd'hui » pour le
  -- résumé Orbit (jour du cycle, phase).
  tz TEXT NOT NULL DEFAULT 'Europe/Paris',
  created_at TEXT NOT NULL
);

CREATE TABLE members (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  role TEXT NOT NULL CHECK (role IN ('owner', 'partner')),
  notifications_days_before INTEGER NOT NULL DEFAULT 2,
  created_at TEXT NOT NULL
);
CREATE INDEX idx_members_household ON members(household_id);
CREATE UNIQUE INDEX idx_members_one_owner ON members(household_id) WHERE role = 'owner';
CREATE UNIQUE INDEX idx_members_one_partner ON members(household_id) WHERE role = 'partner';

CREATE TABLE devices (
  id TEXT PRIMARY KEY,
  member_id TEXT NOT NULL,
  household_id TEXT NOT NULL,
  token_hash TEXT NOT NULL UNIQUE,
  fcm_token TEXT,
  created_at TEXT NOT NULL,
  last_seen_at TEXT
);
CREATE INDEX idx_devices_household ON devices(household_id);
CREATE INDEX idx_devices_member ON devices(member_id);

-- Code à 6 chiffres à usage unique. member_id NULL : rattache au/à la
-- partenaire de l'espace (créé·e si absent·e) ; renseigné : rattache
-- l'appareil à ce membre (autre appareil de la même personne, ou code de
-- réclamation de la migration Supabase).
CREATE TABLE pairing_codes (
  code TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  member_id TEXT,
  expires_at INTEGER NOT NULL
);

-- Essais de code ratés, par IP (anti force brute).
CREATE TABLE pair_attempts (
  ip TEXT NOT NULL,
  at INTEGER NOT NULL
);
CREATE INDEX idx_pair_attempts_ip ON pair_attempts(ip, at);

CREATE TABLE sync_state (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  rev INTEGER NOT NULL
);
INSERT INTO sync_state (id, rev) VALUES (1, 0);

-- id = household_id || ':' || date (un seul jour par date et par espace,
-- même si deux appareils le créent hors ligne).
CREATE TABLE cycle_days (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  date TEXT NOT NULL,
  flow TEXT CHECK (flow IN ('spotting', 'leger', 'moyen', 'abondant')),
  vaginal_pain TEXT CHECK (vaginal_pain IN ('leger', 'moyen', 'abondant')),
  symptoms TEXT NOT NULL DEFAULT '[]',
  mood TEXT,
  note TEXT,
  updated_by TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  rev INTEGER NOT NULL
);
CREATE UNIQUE INDEX idx_cycle_days_household_date ON cycle_days(household_id, date);
CREATE INDEX idx_cycle_days_household_rev ON cycle_days(household_id, rev);

CREATE TABLE partner_notes (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  date TEXT NOT NULL,
  author_id TEXT NOT NULL,
  message TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  rev INTEGER NOT NULL
);
CREATE INDEX idx_partner_notes_household_rev ON partner_notes(household_id, rev);

-- Lien Orbit : un jeton en lecture seule par espace (résumé du cycle
-- uniquement), généré par la titulaire. Régénérer remplace l'ancien.
CREATE TABLE orbit_links (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL UNIQUE,
  token_hash TEXT NOT NULL UNIQUE,
  created_at TEXT NOT NULL
);

-- Jetons FCM des applis Orbit liées (push {type:"cycle"}).
CREATE TABLE orbit_devices (
  fcm_token TEXT PRIMARY KEY,
  link_id TEXT NOT NULL,
  household_id TEXT NOT NULL,
  created_at TEXT NOT NULL
);
CREATE INDEX idx_orbit_devices_household ON orbit_devices(household_id);
