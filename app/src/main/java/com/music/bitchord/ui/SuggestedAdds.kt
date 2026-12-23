package com.music.bitchord.ui

import androidx.compose.runtime.mutableStateMapOf
import com.music.bitchord.ui.screens.AddRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Main-thread gate shared by every open copy of a playlist. */
internal class SuggestedAdds {
    private val rows = mutableStateMapOf<Pair<String, String>, AddRow>()

    fun state(key: Pair<String, String>) = rows[key] ?: AddRow.Ready

    fun start(
        scope: CoroutineScope,
        key: Pair<String, String>,
        local: (() -> Unit)? = null,
        send: suspend () -> Result<String?>,
        move: (String?) -> Unit,
        fail: () -> Unit,
    ) {
        if (key in rows) return
        rows[key] = AddRow.Adding
        scope.launch {
            try {
                val result = if (local == null) send() else runCatching { local(); null }
                if (result.isFailure) {
                    fail()
                    return@launch
                }
                rows[key] = AddRow.Added
                delay(400)
                move(result.getOrNull())
                // Keep the destination identifiable through its first layout.
                delay(300)
            } finally {
                rows.remove(key)
            }
        }
    }
}
