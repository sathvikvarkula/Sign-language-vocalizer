package com.example.features.recognition

import com.example.core.models.GloveDataPacket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TfliteGestureClassifier : GestureClassifier {

    private val lock = Any()
    private var interpreter: Interpreter? = null
    private var loadedMeta: ModelMeta? = null

    override val isLoaded: Boolean
        get() = synchronized(lock) { interpreter != null && loadedMeta != null }

    val currentMeta: ModelMeta?
        get() = synchronized(lock) { loadedMeta }

    override suspend fun load(modelPath: String, meta: ModelMeta): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(modelPath)
                if (!file.exists() || file.length() == 0L) {
                    error("Model file does not exist.")
                }

                val options = Interpreter.Options().apply { setNumThreads(2) }
                val newInterpreter = Interpreter(file, options)

                try {
                    val inTensor = newInterpreter.getInputTensor(0)
                    val inShape = inTensor.shape()
                    val expectedChannels = meta.channelOrder.size
                    val shapeMatches = inShape.size == 3 &&
                        inShape[0] == 1 &&
                        inShape[1] == meta.windowLength &&
                        inShape[2] == expectedChannels
                    if (!shapeMatches) {
                        error(
                            "Model input shape ${inShape.contentToString()} does not match metadata [1, ${meta.windowLength}, $expectedChannels]."
                        )
                    }
                    if (inTensor.dataType() != DataType.FLOAT32) {
                        error("Model input type ${inTensor.dataType()} is not FLOAT32.")
                    }

                    val outTensor = newInterpreter.getOutputTensor(0)
                    val outShape = outTensor.shape()
                    val outMatches = outShape.size == 2 &&
                        outShape[0] == 1 &&
                        outShape[1] == meta.labels.size
                    if (!outMatches) {
                        error(
                            "Model output classes (${outShape.lastOrNull() ?: 0}) do not match metadata labels (${meta.labels.size})."
                        )
                    }
                } catch (t: Throwable) {
                    newInterpreter.close()
                    throw t
                }

                synchronized(lock) {
                    interpreter?.close()
                    interpreter = newInterpreter
                    loadedMeta = meta
                }
            }
        }

    override fun classify(windowFrames: List<GloveDataPacket>): ClassificationResult {
        return classifyAligned(windowFrames, windowFrames, thresholdOverride = null)
    }

    fun classifyAligned(
        leftPackets: List<GloveDataPacket>,
        rightPackets: List<GloveDataPacket>,
        thresholdOverride: Float? = null
    ): ClassificationResult {
        val activeInterpreter: Interpreter
        val meta: ModelMeta
        synchronized(lock) {
            activeInterpreter = interpreter
                ?: return ClassificationResult(label = "Unknown", confidence = 0f, isUnknown = true)
            meta = loadedMeta
                ?: return ClassificationResult(label = "Unknown", confidence = 0f, isUnknown = true)
        }

        val normalized = FeatureWindowPreprocessor.buildNormalizedWindow(
            meta = meta,
            leftPackets = leftPackets,
            rightPackets = rightPackets
        ) ?: return ClassificationResult(label = "Unknown", confidence = 0f, isUnknown = true)

        val inputBuffer = ByteBuffer.allocateDirect(normalized.size * 4)
            .order(ByteOrder.nativeOrder())
        inputBuffer.asFloatBuffer().put(normalized)
        inputBuffer.rewind()

        val output = Array(1) { FloatArray(meta.labels.size) }
        synchronized(lock) {
            interpreter?.run(inputBuffer, output)
        }

        val threshold = thresholdOverride ?: meta.unknownThreshold
        return evaluateProbabilities(
            probabilities = output[0],
            labels = meta.labels,
            unknownThreshold = threshold
        )
    }

    override fun close() {
        synchronized(lock) {
            interpreter?.close()
            interpreter = null
            loadedMeta = null
        }
    }

    companion object {
        fun evaluateProbabilities(
            probabilities: FloatArray,
            labels: List<String>,
            unknownThreshold: Float
        ): ClassificationResult {
            if (probabilities.isEmpty() || labels.isEmpty()) {
                return ClassificationResult(label = "Unknown", confidence = 0f, isUnknown = true)
            }
            val pairs = labels.indices
                .take(probabilities.size)
                .map { idx -> ClassProbability(label = labels[idx], probability = probabilities[idx].coerceIn(0f, 1f)) }
                .sortedByDescending { it.probability }

            val top = pairs.firstOrNull()
                ?: return ClassificationResult(label = "Unknown", confidence = 0f, isUnknown = true)

            val isUnknown = top.probability < unknownThreshold
            return ClassificationResult(
                label = if (isUnknown) "Unknown" else top.label,
                confidence = top.probability,
                isUnknown = isUnknown,
                topProbabilities = pairs.take(3)
            )
        }
    }
}
