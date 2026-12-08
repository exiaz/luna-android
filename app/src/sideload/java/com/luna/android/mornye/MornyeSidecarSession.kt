package com.luna.android.mornye

import android.content.Context
import android.util.Base64
import com.luna.android.storage.KeystoreSecretBox
import com.luna.android.storage.SessionVault
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal data class SidecarReply(
    val kind: Int,
    val data: Any? = null,
    val base64: String? = null,
) {
    val ok: Boolean get() = kind == 0 || kind == 2

    fun errorMessage(): String {
        if (ok) return ""
        val obj = data as? JSONObject
        val msg = obj?.optString("message", "")?.takeIf { it.isNotBlank() }
        if (msg != null) return msg
        return (data as? String)?.takeIf { it.isNotBlank() }
            ?: if (kind == -1) "The music engine did not answer." else "The music engine reported an error."
    }

    fun unwrapValue(): Any? {
        if (!ok) return null
        val text = data as? String ?: return data
        val trimmed = text.trimStart()
        if (trimmed.startsWith("{")) {
            return runCatching { JSONObject(text) }.getOrDefault(text)
        }
        if (trimmed.startsWith("[")) {
            return runCatching { JSONArray(text) }.getOrDefault(text)
        }
        return text
    }
}

internal class MornyeSidecarSession private constructor(
    private val process: Process,
    private val writer: BufferedWriter,
    private val scope: CoroutineScope,
    private val onProgressEvent: (JSONObject) -> Unit,
    private val onInboundCall: (method: String, args: JSONObject?) -> Unit,
) {
    private val nextId = AtomicLong(1L)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<SidecarReply>>()
    private val closed = AtomicBoolean(false)
    private val writeLock = Any()

    val isAlive: Boolean get() = !closed.get() && process.isAlive

    init {
        val readerThread = Thread({ readLoop() }, "luna-mornye-reader").apply {
            isDaemon = true
            start()
        }
        Thread({
            runCatching {
                BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { err ->
                    while (err.readLine() != null) {
                        // Drain stderr to prevent pipe buffer deadlock.
                    }
                }
            }
        }, "luna-mornye-stderr").apply {
            isDaemon = true
            start()
        }
        // Keep reference active until process exits.
        readerThread.hashCode()
    }

    private fun readLoop() {
        try {
            BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                while (!closed.get()) {
                    val line = reader.readLine() ?: break
                    handleLine(line)
                }
            }
        } catch (_: Exception) {
        } finally {
            close()
        }
    }

    private fun handleLine(line: String) {
        val obj = runCatching { JSONObject(line) }.getOrNull() ?: return
        val kindAny = obj.opt("kind")
        if (kindAny !is Int) return
        val id = obj.optLong("id", -1L)
        val data = if (obj.has("data") && !obj.isNull("data")) obj.opt("data") else null
        if (id == 0L) {
            when (kindAny) {
                10 -> (data as? JSONObject)?.let { onProgressEvent(it) }
                12 -> (data as? JSONObject)?.let { payload ->
                    val method = payload.optString("method", "")
                    val args = payload.optJSONObject("arguments")
                    if (method.isNotEmpty()) {
                        scope.launch(Dispatchers.IO) { onInboundCall(method, args) }
                    }
                }
            }
            return
        }
        val deferred = pending.remove(id) ?: return
        deferred.complete(SidecarReply(kind = kindAny, data = data, base64 = obj.optString("b64", "").ifEmpty { null }))
    }

    private fun sendJson(obj: JSONObject): Boolean {
        if (closed.get()) return false
        val line = obj.toString()
        synchronized(writeLock) {
            return runCatching {
                writer.write(line)
                writer.newLine()
                writer.flush()
                true
            }.getOrElse {
                close()
                false
            }
        }
    }

    suspend fun call(method: String, args: Any? = null, timeoutMs: Long = 120_000L): SidecarReply {
        if (closed.get()) return SidecarReply(kind = -1)
        val id = nextId.getAndIncrement()
        val deferred = CompletableDeferred<SidecarReply>()
        pending[id] = deferred
        val req = JSONObject().apply {
            put("op", "call")
            put("id", id)
            put("method", method)
            if (args != null) put("args", args)
        }
        val writeCompleted = AtomicBoolean(false)
        val sendJob = scope.launch(Dispatchers.IO) {
            val sent = sendJson(req)
            writeCompleted.set(true)
            if (!sent) {
                pending.remove(id)
                deferred.complete(SidecarReply(kind = -1))
            }
        }
        val result = try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            pending.remove(id)
            sendJob.cancel()
            if (writeCompleted.get()) {
                scope.launch(Dispatchers.IO) {
                    sendJson(JSONObject().apply {
                        put("op", "cancel")
                        put("id", id)
                    })
                }
            } else {
                close()
            }
            throw cancelled
        }
        if (result == null) {
            pending.remove(id)
            sendJob.cancel()
            if (writeCompleted.get()) {
                scope.launch(Dispatchers.IO) {
                    sendJson(JSONObject().apply {
                        put("op", "cancel")
                        put("id", id)
                    })
                }
            } else {
                close()
            }
            return SidecarReply(kind = -1)
        }
        return result
    }

    fun subscribe(kind: Int) {
        sendJson(JSONObject().apply {
            put("op", "subscribe")
            put("kind", kind)
        })
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { writer.close() }
        if (process.isAlive) {
            process.destroy()
            runCatching {
                if (!process.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly()
                }
            }
        }
        val entries = pending.entries.toList()
        pending.clear()
        for (entry in entries) {
            entry.value.complete(SidecarReply(kind = -1))
        }
    }

    companion object {
        private const val MORNYE_RUNTIME_VERSION = "5.5.1"

        fun binaryFile(context: Context): File =
            File(context.applicationInfo.nativeLibraryDir, "libluna_mornye.so")

        fun isBinaryAvailable(context: Context): Boolean = binaryFile(context).let { it.isFile && it.canExecute() }

        fun supportDir(context: Context): File =
            File(context.noBackupFilesDir, "mornye").apply { mkdirs() }

        fun extensionsDir(context: Context): File =
            File(supportDir(context), "extensions").apply { mkdirs() }

        fun extensionDataDir(context: Context): File =
            File(supportDir(context), "extension_data").apply { mkdirs() }

        fun repoCacheDir(context: Context): File =
            File(context.cacheDir, "mornye-repo").apply { mkdirs() }

        fun stagingRootDir(context: Context): File =
            File(context.cacheDir, "mornye-staging").apply { mkdirs() }

        fun tempDir(context: Context): File =
            File(context.cacheDir, "mornye-tmp").apply { mkdirs() }

        private fun getOrCreateMasterKey(context: Context): String {
            val vault = SessionVault(
                context.getSharedPreferences("luna_mornye_vault", Context.MODE_PRIVATE),
                KeystoreSecretBox(),
            )
            // Do not swallow transient Keystore exceptions: only create a new key if missing/corrupt (null).
            val stored = vault.load("master_key")
            if (!stored.isNullOrBlank()) {
                val raw = runCatching { Base64.decode(stored, Base64.NO_WRAP) }.getOrNull()
                if (raw != null && raw.size == 32) return stored
            }
            val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val key = Base64.encodeToString(raw, Base64.NO_WRAP)
            vault.save("master_key", key)
            return key
        }

        internal fun resolveFfmpegPaths(context: Context): Triple<String, String, String?> {
            runCatching {
                com.yausername.youtubedl_android.YoutubeDL.getInstance().init(context)
                com.yausername.ffmpeg.FFmpeg.getInstance().init(context)
            }
                .onFailure { android.util.Log.w("MornyeAudio", "FFmpeg setup failed: ${it.javaClass.simpleName}") }
            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
            // Android executes these from nativeLibraryDir. The archive contains their shared libraries.
            val ffmpeg = File(nativeLibDir, "libffmpeg.so").takeIf { it.isFile && it.canExecute() }
            val ffprobe = File(nativeLibDir, "libffprobe.so").takeIf { it.isFile && it.canExecute() }
            // FFmpeg also links libraries packaged with Python, including libc++ and Expat.
            val libraryPath = listOf(File(packages, "python/usr/lib"), File(packages, "ffmpeg/usr/lib"))
                .filter { it.isDirectory }.joinToString(":") { it.absolutePath }.ifEmpty { null }
            return Triple(ffmpeg?.absolutePath.orEmpty(), ffprobe?.absolutePath.orEmpty(), libraryPath)
        }

        suspend fun start(
            context: Context,
            scope: CoroutineScope,
            onProgressEvent: (JSONObject) -> Unit,
            onInboundCall: (method: String, args: JSONObject?) -> Unit,
        ): Result<MornyeSidecarSession> {
            val bin = binaryFile(context)
            if (!bin.isFile) {
                return Result.failure(IllegalStateException("Mornye sidecar binary not found."))
            }
            val support = supportDir(context)
            val extDir = extensionsDir(context)
            val dataDir = extensionDataDir(context)
            val stagingRoot = stagingRootDir(context)
            val tmpDir = tempDir(context)
            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            val (ffmpegPath, ffprobePath, ffmpegLibraryPath) = resolveFfmpegPaths(context)

            val pb = ProcessBuilder(bin.absolutePath, "rpc").apply {
                directory(support)
                environment()["LD_LIBRARY_PATH"] = listOfNotNull(
                    nativeLibDir,
                    ffmpegLibraryPath,
                    System.getenv("LD_LIBRARY_PATH"),
                ).joinToString(":")
                environment()["TMPDIR"] = tmpDir.absolutePath
            }
            val proc = runCatching { pb.start() }.getOrElse { return Result.failure(it) }
            val writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))
            val session = MornyeSidecarSession(proc, writer, scope, onProgressEvent, onInboundCall)
            try {
                val initConfig = JSONObject().apply {
                    put("app_support_dir", support.absolutePath)
                    put("documents_dir", stagingRoot.absolutePath)
                    put("temp_dir", tmpDir.absolutePath)
                    put("ffmpeg_path", ffmpegPath)
                    put("ffprobe_path", ffprobePath)
                    put("app_version", MORNYE_RUNTIME_VERSION)
                }
                val initSent = session.sendJson(JSONObject().apply {
                    put("op", "init")
                    put("config", initConfig)
                })
                if (!initSent) {
                    session.close()
                    return Result.failure(IllegalStateException("Failed to initialize Mornye sidecar."))
                }

                val masterKey = getOrCreateMasterKey(context)
                val extInitArgs = JSONObject().apply {
                    put("extensions_dir", extDir.absolutePath)
                    put("data_dir", dataDir.absolutePath)
                    put("master_key", masterKey)
                    put("lyrics_providers_json", "[]")
                    put("lyrics_options_json", "{}")
                    put("allowed_directories", JSONArray().put(stagingRoot.canonicalPath))
                }
                val initReply = session.call("initExtensionSystem", extInitArgs, timeoutMs = 30_000L)
                if (!initReply.ok) {
                    val msg = initReply.errorMessage()
                    session.close()
                    return Result.failure(IllegalStateException(msg))
                }

                session.call("loadExtensionsFromDir", JSONObject().apply {
                    put("dir_path", extDir.absolutePath)
                }, timeoutMs = 30_000L)

                session.call("initExtensionRepo", JSONObject().apply {
                    put("cache_dir", repoCacheDir(context).absolutePath)
                }, timeoutMs = 15_000L)

                session.subscribe(10)
                return Result.success(session)
            } catch (t: Throwable) {
                session.close()
                if (t is kotlinx.coroutines.CancellationException) throw t
                return Result.failure(t)
            }
        }
    }
}
