package run.otium.setup

import org.junit.Assert.assertTrue
import org.junit.Test

class LicensesTest {
    @Test
    fun everyFontCreditCarriesItsLicense() {
        listOf("Exo 2", "Fraunces", "Fira Code").forEach { name ->
            val text = Licenses.entries.single { it.name == name }.text
            assertTrue(text.contains("SIL Open Font License 1.1"))
        }
    }

    @Test
    fun twemojiCreditNamesTheWorkTheLicenseAndTheBuild() {
        val artwork = Licenses.entries.single { it.name == "Twemoji" }.text
        assertTrue(artwork.contains("CC BY 4.0"))
        assertTrue(artwork.contains("https://creativecommons.org/licenses/by/4.0/"))

        val font = Licenses.entries.single { it.name == "Twemoji Mozilla" }.text
        assertTrue(font.contains("mozilla/twemoji-colr"))
        assertTrue(font.contains("v0.7.0"))
        assertTrue(font.contains("c0460fdb2654dee584e75c4913bfa9fd2f873338"))
        assertTrue(font.contains("Apache-2.0"))
    }

    @Test
    fun matrixCreditNamesTheLicenseAndTheSource() {
        val text = Licenses.entries.single { it.name == "Matrix Rust SDK" }.text
        assertTrue(text.contains("The Matrix.org Foundation"))
        assertTrue(text.contains("https://www.apache.org/licenses/LICENSE-2.0"))
        assertTrue(text.contains("https://github.com/matrix-org/matrix-rust-sdk"))
    }

    @Test
    fun kromiteCreditNamesTheLicenseAndTheSource() {
        val text = Licenses.entries.single { it.name == "Kromite" }.text
        assertTrue(text.contains("GPL-3.0"))
        assertTrue(text.contains("https://github.com/askanen/kromite"))
    }

    @Test
    fun wallpaperCreditNamesBothSources() {
        val text = Licenses.entries.single { it.name == "Wallpapers" }.text
        assertTrue(text.contains("adi1090x/dynamic-wallpaper"))
        assertTrue(text.contains("GPL-3.0"))
        assertTrue(text.contains("dynamicwallpaper.club"))
    }
}
