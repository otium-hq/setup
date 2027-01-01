package run.otium.setup

/** Third-party artwork, fonts, the browser and Mercury's library shipped in OTIUM, with the attribution their licenses require. */
object Licenses {
    data class Entry(val name: String, val text: String)

    val entries: List<Entry> =
        listOf(
            Entry(
                "Exo 2",
                "Exo 2 © 2013 The Exo 2 Project Authors (https://github.com/googlefonts/Exo-2.0) — SIL Open Font License 1.1",
            ),
            Entry(
                "Fraunces",
                "Fraunces © 2018 The Fraunces Project Authors (https://github.com/undercasetype/Fraunces) — SIL Open Font License 1.1",
            ),
            Entry(
                "Fira Code",
                "Fira Code © 2014-2020 The Fira Code Project Authors (https://github.com/tonsky/FiraCode) — SIL Open Font License 1.1",
            ),
            Entry(
                "Twemoji",
                "Twemoji artwork © Twitter, Inc and other contributors — CC BY 4.0 " +
                    "(https://creativecommons.org/licenses/by/4.0/)",
            ),
            Entry(
                "Twemoji Mozilla",
                "Twemoji Mozilla font from mozilla/twemoji-colr v0.7.0, commit " +
                    "c0460fdb2654dee584e75c4913bfa9fd2f873338 (Apache-2.0 code, CC BY 4.0 artwork)",
            ),
            Entry("Kromite", "Kromite, the browser — GPL-3.0, source at https://github.com/askanen/kromite"),
            Entry(
                "Matrix Rust SDK",
                "Matrix Rust SDK, which opens encrypted chats in Mercury © 2020 Damir Jelić, The Matrix.org Foundation C.I.C. — " +
                    "Apache License 2.0 (https://www.apache.org/licenses/LICENSE-2.0), source at https://github.com/matrix-org/matrix-rust-sdk",
            ),
            Entry(
                "Wallpapers",
                "Dynamic wallpapers: 'mountains' from adi1090x/dynamic-wallpaper (© Aditya Shakya, " +
                    "GPL-3.0); other sets by their uploaders on Dynamic Wallpaper Club " +
                    "(dynamicwallpaper.club, © DynamicWallpaperClub).",
            ),
        )
}
