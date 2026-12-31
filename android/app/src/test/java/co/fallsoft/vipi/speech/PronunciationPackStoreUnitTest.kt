package co.fallsoft.vipi.speech

import android.content.ContextWrapper
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Real loopback-HTTP verification of [PronunciationPackStore] atomic install, SHA-256 tamper
 * rejection, zero-partial cleanup, and [PronunciationHeadCOnnx] fail-closed verification.
 */
class PronunciationPackStoreUnitTest {
    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun startStaticServer(routes: Map<String, ByteArray>): Pair<ServerSocket, Thread> {
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        val worker = Thread {
            while (!server.isClosed) {
                val sock =
                    try {
                        server.accept()
                    } catch (_: Exception) {
                        break
                    }
                sock.use { client ->
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    val reqLine = reader.readLine() ?: return@use
                    val path = reqLine.split(" ").getOrNull(1) ?: "/"
                    while (true) {
                        val hdr = reader.readLine() ?: break
                        if (hdr.isEmpty()) break
                    }
                    val body = routes[path]
                    val out = client.getOutputStream()
                    if (body != null) {
                        val header =
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Length: ${body.size}\r\n" +
                                "Connection: close\r\n\r\n"
                        out.write(header.toByteArray(Charsets.US_ASCII))
                        out.write(body)
                    } else {
                        out.write(
                            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII)
                        )
                    }
                    out.flush()
                }
            }
        }
        worker.isDaemon = true
        worker.start()
        return server to worker
    }

    @Test
    fun ensureInstalled_verifiesAllThreeSha256AndPublishesAtomically() {
        val dir = Files.createTempDirectory("pron-pack-ok").toFile()
        val modelBytes = ByteArray(1024) { (it * 7 + 3).toByte() }
        val headCBytes = ByteArray(512) { (it * 13 + 5).toByte() }
        val tokBytes = "<blk> 0\na 1\np 2\n".toByteArray(Charsets.UTF_8)
        val spec =
            PronunciationPackStore.UniversalV3Spec(
                dualHeadPath = "model.onnx",
                dualHeadBytes = modelBytes.size.toLong(),
                dualHeadSha256 = sha256Hex(modelBytes),
                headCPath = "headc.onnx",
                headCBytes = headCBytes.size.toLong(),
                headCSha256 = sha256Hex(headCBytes),
                tokensPath = "tokens.txt",
                tokensBytes = tokBytes.size.toLong(),
                tokensSha256 = sha256Hex(tokBytes),
            )
        val (server, _) =
            startStaticServer(
                mapOf(
                    "/pron-v3/model.onnx" to modelBytes,
                    "/pron-v3/headc.onnx" to headCBytes,
                    "/pron-v3/tokens.txt" to tokBytes,
                )
            )
        try {
            assertFalse(PronunciationPackStore.isUniversalV3InstalledInDir(dir, spec))
            val ok = runBlocking {
                PronunciationPackStore.ensureInstalled(
                    dir = dir,
                    baseUrl = "http://127.0.0.1:${server.localPort}/pron-v3",
                    spec = spec,
                    httpClient = OkHttpClient(),
                    allowLoopbackHttp = true,
                )
            }
            assertTrue(ok)
            assertTrue(PronunciationPackStore.isUniversalV3InstalledInDir(dir, spec))
            assertTrue(File(dir, "manifest.json").isFile)
            assertEquals(0, dir.listFiles().orEmpty().count { it.name.endsWith(".partial") })

            val headCPack =
                HeadCPackFiles(
                    id = spec.headCId,
                    modelFile = File(dir, "headc.onnx"),
                    expectedSha256 = spec.headCSha256,
                    expectedBytes = spec.headCBytes,
                )
            assertTrue(PronunciationHeadCOnnx.verifyPackFile(headCPack))
            assertFalse(
                PronunciationHeadCOnnx.verifyPackFile(
                    headCPack.copy(expectedSha256 = "0".repeat(64))
                )
            )
        } finally {
            server.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun ensureInstalled_rejectsOneByteTamperAndLeavesZeroPartialFiles() {
        val dir = Files.createTempDirectory("pron-pack-bad").toFile()
        val modelBytes = ByteArray(1024) { (it + 1).toByte() }
        val headCBytes = ByteArray(512) { (it + 2).toByte() }
        val tamperedHeadC = headCBytes.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
        val tokBytes = "<blk> 0\na 1\n".toByteArray(Charsets.UTF_8)
        val spec =
            PronunciationPackStore.UniversalV3Spec(
                dualHeadPath = "model.onnx",
                dualHeadBytes = modelBytes.size.toLong(),
                dualHeadSha256 = sha256Hex(modelBytes),
                headCPath = "headc.onnx",
                headCBytes = headCBytes.size.toLong(),
                headCSha256 = sha256Hex(headCBytes),
                tokensPath = "tokens.txt",
                tokensBytes = tokBytes.size.toLong(),
                tokensSha256 = sha256Hex(tokBytes),
            )
        val (server, _) =
            startStaticServer(
                mapOf(
                    "/pron-v3/model.onnx" to modelBytes,
                    "/pron-v3/headc.onnx" to tamperedHeadC,
                    "/pron-v3/tokens.txt" to tokBytes,
                )
            )
        try {
            try {
                runBlocking {
                    PronunciationPackStore.ensureInstalled(
                        dir = dir,
                        baseUrl = "http://127.0.0.1:${server.localPort}/pron-v3",
                        spec = spec,
                        httpClient = OkHttpClient(),
                        allowLoopbackHttp = true,
                    )
                }
                fail("Expected ChecksumMismatchException on 1-byte tampered Head-C")
            } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
                // Expected fail-closed rejection
            }
            assertFalse(PronunciationPackStore.isUniversalV3InstalledInDir(dir, spec))
            assertEquals(0, dir.listFiles().orEmpty().count { it.name.endsWith(".partial") })
        } finally {
            server.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun clearForAccountDeletion_deletesDualHeadDirectoryCompletely() {
        val noBackupRoot = Files.createTempDirectory("pron-pack-wipe-nb").toFile()
        val sibling = File(noBackupRoot, "unrelated.keep").apply { writeText("keep") }
        val context =
            object : ContextWrapper(null) {
                override fun getNoBackupFilesDir(): File = noBackupRoot
            }
        val packDir = PronunciationDualHeadOnnx.packDirectory(context)
        val modelBytes = ByteArray(1024) { (it * 3 + 1).toByte() }
        val headCBytes = ByteArray(512) { (it * 5 + 2).toByte() }
        val tokBytes = "<blk> 0\na 1\n".toByteArray(Charsets.UTF_8)
        val spec =
            PronunciationPackStore.UniversalV3Spec(
                dualHeadPath = "model.onnx",
                dualHeadBytes = modelBytes.size.toLong(),
                dualHeadSha256 = sha256Hex(modelBytes),
                headCPath = "headc.onnx",
                headCBytes = headCBytes.size.toLong(),
                headCSha256 = sha256Hex(headCBytes),
                tokensPath = "tokens.txt",
                tokensBytes = tokBytes.size.toLong(),
                tokensSha256 = sha256Hex(tokBytes),
            )
        val (server, _) =
            startStaticServer(
                mapOf(
                    "/pron-v3/model.onnx" to modelBytes,
                    "/pron-v3/headc.onnx" to headCBytes,
                    "/pron-v3/tokens.txt" to tokBytes,
                )
            )
        try {
            val installed = runBlocking {
                PronunciationPackStore.ensureInstalled(
                    dir = packDir,
                    baseUrl = "http://127.0.0.1:${server.localPort}/pron-v3",
                    spec = spec,
                    httpClient = OkHttpClient(),
                    allowLoopbackHttp = true,
                )
            }
            assertTrue(installed)
            assertTrue(PronunciationPackStore.isUniversalV3Installed(context, spec))
            assertTrue(File(packDir, "model.onnx").isFile)
            assertTrue(File(packDir, "headc.onnx").isFile)
            assertTrue(File(packDir, "tokens.txt").isFile)
            assertTrue(File(packDir, "manifest.json").isFile)

            PronunciationPackStore.clearForAccountDeletion(context)

            assertFalse(PronunciationPackStore.isUniversalV3Installed(context, spec))
            assertFalse(
                "Expected no_backup/pronunciation-dualhead/ to be deleted",
                packDir.exists(),
            )
            assertTrue(sibling.isFile)
        } finally {
            server.close()
            noBackupRoot.deleteRecursively()
        }
    }
}
