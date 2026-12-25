package com.bagelorb.dudepark.core.model

import java.util.UUID

/**
 * One of the user's cars or bicycles. What is null hasn't been chosen, and is as for any pin of its [transport]. [icon] and [color] are
 * the stored values of the options, [picture] goes before the logo. [id] is the database id, 0 before it is stored.
 */
data class Vehicle(
    val id: Long,
    val transport: Transport,
    val createdMillis: Long,
    val name: String? = null,
    val icon: String? = null,
    val color: String? = null,
    val picture: Picture? = null,
)

/** A picture as the bytes of a JPEG file; two with the same bytes are equal. The [jpeg] is never changed. */
class Picture(val jpeg: ByteArray) {
    private val hash = jpeg.contentHashCode()

    /** Differs between any two different pictures. */
    val key: String by lazy { UUID.nameUUIDFromBytes(jpeg).toString() }

    override fun equals(other: Any?): Boolean = other is Picture && hash == other.hash && jpeg.contentEquals(other.jpeg)

    override fun hashCode(): Int = hash

    override fun toString(): String = "Picture(${jpeg.size} bytes)"
}
