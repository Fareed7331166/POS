package com.aurapos.util

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Kotlin/JS represents Long as a custom object, which the Firebase JS SDK rejects
 * ("Unsupported field value: a custom Long object"). On web, Longs are written as JS numbers
 * (exact up to 2^53, plenty for epoch millis and paisa). Android and iOS keep writing integers.
 */
expect val firestoreLongAsDouble: Boolean

/** Use for Long values passed directly to Firestore: update(...) pairs and where { } filters. */
fun Long.fs(): Any = if (firestoreLongAsDouble) toDouble() else this

object FirestoreLongSerializer : KSerializer<Long> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("com.aurapos.FirestoreLong", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: Long) =
        if (firestoreLongAsDouble) encoder.encodeDouble(value.toDouble()) else encoder.encodeLong(value)

    override fun deserialize(decoder: Decoder): Long =
        if (firestoreLongAsDouble) decoder.decodeDouble().toLong() else decoder.decodeLong()
}

/** Long that serializes safely to Firestore on every platform. Use for every Long field in a Firestore model. */
typealias FsLong = @Serializable(with = FirestoreLongSerializer::class) Long
