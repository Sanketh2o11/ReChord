package com.music.bitchord.playback

/** Whether two tracks in a row belong to one album, and so join without a mix. */
internal fun isSameAlbumRun(albumA: String?, artistA: String?, albumB: String?, artistB: String?): Boolean {
    val album = albumA?.trim().orEmpty()
    if (album.isEmpty() || !album.equals(albumB?.trim().orEmpty(), ignoreCase = true)) return false
    return artistA?.trim().orEmpty().equals(artistB?.trim().orEmpty(), ignoreCase = true)
}
