package com.music.bitchord.data.stats

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** Strict parsing and validation kept separate from applying a restore. */
internal object BackupValidation {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val requiredRootFields = setOf(
        "app",
        "version",
        "versionName",
        "exportedAt",
        "settings",
        "listening",
    )

    @OptIn(ExperimentalSerializationApi::class)
    fun decode(input: InputStream): Backup.BackupFile {
        val root = try {
            json.decodeFromStream(JsonElement.serializer(), input)
        } catch (failure: Exception) {
            throw IllegalArgumentException("That doesn't look like a ReChord backup", failure)
        }
        return decode(root)
    }

    fun decode(root: JsonElement): Backup.BackupFile {
        val objectValue = root as? JsonObject
            ?: throw IllegalArgumentException("That doesn't look like a ReChord backup")
        val missing = requiredRootFields - objectValue.keys
        require(missing.isEmpty()) { "That backup is incomplete (missing ${missing.sorted().joinToString()})" }
        requireString(objectValue, "app")
        val version = objectValue["version"] as? JsonPrimitive
        require(version != null && !version.isString && version.intOrNull != null) {
            "That backup contains an invalid schema version"
        }
        requireString(objectValue, "versionName")
        requireString(objectValue, "exportedAt")
        require(objectValue["settings"] is JsonObject) { "That backup contains invalid settings" }
        require(objectValue["listening"] is JsonArray) { "That backup contains invalid listening history" }

        val file = try {
            json.decodeFromJsonElement(Backup.BackupFile.serializer(), objectValue)
        } catch (failure: Exception) {
            throw IllegalArgumentException("That doesn't look like a ReChord backup", failure)
        }
        validate(file, objectValue)
        return file
    }

    private fun validate(file: Backup.BackupFile, objectValue: JsonObject) {
        require(file.app == Backup.APP_TAG) { "That backup is from another app" }
        require(file.version in 1..Backup.SCHEMA_VERSION) {
            if (file.version > Backup.SCHEMA_VERSION) {
                "That backup was written by a newer version of ReChord"
            } else {
                "That backup has an invalid schema version"
            }
        }
        require(file.versionName.isNotBlank()) { "That backup is incomplete (missing app version)" }
        require(file.exportedAt.isNotBlank()) { "That backup is incomplete (missing export time)" }
        try {
            Instant.parse(file.exportedAt)
        } catch (failure: Exception) {
            throw IllegalArgumentException("That backup has an invalid export time", failure)
        }

        val settings = objectValue["settings"] as? JsonObject
            ?: throw IllegalArgumentException("That backup contains invalid settings")
        settings.forEach { (key, rawValue) ->
            require(key.isNotBlank()) { "That backup contains an empty preference key" }
            val preference = rawValue as? JsonObject
                ?: throw IllegalArgumentException("That backup contains an invalid preference")
            val type = (preference["type"] as? kotlinx.serialization.json.JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
                ?: throw IllegalArgumentException("That backup contains a preference with no type")
            when (type) {
                "stringSet" -> {
                    val values = preference["values"] as? kotlinx.serialization.json.JsonArray
                    require(values != null && values.all {
                        (it as? kotlinx.serialization.json.JsonPrimitive)?.isString == true
                    }) { "That backup contains an incomplete string-set preference" }
                    require(preference["value"] == null || preference["value"] is kotlinx.serialization.json.JsonNull) {
                        "That backup contains a mismatched string-set preference"
                    }
                }
                "bool", "int", "long", "float", "string" -> {
                    val value = preference["value"] as? kotlinx.serialization.json.JsonPrimitive
                    require(value?.isString == true) { "That backup contains an incomplete preference value" }
                    val valuesField = preference["values"]
                    require(valuesField == null || valuesField is kotlinx.serialization.json.JsonArray && valuesField.isEmpty()) {
                        "That backup contains a mismatched preference payload"
                    }
                }
                else -> throw IllegalArgumentException("That backup contains an unknown preference type")
            }
        }
        val listing = objectValue["listening"] as JsonArray
        listing.forEach { rawBucket ->
            val bucket = rawBucket as? JsonObject
                ?: throw IllegalArgumentException("That backup contains an invalid listening month")
            requireString(bucket, "month")
            val bucketVersion = bucket["version"]
            if (bucketVersion != null) {
                val primitive = bucketVersion as? JsonPrimitive
                require(primitive != null && !primitive.isString && primitive.intOrNull != null) {
                    "That backup contains an invalid listening schema version"
                }
            }
        }
        file.settings.forEach { (_, value) -> value.decoded() }
        validateBuckets(file.listening)
    }

    private fun requireString(objectValue: JsonObject, key: String) {
        val value = objectValue[key] as? JsonPrimitive
        require(value?.isString == true) { "That backup contains an invalid '$key' field" }
    }

    fun validateBuckets(buckets: List<StoredBucket>) {
        val months = HashSet<String>(buckets.size)
        buckets.forEach { bucket ->
            val month = try {
                YearMonth.parse(bucket.month)
            } catch (failure: Exception) {
                throw IllegalArgumentException("That backup contains an invalid listening month", failure)
            }
            require(month.toString() == bucket.month) { "That backup contains a non-canonical listening month" }
            require(months.add(bucket.month)) { "That backup contains a duplicate listening month" }
            require(bucket.version == 1) { "That backup contains an unsupported listening schema" }
            require(bucket.hours.size == 24) { "That backup contains an incomplete listening bucket" }
            require(bucket.hours.all { it >= 0L }) { "That backup contains invalid listening totals" }
            require(bucket.days.all { (day, ms) -> day in 1..month.lengthOfMonth() && ms >= 0L }) {
                "That backup contains invalid listening days"
            }
            require(bucket.tracks.map { it.id }.toSet().size == bucket.tracks.size) {
                "That backup contains duplicate tracks in a listening month"
            }
            bucket.tracks.forEach { track ->
                require(track.id.isNotBlank() && track.ms >= 0L && track.plays >= 0 && track.last >= 0L) {
                    "That backup contains an invalid track entry"
                }
                validateDailyStats(track.days, month)
            }
            (bucket.artists + bucket.albums).forEach { entry ->
                require(entry.name.isNotBlank() && entry.ms >= 0L && entry.plays >= 0) {
                    "That backup contains an invalid listening entry"
                }
                validateDailyStats(entry.days, month)
            }
            validateDailyStats(bucket.trackDays.orEmpty(), month)
            validateDailyStats(bucket.artistDays.orEmpty(), month)
            validateDailyStats(bucket.albumDays.orEmpty(), month)
        }
    }

    private fun validateDailyStats(statsByDate: Map<String, DayStats>, month: YearMonth) {
        statsByDate.forEach { (dateText, stats) ->
            val date = try {
                LocalDate.parse(dateText)
            } catch (failure: Exception) {
                throw IllegalArgumentException("That backup contains an invalid listening date", failure)
            }
            require(date.year == month.year && date.monthValue == month.monthValue) {
                "That backup contains a listening date outside its month"
            }
            require(stats.ms >= 0L && stats.plays >= 0) { "That backup contains invalid daily totals" }
        }
    }
}

/** A change that can restore its prior state if another part of import fails. */
internal interface RestoreStage {
    fun apply()
    fun rollback()
    fun complete()
}

/** Coordinates the two persisted halves of a backup restore. */
internal object BackupRestoreTransaction {
    const val RETRY_MESSAGE = "Listening history changed while restoring. Please retry."

    fun ensureRevisionUnchanged(expectedRevision: Long, currentRevision: Long) {
        check(currentRevision == expectedRevision) { RETRY_MESSAGE }
    }

    fun execute(
        history: RestoreStage,
        applySettings: () -> Unit,
        rollbackSettings: () -> Unit,
        beforeApply: () -> Unit = {},
    ) {
        var settingsAttempted = false
        try {
            beforeApply()
            history.apply()
            settingsAttempted = true
            applySettings()
        } catch (failure: Throwable) {
            if (settingsAttempted) {
                runCatching(rollbackSettings).onFailure(failure::addSuppressed)
            }
            runCatching(history::rollback).onFailure(failure::addSuppressed)
            throw failure
        }
        // Cleanup may already have removed part of the old directory. Never
        // roll back a committed restore to a partially deleted history.
        runCatching { history.complete() }.onFailure {
            android.util.Log.w("Backup", "Unable to clean up prior history", it)
        }
    }
}

/** Directory swap used to stage and roll back a listening-history replacement. */
internal class DirectoryRestoreStage(
    private val target: File,
    private val staged: File,
) : RestoreStage {
    private val parent = target.absoluteFile.parentFile
        ?: throw IllegalArgumentException("Listening history has no parent directory")
    private val previous = File(parent, "${target.name}.previous-${UUID.randomUUID()}")
    private var previousMoved = false
    private var stagedMoved = false

    override fun apply() {
        check(staged.isDirectory) { "Staged listening history is missing" }
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Couldn't create listening history folder")
        if (target.exists()) {
            if (!target.renameTo(previous)) throw IOException("Couldn't stage current listening history")
            previousMoved = true
        }
        if (!staged.renameTo(target)) {
            val failure = IOException("Couldn't install restored listening history")
            if (previousMoved && !previous.renameTo(target)) {
                failure.addSuppressed(IOException("Couldn't restore current listening history"))
            } else {
                previousMoved = false
            }
            throw failure
        }
        stagedMoved = true
    }

    override fun rollback() {
        var failure: Throwable? = null
        if (stagedMoved && target.exists()) {
            val discarded = File(parent, "${target.name}.failed-${UUID.randomUUID()}")
            if (!target.renameTo(discarded)) {
                failure = IOException("Couldn't remove partially restored listening history")
            } else {
                stagedMoved = false
                if (!discarded.deleteRecursively()) {
                    failure = IOException("Couldn't remove partial listening history")
                }
            }
        }
        if (previousMoved) {
            if (previous.renameTo(target)) {
                previousMoved = false
            } else {
                val restoreFailure = IOException("Couldn't roll back listening history")
                if (failure == null) failure = restoreFailure else failure.addSuppressed(restoreFailure)
            }
        }
        if (staged.exists() && !staged.deleteRecursively()) {
            val cleanupFailure = IOException("Couldn't remove staged listening history")
            if (failure == null) failure = cleanupFailure else failure.addSuppressed(cleanupFailure)
        }
        failure?.let { throw it }
    }

    override fun complete() {
        if (previousMoved && previous.exists() && !previous.deleteRecursively()) {
            throw IOException("Restored listening history, but couldn't remove its previous copy")
        }
        previousMoved = false
        stagedMoved = false
    }
}
