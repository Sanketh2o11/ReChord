package com.music.bitchord.playback.smart

import java.util.concurrent.ConcurrentHashMap

/** Only completed, recoverable values count toward the limit. No I/O under the lock. */
internal class MixResultCache<T : Any>(private val limit: Int = 24) {
    private val values = ConcurrentHashMap<String, T>()
    private val attempted = mutableSetOf<String>()
    private val recent = LinkedHashMap<String, Unit>(limit, 0.75f, true)
    private var released = false

    operator fun get(id: String): T? = values[id]
    fun containsKey(id: String) = values.containsKey(id)

    @Synchronized fun begin(id: String): Boolean =
        !released && !values.containsKey(id) && attempted.add(id)

    @Synchronized operator fun set(id: String, value: T) {
        if (released) return
        recent.remove(id)
        values[id] = value
    }

    @Synchronized fun markSaved(id: String, value: T) {
        if (values[id] === value) recent[id] = Unit
    }

    @Synchronized fun complete(id: String, value: T) {
        if (!released && values.putIfAbsent(id, value) == null) recent[id] = Unit
    }

    // Only the playback thread evicts, before it reads or requests this tick's tracks.
    @Synchronized fun trim(active: List<String>, busy: (String) -> Boolean = { false }) {
        for (id in active) recent[id] // Touch in playback order without locking analysisFor.
        if (recent.size <= limit) return
        val entries = recent.keys.iterator()
        while (recent.size > limit && entries.hasNext()) {
            val id = entries.next()
            if (id in active || busy(id)) continue
            entries.remove()
            attempted.remove(id)
            values.remove(id)
        }
    }

    @Synchronized fun release() {
        released = true
        values.clear()
        recent.clear()
        attempted.clear()
    }
}
