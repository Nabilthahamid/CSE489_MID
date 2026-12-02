package com.cse489.landmarks.data.remote

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * PHP backends often return numbers as quoted strings ("23.7") or nulls. These serializers
 * accept either form and yield null for anything unusable instead of failing the whole payload.
 */
private fun Decoder.readPrimitiveContent(): String? {
    val element = (this as? JsonDecoder)?.decodeJsonElement() ?: return null
    if (element is JsonNull) return null
    return (element as? JsonPrimitive)?.content
}

object LenientDouble : KSerializer<Double?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientDouble", PrimitiveKind.DOUBLE)
    override fun deserialize(decoder: Decoder): Double? = decoder.readPrimitiveContent()?.trim()?.toDoubleOrNull()
    override fun serialize(encoder: Encoder, value: Double?) {
        if (value == null) encoder.encodeNull() else encoder.encodeDouble(value)
    }
}

object LenientLong : KSerializer<Long?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientLong", PrimitiveKind.LONG)
    override fun deserialize(decoder: Decoder): Long? {
        val raw = decoder.readPrimitiveContent()?.trim() ?: return null
        return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong()
    }
    override fun serialize(encoder: Encoder, value: Long?) {
        if (value == null) encoder.encodeNull() else encoder.encodeLong(value)
    }
}

object LenientInt : KSerializer<Int?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientInt", PrimitiveKind.INT)
    override fun deserialize(decoder: Decoder): Int? {
        val raw = decoder.readPrimitiveContent()?.trim() ?: return null
        return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
    }
    override fun serialize(encoder: Encoder, value: Int?) {
        if (value == null) encoder.encodeNull() else encoder.encodeInt(value)
    }
}

object LenientString : KSerializer<String?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LenientString", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): String? = decoder.readPrimitiveContent()
    override fun serialize(encoder: Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
}
