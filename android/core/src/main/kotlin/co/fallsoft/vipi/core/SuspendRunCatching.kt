package co.fallsoft.vipi.core

import kotlin.coroutines.cancellation.CancellationException

/**
 * Cancellation-safe replacement for stdlib [runCatching] inside suspending functions and coroutine
 * scopes. Always rethrows [CancellationException] so structured concurrency is never broken.
 */
inline fun <R> suspendRunCatching(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: Throwable) {
        Result.failure(e)
    }
