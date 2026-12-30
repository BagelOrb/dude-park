package com.bagelorb.dudepark.core.model

import java.util.UUID

/**
 * Anything one parks, on all its parkings. What is null hasn't been chosen, and is as for any pin of its [transport].
 * [icon] and [color] are the stored values of the options, [picture] goes before the logo. [plate] is
 * the number plate, only there for the user to look up. [id] is the database id, 0 before it is
 * stored. It [is tracked][isTracked] once the user has told the app about it, whoever owns it; until then it can be a bus, or one that
 * is tracked already.
 */
data class Vehicle(
    val id: Long,
    val transport: Transport,
    val createdMillis: Long,
    val name: String? = null,
    val icon: String? = null,
    val color: String? = null,
    val picture: Picture? = null,
    val isTracked: Boolean = true,
    val plate: String? = null,
) {
    /**
     * Whether it was tracked until the user removed it: it keeps its name, look and number plate on the parkings it had, and gets no
     * new ones. One without any of these is not told from those that never were.
     */
    val isFormer: Boolean
        get() = !isTracked && listOf(name, icon, color, picture, plate).any { it != null }
}

/** Whether it is one the user has never said anything about. */
val Vehicle?.isGuess: Boolean get() = this == null || !(isTracked || isFormer)

/** A picture as the bytes of a JPEG file; two with the same bytes are equal. The [jpeg] is never changed. */
class Picture(val jpeg: ByteArray) {
    private val hash = jpeg.contentHashCode()

    /** Differs between any two different pictures. */
    val key: String by lazy { UUID.nameUUIDFromBytes(jpeg).toString() }

    override fun equals(other: Any?): Boolean = other is Picture && hash == other.hash && jpeg.contentEquals(other.jpeg)

    override fun hashCode(): Int = hash

    override fun toString(): String = "Picture(${jpeg.size} bytes)"
}
