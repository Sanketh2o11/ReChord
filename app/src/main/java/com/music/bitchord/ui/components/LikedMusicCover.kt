package com.music.bitchord.ui.components

import com.music.bitchord.data.model.HomeShelf

// Use the library card itself. Its title is localized and user playlists can share the name.
internal fun List<HomeShelf>.likedMusicCover(): String? =
    asSequence().flatMap { it.items.asSequence() }
        .filter { it.browseId == "VLLM" || it.browseId == "LM" }
        .mapNotNull { it.thumbnailUrl }
        .firstOrNull { it.isNotBlank() }
