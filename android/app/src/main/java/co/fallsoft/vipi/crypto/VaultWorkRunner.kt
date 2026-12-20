package co.fallsoft.vipi.crypto

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cohesive boundary for running blocking SQLite / Keystore / Signal crypto operations strictly off
 * the main thread while returning results to the caller's dispatcher.
 */
internal class VaultWorkRunner(val ioDispatcher: CoroutineDispatcher = Dispatchers.IO) {
    suspend fun <T> run(block: () -> T): T = withContext(ioDispatcher) { block() }
}
