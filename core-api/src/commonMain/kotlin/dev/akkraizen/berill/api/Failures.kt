package dev.akkraizen.berill.api

import kotlin.coroutines.cancellation.CancellationException

/**
 * Like [runCatching], but lets coroutine cancellation through: a [CancellationException] is rethrown, so a cancelled
 * coroutine stops instead of carrying on as if [block] had merely failed. Only [Exception]s are captured; an [Error]
 * still propagates. Inline, so [block] may call suspend functions.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
  Result.success(block())
} catch (e: CancellationException) {
  throw e
} catch (e: Exception) {
  Result.failure(e)
}
