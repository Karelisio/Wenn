package io.karelisio.wenn.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    @Test
    fun comparesNumericallyNotAlphabetically() {
        assertTrue(compareVersions("1.2.10", "1.2.9") > 0)
        assertTrue(compareVersions("2.0.0", "1.99.99") > 0)
        assertTrue(compareVersions("1.0.9", "1.1.0") < 0)
    }

    @Test
    fun ignoresPrefixSuffixAndMissingParts() {
        assertEquals(0, compareVersions("v2.0.0", "2.0.0"))
        assertEquals(0, compareVersions("2.0", "2.0.0"))
        assertEquals(0, compareVersions("2.0.1-beta", "2.0.1"))
        assertTrue(compareVersions("2.1", "2.0.5") > 0)
    }

    @Test
    fun newerOnlyWhenStrictlyGreater() {
        assertTrue(isNewerVersion("2.0.1", "2.0.0"))
        assertFalse(isNewerVersion("2.0.0", "2.0.0"))
        // Release plus ancienne que la version installée (build local) : pas de mise à jour.
        assertFalse(isNewerVersion("1.1.0", "2.0.0"))
    }

    @Test
    fun parsesGithubRelease() {
        val text = """
            {
              "tag_name": "v2.0.3",
              "html_url": "https://github.com/Karelisio/Wenn/releases/tag/v2.0.3",
              "body": "  - Correctif du rappel\n- Nouveau widget  \n",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://example.invalid/notes.txt", "size": 12},
                {"name": "wenn-v2.0.3.apk", "browser_download_url": "https://example.invalid/wenn.apk", "size": 7340032}
              ]
            }
        """.trimIndent()
        val release = parseRelease(text)!!
        assertEquals("2.0.3", release.version)
        assertEquals("- Correctif du rappel\n- Nouveau widget", release.notes)
        assertEquals("https://example.invalid/wenn.apk", release.apkUrl)
        assertEquals(7340032L, release.apkSize)
    }

    @Test
    fun releaseWithoutApkOrBody() {
        val release = parseRelease("""{"tag_name":"2.1.0","body":null,"assets":[]}""")!!
        assertEquals("2.1.0", release.version)
        assertNull(release.notes)
        assertNull(release.apkUrl)
        assertEquals(0L, release.apkSize)
    }

    @Test
    fun invalidReleaseGivesNull() {
        assertNull(parseRelease("not json"))
        assertNull(parseRelease("[]"))
        assertNull(parseRelease("""{"message":"Not Found"}"""))
        assertNull(parseRelease("""{"tag_name":"  "}"""))
    }

    @Test
    fun parsesSimpleMarkdownNotes() {
        val lines = parseReleaseNotes("## Nouveautés\n\n- **Rappel** de règles\n* Mise à jour `in-app`\nMerci !")
        assertEquals(
            listOf(
                NotesLine.Heading("Nouveautés"),
                NotesLine.Bullet("Rappel de règles"),
                NotesLine.Bullet("Mise à jour in-app"),
                NotesLine.Paragraph("Merci !"),
            ),
            lines,
        )
    }
}
