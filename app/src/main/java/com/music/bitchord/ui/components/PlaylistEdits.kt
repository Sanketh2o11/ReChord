package com.music.bitchord.ui.components

/** Only explicit changes belong to Done. Unread and untouched rows are never written. */
internal data class PlaylistEdits(
    val like: Boolean? = null,
    val changes: Map<String, Boolean> = emptyMap(),
) {
    fun toggleLike(original: Boolean) = copy(like = if (like == null) !original else null)

    fun toggle(id: String, original: Boolean) = copy(
        changes = if (changes[id] == !original) changes - id else changes + (id to !original),
    )
}
