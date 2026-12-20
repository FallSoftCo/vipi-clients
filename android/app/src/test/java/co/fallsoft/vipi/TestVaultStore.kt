package co.fallsoft.vipi

import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.VaultStore
import java.util.UUID

/**
 * Reusable atomic in-memory [VaultStore] matching `MessageVault`'s exact transaction, rollback,
 * lexicographical keyset, and `pageIDs` semantics — plus operation counters to prove O(1) vs O(N)
 * access patterns in unit tests.
 */
internal class TestVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
    private val records =
        sortedMapOf<Pair<String, String>, ByteArray>(
            compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
        )
    private var inTx = false

    var getCalls = 0
        private set

    var putCalls = 0
        private set

    var removeCalls = 0
        private set

    var idsCalls = 0
        private set

    var pageCalls = 0
        private set

    fun resetCounters() {
        getCalls = 0
        putCalls = 0
        removeCalls = 0
        idsCalls = 0
        pageCalls = 0
    }

    fun rawKeys(kind: String): List<String> =
        records.keys.filter { it.first == kind }.map { it.second }.sorted()

    fun rawValue(kind: String, id: String): ByteArray? = records[kind to id]?.copyOf()

    fun seedRaw(kind: String, id: String, value: ByteArray) {
        records[kind to id] = value.copyOf()
    }

    override fun <T> transaction(block: () -> T): T {
        check(!inTx) { "Nested message transaction" }
        val snapshot = records.entries.associate { it.key to it.value.copyOf() }
        inTx = true
        return try {
            block()
        } catch (error: Throwable) {
            records.clear()
            records.putAll(snapshot)
            throw error
        } finally {
            inTx = false
        }
    }

    private fun checkTx() {
        check(inTx) { "Message records require an atomic transaction" }
    }

    override fun get(kind: String, id: String): ByteArray? {
        checkTx()
        MessageVault.validateAddressParts(kind, id)
        getCalls++
        return records[kind to id]?.copyOf()
    }

    override fun put(kind: String, id: String, value: ByteArray) {
        checkTx()
        MessageVault.validateAddressParts(kind, id)
        putCalls++
        records[kind to id] = value.copyOf()
    }

    override fun remove(kind: String, id: String) {
        checkTx()
        MessageVault.validateAddressParts(kind, id)
        removeCalls++
        records.remove(kind to id)
    }

    override fun ids(kind: String): List<String> {
        checkTx()
        MessageVault.validateAddressParts(kind, "enumerate")
        idsCalls++
        return records.keys.filter { it.first == kind }.map { it.second }.sorted()
    }

    override fun pageIDs(kind: String, prefix: String, before: String?, limit: Int): List<String> {
        checkTx()
        MessageVault.validateAddressParts(kind, prefix.ifEmpty { "enumerate" })
        pageCalls++
        require(limit in 1..100)
        val upper = prefix + '\uFFFF'
        val bound = before ?: upper
        return records.keys
            .asSequence()
            .filter { it.first == kind }
            .map { it.second }
            .filter { it >= prefix && it < upper && it < bound }
            .sortedDescending()
            .take(limit)
            .toList()
    }
}
