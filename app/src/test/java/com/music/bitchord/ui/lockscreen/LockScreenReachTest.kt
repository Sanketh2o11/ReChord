package com.music.bitchord.ui.lockscreen

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** The lock screen player's sources name nothing that leads into the app's library, account, search or menus. */
class LockScreenReachTest {
    // Unit tests run with the app module as the working directory.
    private val sources =
        File("src/main/java/com/music/bitchord/ui/lockscreen").listFiles()!!.filter { it.extension == "kt" } +
            File("../sharedUi/src/androidMain/kotlin/com/music/bitchord/ui/player/LockScreenNowPlaying.kt")

    private val forbidden = Regex(
        "ui\\.screens|\\bMainActivity\\b|YtMusicRepository|AuthStore|DropdownMenu|ModalBottomSheet|\\bDialog\\(",
    )

    @Test fun noWayIntoTheApp() {
        val found = sources.flatMap { file ->
            forbidden.findAll(file.readText()).map { "${file.name}: ${it.value}" }.toList()
        }
        assertEquals(emptyList<String>(), found)
    }
}
