package dev.akkraizen.berill.api

import kotlinx.serialization.json.Json

/**
 * Shared [Json] setups. Anything that is read back later — stored, synced, exported — may have been written by a newer
 * or older version of the app, so both presets ignore keys they do not know instead of failing.
 */
object BerillJson {
  /** Tolerates unknown keys; leaves default values out when writing, so a changed default in code applies again. */
  val tolerant: Json = Json { ignoreUnknownKeys = true }

  /** Like [tolerant], but writes default values too, so saved data does not change meaning with the code's defaults. */
  val stored: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }
}
