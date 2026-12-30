package com.example.features.recognition

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class StoredModelState(
    val tfliteFilePath: String? = null,
    val tfliteFileName: String? = null,
    val metaFileName: String? = null,
    val meta: ModelMeta? = null,
    val isReady: Boolean = false,
    val statusNote: String? = null
)

class ModelStorageManager(private val context: Context) {

    private val modelDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    private val tfliteFile: File get() = File(modelDir, "model.tflite")
    private val metaFile: File get() = File(modelDir, "model_meta.json")
    private val infoFile: File get() = File(modelDir, "import_names.txt")

    suspend fun loadStoredState(classifier: TfliteGestureClassifier): StoredModelState =
        withContext(Dispatchers.IO) {
            val hasTflite = tfliteFile.exists() && tfliteFile.length() > 16L
            val hasMeta = metaFile.exists() && metaFile.length() > 2L
            val (tfliteName, metaName) = readSavedNames()

            if (!hasTflite && !hasMeta) {
                classifier.close()
                return@withContext StoredModelState()
            }

            val parsedMeta = if (hasMeta) {
                ModelMetaParser.parse(metaFile.readText(Charsets.UTF_8)).getOrNull()
            } else null

            if (hasTflite && parsedMeta != null) {
                val loadResult = classifier.load(tfliteFile.absolutePath, parsedMeta)
                if (loadResult.isSuccess) {
                    return@withContext StoredModelState(
                        tfliteFilePath = tfliteFile.absolutePath,
                        tfliteFileName = tfliteName ?: "model.tflite",
                        metaFileName = metaName ?: "model_meta.json",
                        meta = parsedMeta,
                        isReady = true,
                        statusNote = null
                    )
                } else {
                    classifier.close()
                    return@withContext StoredModelState(
                        tfliteFilePath = tfliteFile.absolutePath,
                        tfliteFileName = tfliteName ?: "model.tflite",
                        metaFileName = metaName ?: "model_meta.json",
                        meta = parsedMeta,
                        isReady = false,
                        statusNote = loadResult.exceptionOrNull()?.message ?: "Could not load TFLite model."
                    )
                }
            }

            classifier.close()
            val note = when {
                hasTflite && !hasMeta -> "Model file saved. Now select model_meta.json."
                !hasTflite && hasMeta -> "Metadata saved. Now select model.tflite."
                else -> "Metadata file is invalid. Please select model_meta.json again."
            }
            StoredModelState(
                tfliteFilePath = if (hasTflite) tfliteFile.absolutePath else null,
                tfliteFileName = if (hasTflite) (tfliteName ?: "model.tflite") else null,
                metaFileName = if (hasMeta) (metaName ?: "model_meta.json") else null,
                meta = parsedMeta,
                isReady = false,
                statusNote = note
            )
        }

    suspend fun importTfliteUri(uri: Uri, classifier: TfliteGestureClassifier): Result<StoredModelState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = queryDisplayName(uri) ?: "model.tflite"
                val temp = File(modelDir, "model.tflite.tmp")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Could not read selected file.")

                if (temp.length() < 32L) {
                    temp.delete()
                    error("Selected file is too small to be a TFLite model.")
                }
                val header = ByteArray(8)
                temp.inputStream().use { it.read(header) }
                val magic = String(header, 4, 4, Charsets.US_ASCII)
                if (magic != "TFL3") {
                    temp.delete()
                    error("File '$displayName' is not a valid TensorFlow Lite (.tflite) model.")
                }

                if (tfliteFile.exists()) tfliteFile.delete()
                if (!temp.renameTo(tfliteFile)) {
                    temp.copyTo(tfliteFile, overwrite = true)
                    temp.delete()
                }
                val (_, oldMetaName) = readSavedNames()
                writeSavedNames(displayName, oldMetaName)
            }.mapCatching {
                loadStoredState(classifier)
            }
        }

    suspend fun importMetaUri(uri: Uri, classifier: TfliteGestureClassifier): Result<StoredModelState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = queryDisplayName(uri) ?: "model_meta.json"
                val jsonText = context.contentResolver.openInputStream(uri)?.use {
                    it.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Could not read selected metadata file.")

                ModelMetaParser.parse(jsonText).getOrThrow()

                metaFile.writeText(jsonText, Charsets.UTF_8)
                val (oldTfliteName, _) = readSavedNames()
                writeSavedNames(oldTfliteName, displayName)
            }.mapCatching {
                loadStoredState(classifier)
            }
        }

    suspend fun clearModel(classifier: TfliteGestureClassifier): StoredModelState =
        withContext(Dispatchers.IO) {
            classifier.close()
            if (tfliteFile.exists()) tfliteFile.delete()
            if (metaFile.exists()) metaFile.delete()
            if (infoFile.exists()) infoFile.delete()
            StoredModelState()
        }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun readSavedNames(): Pair<String?, String?> {
        if (!infoFile.exists()) return null to null
        val lines = infoFile.readLines(Charsets.UTF_8)
        val tflite = lines.getOrNull(0)?.takeIf { it.isNotBlank() }
        val meta = lines.getOrNull(1)?.takeIf { it.isNotBlank() }
        return tflite to meta
    }

    private fun writeSavedNames(tfliteName: String?, metaName: String?) {
        infoFile.writeText("${tfliteName.orEmpty()}\n${metaName.orEmpty()}", Charsets.UTF_8)
    }
}
