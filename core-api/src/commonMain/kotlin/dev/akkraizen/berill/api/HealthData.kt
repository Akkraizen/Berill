package dev.akkraizen.berill.api

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class HealthDay(
  val date: String,
  val steps: Long? = null,
  val sleepMinutes: Long? = null,
  val weightKg: Double? = null,
)
interface HealthDataSink : Capability {
  fun accept(day: HealthDay)
}
interface HealthSummarySource : Capability {
  fun day(date: LocalDate): HealthDay?
}
