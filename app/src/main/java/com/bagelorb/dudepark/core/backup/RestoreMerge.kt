package com.bagelorb.dudepark.core.backup

import androidx.room.withTransaction
import com.bagelorb.dudepark.core.database.ActivityEstimateEntity
import com.bagelorb.dudepark.core.database.ClassCorrectionEntity
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.LocEntity
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.SpotPhotoDao
import com.bagelorb.dudepark.core.database.SpotPhotoEntity
import com.bagelorb.dudepark.core.database.VehicleEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import java.time.Instant

/** Everything a backup file holds but the photos, which are too large to have all at once. */
internal class BackupRows(
    val locs: List<LocEntity>,
    val estimates: List<ActivityEstimateEntity>,
    val labels: List<LabelEntity>,
    val corrections: List<ClassCorrectionEntity>,
    val marks: List<ParkingMarkEntity>,
    val pins: List<ParkPinEntity>,
    val vehicles: List<VehicleEntity>,
    val settings: SettingsSnapshot?,
) {
    /** For a copy of an earlier version, which doesn't say when it was made: a full one, from no earlier than the last thing in it. */
    fun guessedInfo(): CopyInfo {
        val times = sequence {
            yieldAll(locs.map { it.timeMillis })
            yieldAll(estimates.map { it.timeMillis })
            yieldAll(marks.map { it.createdMillis })
            yieldAll(pins.flatMap { listOfNotNull(it.createdMillis, it.removedMillis, it.saidMillis, it.keptMillis, it.tripSaidMillis) })
            yieldAll(vehicles.map { it.createdMillis })
            settings?.let { yield(it.savedAt.toEpochMilli()) }
        }
        return CopyInfo(BackupKind.FULL, Instant.ofEpochMilli(times.maxOrNull() ?: 0))
    }
}

/**
 * Merges the [rows] and [photos] of one backup copy into [live]; use it once. The copy [said] what it is, or nothing if it is from an
 * earlier version. What the backup has more is added. Of what both have, the live state stays and only gets what it lacks, as it may have
 * changed since the backup; unless [before] says that it is only what an earlier restore brought. Then the state of the newer of the two
 * copies counts. Nothing is deleted but a wrong guess of the keeper ([dropWrongGuesses]).
 */
internal class RestoreMerge(
    private val live: DudeParkDatabase,
    private val rows: BackupRows,
    private val photos: SpotPhotoDao,
    said: CopyInfo?,
    private val before: RestoredRows,
    private val now: Instant,
) {
    /** Whether the copy's time is a guess, and the copy itself can be newer. */
    private val isGuessed = said == null
    private val info = said ?: rows.guessedInfo()
    private val isFromBeforeTheLog = before.logRestoredAt?.let { info.madeAt < it } == true
    private val origins = before.origins.toMutableMap()

    /** What restores brought, this one included. */
    val restored: RestoredRows
        get() {
            val logUntil = lastOf(before.logUntil, BackupKind.FULL)
            val logRestoredAt = if (logUntil == before.logUntil) before.logRestoredAt else now
            return RestoredRows(origins, lastOf(before.pinsKnownUntil, BackupKind.SMALL), logUntil, logRestoredAt)
        }

    private fun lastOf(before: Instant?, kind: BackupKind) = listOfNotNull(before, info.madeAt.takeIf { info.kind == kind }).maxOrNull()

    /** What a live row is, seen from this backup. */
    private enum class Standing {
        /** As an older copy brought it: this backup knows better. */
        OLDER,

        /** As a newer copy brought it: what it lacks was taken away on purpose. */
        NEWER,

        /** The user's or the app's own, changed here since it was restored, or not known to be newer than this backup. */
        OWN,
    }

    private fun standingOf(key: RowKey, digest: String): Standing {
        val origin = origins[key]
        return when {
            origin == null || origin.digest != digest -> Standing.OWN
            origin.asOf < info.madeAt -> Standing.OLDER
            origin.asOf > info.madeAt && !isGuessed -> Standing.NEWER
            else -> Standing.OWN
        }
    }

    /** A copy that was made after the log was restored here knows no better than the keeper what that log tells. */
    private fun standingOf(pin: ParkPinEntity, tracked: Map<Long, List<Any>>): Standing {
        val isOfLog = RowKey(RowKey.Kind.PIN_OF_LOG, pin.id) in origins || RowKey(RowKey.Kind.PIN_CHANGED_BY_LOG, pin.id) in origins
        return if (isOfLog && !isFromBeforeTheLog) Standing.OWN else standingOf(RowKey(RowKey.Kind.PIN, pin.id), digestOf(pin, tracked))
    }

    private fun remember(kind: RowKey.Kind, id: Long, digest: String) {
        origins[RowKey(kind, id)] = RowOrigin(info.madeAt, digest)
    }

    suspend fun run(): RestoreResult.Restored = live.withTransaction {
        val knownLocTimes = live.locDao().times().toMutableSet()
        // add() is false for a time already present, also one repeated inside the backup itself
        val newLocs = rows.locs.filter { knownLocTimes.add(it.timeMillis) }.map { it.copy(id = 0) }
        live.locDao().insertAll(newLocs)
        val knownEstimateTimes = live.activityEstimateDao().times().toMutableSet()
        val newEstimates = rows.estimates.filter { knownEstimateTimes.add(it.timeMillis) }.map { it.copy(id = 0) }
        live.activityEstimateDao().insertAll(newEstimates)
        // The screens show no labels, but none may be lost: a row with the same start, end and class is already there.
        val knownLabels = live.labelDao().getAll().mapTo(mutableSetOf(), ::identityOf)
        live.labelDao().insertAll(rows.labels.filter { knownLabels.add(identityOf(it)) }.map { it.copy(id = 0) })
        val corrections = live.classCorrectionDao()
        val knownCorrections = corrections.getAll().mapTo(mutableSetOf(), ::identityOf)
        corrections.insertAll(rows.corrections.filter { knownCorrections.add(identityOf(it)) }.map { it.copy(id = 0) })
        val marksAdded = mergeMarks()
        val pinsAdded = mergePins()
        RestoreResult.Restored(
            newLocs.size, rows.locs.size - newLocs.size, newEstimates.size, rows.estimates.size - newEstimates.size, rows.settings,
            marksAdded, rows.marks.size - marksAdded, pinsAdded, rows.pins.size - pinsAdded, holdsLog = info.kind == BackupKind.FULL,
        )
    }

    /** Returns how many were added. An own one keeps its place, and only gets a note or a photo it doesn't have. */
    private suspend fun mergeMarks(): Int {
        val dao = live.parkingMarkDao()
        val known = dao.getAll().toMutableList()
        var added = 0
        rows.marks.forEach { mark ->
            val here = known.firstOrNull { isSame(it, mark) }
            val standing = here?.let { standingOf(RowKey(RowKey.Kind.MARK, it.id), digestOf(it)) }
            val id = here?.id ?: dao.insert(mark.copy(id = 0))
            val merged = when {
                here == null || standing == Standing.OLDER -> mark.copy(id = id).also { remember(RowKey.Kind.MARK, id, digestOf(it)) }
                standing == Standing.OWN && here.note == null -> here.copy(note = mark.note)
                else -> here
            }
            if (here == null) added++ else known -= here
            known += merged
            if (here != null && merged != here) dao.update(merged)
            mergePhoto(SpotPhotoEntity.MARK, mark.id, id)
        }
        return added
    }

    /**
     * Returns how many were added. An own one keeps its state, as it may have been removed since the backup. It only gets what it doesn't
     * have: a vehicle, the place the user put it, a note or a photo.
     */
    private suspend fun mergePins(): Int {
        val dao = live.parkPinDao()
        val vehiclesBefore = live.trackedVehicles()
        val known = dao.getAll().associateByTo(mutableMapOf(), ::identityOf)
        val standings = known.values.associate { it.id to standingOf(it, vehiclesBefore) }
        dropWrongGuesses(known.values.filter { standings[it.id] == Standing.OLDER }, known.values)
        val liveVehicleIds = mergeVehicles()
        val changed = mutableSetOf<Long>()
        var added = 0
        rows.pins.forEach { stored ->
            val pin = stored.copy(id = 0, vehicleId = stored.vehicleId?.let(liveVehicleIds::get))
            val here = known[identityOf(pin)]
            val id = here?.id ?: dao.insertAll(listOf(pin)).single().also { known[identityOf(pin)] = pin.copy(id = it) }
            when {
                here == null -> added++
                standings[id] == Standing.OLDER -> dao.update(listOf(pin.copy(id = id)))
                standings[id] == Standing.OWN -> complete(here, pin)
            }
            if (here == null || standings[id] == Standing.OLDER) {
                changed += id
                origins -= RowKey(RowKey.Kind.PIN_CHANGED_BY_LOG, id)
            }
            origins -= RowKey(RowKey.Kind.PIN_OF_LOG, id) // a copy has it too, so it is no guess
            mergePhoto(SpotPhotoEntity.PIN, stored.id, id)
        }
        val vehiclesNow = live.trackedVehicles()
        dao.getAll().filter { it.id in changed }.forEach { remember(RowKey.Kind.PIN, it.id, digestOf(it, vehiclesNow)) }
        return added
    }

    /**
     * Deletes those of [older] that the keeper made out of the log of an older copy, as where that log ends halfway a drive, when this copy
     * is of the phone that drove on: it would have such a pin if it were right. Only a copy that has every parking which the older copy
     * brought, and that was made before that one was restored here, is surely of that phone; the word of any other deletes nothing.
     */
    private suspend fun dropWrongGuesses(older: List<ParkPinEntity>, all: Collection<ParkPinEntity>) {
        if (isGuessed || !isFromBeforeTheLog) return
        val here = rows.pins.mapTo(mutableSetOf(), ::identityOf)
        val wrong = older.filter { pin ->
            val guess = origins[RowKey(RowKey.Kind.PIN_OF_LOG, pin.id)]
            guess != null && identityOf(pin) !in here && knowsAllOf(guess.asOf, all, here) &&
                !live.spotPhotoDao().has(SpotPhotoEntity.PIN, pin.id)
        }
        live.parkPinDao().delete(wrong)
        wrong.forEach { origins -= setOf(RowKey(RowKey.Kind.PIN, it.id), RowKey(RowKey.Kind.PIN_OF_LOG, it.id)) }
    }

    /** Whether the parkings that the copy of [asOf] brought are all [here]; false when it brought none, as that tells nothing. */
    private fun knowsAllOf(asOf: Instant, all: Collection<ParkPinEntity>, here: Set<List<Any>>): Boolean {
        val brought = all.filter {
            origins[RowKey(RowKey.Kind.PIN, it.id)]?.asOf == asOf && RowKey(RowKey.Kind.PIN_OF_LOG, it.id) !in origins
        }
        return brought.isNotEmpty() && brought.all { identityOf(it) in here }
    }

    private suspend fun complete(here: ParkPinEntity, pin: ParkPinEntity) {
        val details = live.pinDetailsDao()
        pin.vehicleId?.let { live.parkPinDao().link(here.id, it) }
        if (here.movedLat == null && pin.movedLat != null) {
            val saidMillis = listOfNotNull(here.saidMillis, pin.saidMillis).maxOrNull()
            details.move(here.id, pin.movedLat, pin.movedLon, pin.movedAccuracyMeters, saidMillis)
        }
        if (here.note == null && pin.note != null) details.setNote(here.id, pin.note)
    }

    private suspend fun mergePhoto(kind: String, backupId: Long, liveId: Long) {
        val dao = live.spotPhotoDao()
        val rowKind = if (kind == SpotPhotoEntity.PIN) RowKey.Kind.PIN_PHOTO else RowKey.Kind.MARK_PHOTO
        if (dao.has(kind, liveId)) {
            // Read only when it can matter: one that the user took here is never replaced.
            val isMaybeOlder = origins[RowKey(rowKind, liveId)]?.let { it.asOf < info.madeAt } == true
            if (!isMaybeOlder) return
            val here = dao.get(kind, liveId) ?: return
            if (standingOf(RowKey(rowKind, liveId), digestOf(here)) != Standing.OLDER) return
        }
        photos.get(kind, backupId)?.let {
            dao.put(SpotPhotoEntity(kind, liveId, it))
            remember(rowKind, liveId, digestOf(it))
        }
    }

    /**
     * Adds the vehicles that aren't here yet; an own one keeps its state. Returns the ids they have here, by those in the backup.
     * Those that nothing was said about are left out and forgotten here: which pins are of one is worked out anew, now that there are more.
     */
    private suspend fun mergeVehicles(): Map<Long, Long> {
        val dao = live.vehicleDao()
        val here = dao.getAll().associateBy(::identityOf)
        rows.vehicles.forEach { vehicle ->
            val known = here[identityOf(vehicle)] ?: return@forEach
            if (standingOf(RowKey(RowKey.Kind.VEHICLE, known.id), digestOf(known)) == Standing.OLDER) {
                dao.update(vehicle.toModel().copy(id = known.id).toEntity())
                remember(RowKey.Kind.VEHICLE, known.id, digestOf(vehicle))
            }
        }
        live.parkPinDao().forgetAllOthers()
        val ids = dao.getAll().associateTo(mutableMapOf()) { identityOf(it) to it.id }
        return rows.vehicles.filter { it.isTracked || it.toModel().isFormer }.associate { vehicle ->
            vehicle.id to ids.getOrPut(identityOf(vehicle)) {
                dao.insert(vehicle.toModel().copy(id = 0).toEntity()).also { remember(RowKey.Kind.VEHICLE, it, digestOf(vehicle)) }
            }
        }
    }

    /** Without the ids, as those are other ones in each database. */
    private fun digestOf(vehicle: VehicleEntity) = digestOf(
        listOf(
            vehicle.transport, vehicle.createdMillis, vehicle.name, vehicle.icon, vehicle.color, vehicle.picture?.let(::digestOf),
            vehicle.isTracked, vehicle.plate,
        ),
    )

    private fun digestOf(mark: ParkingMarkEntity) = digestOf(listOf(mark.copy(id = 0)))

    /** Whether two databases have the same mark: by when it was made if it was moved since, or by what it says. */
    private fun isSame(one: ParkingMarkEntity, other: ParkingMarkEntity) = one.timeMillis == other.timeMillis &&
        (one.createdMillis == other.createdMillis || (one.lat == other.lat && one.lon == other.lon))

    /** What makes a label the same one in two databases. */
    private fun identityOf(label: LabelEntity) = listOf(label.startMillis, label.endMillis, label.labelClass)

    /** What makes a class correction the same one in two databases. */
    private fun identityOf(correction: ClassCorrectionEntity) =
        listOf(correction.startMillis, correction.endMillis, correction.activityClass, correction.createdMillis)

    /** What makes a pin the same one in two databases. */
    private fun identityOf(pin: ParkPinEntity) = listOf(pin.transport, pin.timeMillis, pin.lat, pin.lon)
}

/** What makes a vehicle the same one in two databases. */
private fun identityOf(vehicle: VehicleEntity) = listOf(vehicle.transport, vehicle.createdMillis)

/** What [digestOf] needs to know of the vehicles, by their ids. */
internal suspend fun DudeParkDatabase.trackedVehicles(): Map<Long, List<Any>> =
    vehicleDao().getAll().filter { it.isTracked }.associate { it.id to identityOf(it) }

/** Which vehicle that isn't tracked it is of is left out: that is worked out anew after each restore. */
internal fun digestOf(pin: ParkPinEntity, tracked: Map<Long, List<Any>>) =
    digestOf(listOf(pin.copy(id = 0, vehicleId = null), pin.vehicleId?.let(tracked::get)))
