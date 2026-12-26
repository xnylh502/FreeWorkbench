package com.freeworkbench.app.data.storage

import android.content.Context
import com.freeworkbench.app.data.model.WorkbenchSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class WorkbenchRepository(private val context: Context) {

    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
        isLenient = true
    }

    private val stateFile: File
        get() = File(context.filesDir, "workbench_state_v1.json")

    val mediaDir: File
        get() = File(context.filesDir, "media").apply { mkdirs() }

    suspend fun load(): WorkbenchSnapshot = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = stateFile
            if (!file.exists()) return@withLock WorkbenchSnapshot()
            runCatching {
                json.decodeFromString<WorkbenchSnapshot>(file.readText(Charsets.UTF_8))
            }.getOrElse {
                WorkbenchSnapshot()
            }
        }
    }

    suspend fun save(snapshot: WorkbenchSnapshot) = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val tmp = File(context.filesDir, "workbench_state_v1.json.tmp")
                tmp.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
                if (!tmp.renameTo(stateFile)) {
                    tmp.copyTo(stateFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    fun encodeSnapshot(snapshot: WorkbenchSnapshot): String = json.encodeToString(snapshot)

    fun decodeSnapshot(rawJson: String): Result<WorkbenchSnapshot> = runCatching {
        json.decodeFromString<WorkbenchSnapshot>(rawJson)
    }

    fun newMediaFile(prefix: String, extension: String): File {
        val safeExt = extension.trimStart('.').ifBlank { "bin" }
        return File(mediaDir, "${prefix}_${System.currentTimeMillis()}_${(1000..9999).random()}.$safeExt")
    }
}
