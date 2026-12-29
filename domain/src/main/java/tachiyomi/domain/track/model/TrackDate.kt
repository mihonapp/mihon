package tachiyomi.domain.track.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.time.Instant

/**
 * When reading started or finished, as exactly as the tracker keeps it.
 */
@Serializable(with = TrackDateSerializer::class)
sealed interface TrackDate {

    fun toLocalDate(timeZone: TimeZone): LocalDate

    fun toInstant(timeZone: TimeZone): Instant

    data class Day(val date: LocalDate) : TrackDate {
        override fun toLocalDate(timeZone: TimeZone): LocalDate = date
        override fun toInstant(timeZone: TimeZone): Instant = date.atStartOfDayIn(timeZone)
        override fun toString(): String = date.toString()
    }

    data class Moment(val instant: Instant) : TrackDate {
        override fun toLocalDate(timeZone: TimeZone): LocalDate = instant.toLocalDateTime(timeZone).date
        override fun toInstant(timeZone: TimeZone): Instant = instant
        override fun toString(): String = instant.toString()
    }

    companion object {
        fun parse(text: String): TrackDate {
            return if ('T' in text) Moment(Instant.parse(text)) else Day(LocalDate.parse(text))
        }
    }
}

object TrackDateSerializer : KSerializer<TrackDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("TrackDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: TrackDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): TrackDate = TrackDate.parse(decoder.decodeString())
}
