// Tests de scripts/release-changelog.mjs (notes de Release + archivage du
// changelog par la CI). Lancés par build-android.yml : node --test scripts/
import { test } from "node:test";
import assert from "node:assert/strict";
import { archiveChangelog, DEFAULT_NOTE, releaseNotes } from "./release-changelog.mjs";

const changelog = (pending, older = "## v1.0.19 — 2026-09-30\n\n- ancienne\n") =>
  `# Changelog\n\nIntro.\n\n## Non publié\n${pending ? `\n${pending}\n` : ""}\n${older}`;

test("notes = puces de « Non publié », archivées sous le tag juste en dessous", () => {
  const content = changelog("- première\n  suite de la première\n- seconde");
  const notes = releaseNotes(content);
  assert.equal(notes, "- première\n  suite de la première\n- seconde");
  assert.equal(
    archiveChangelog(content, "v1.0.20", "2026-10-01", notes),
    "# Changelog\n\nIntro.\n\n## Non publié\n\n## v1.0.20 — 2026-10-01\n\n- première\n  suite de la première\n- seconde\n\n## v1.0.19 — 2026-09-30\n\n- ancienne\n"
  );
});

test("« Non publié » vide : note par défaut, jamais de section archivée vide", () => {
  const content = changelog("");
  const notes = releaseNotes(content);
  assert.equal(notes, DEFAULT_NOTE);
  assert.equal(
    archiveChangelog(content, "v1.0.20", "2026-10-01", notes),
    `# Changelog\n\nIntro.\n\n## Non publié\n\n## v1.0.20 — 2026-10-01\n\n${DEFAULT_NOTE}\n\n## v1.0.19 — 2026-09-30\n\n- ancienne\n`
  );
});

test("main a bougé pendant le build : ni puce déjà publiée répétée, ni puce plus récente perdue", () => {
  // Commit construit : a et b en attente. Entre-temps sur main, a a été publiée
  // (v1.0.20) et c ajoutée par un nouveau commit.
  const built = changelog("- a\n- b");
  const latestMain = changelog("- b\n- c", "## v1.0.20 — 2026-10-01\n\n- a\n\n## v1.0.19 — 2026-09-30\n\n- ancienne\n");
  const notes = releaseNotes(built, latestMain);
  assert.equal(notes, "- b");
  assert.equal(
    archiveChangelog(latestMain, "v1.0.21", "2026-10-02", notes),
    "# Changelog\n\nIntro.\n\n## Non publié\n\n- c\n\n## v1.0.21 — 2026-10-02\n\n- b\n\n## v1.0.20 — 2026-10-01\n\n- a\n\n## v1.0.19 — 2026-09-30\n\n- ancienne\n"
  );
});

test("sans section « Non publié » : archivage refusé", () => {
  assert.throws(() => archiveChangelog("# Changelog\n\n## v1.0.19 — 2026-09-30\n\n- ancienne\n", "v1.0.20", "2026-10-01", "- x"));
});
