package com.example.features.recognition

object ModelMetaParser {

    private val VALID_SENSOR_FIELDS = setOf(
        "flex_thumb", "flex_index", "flex_middle", "flex_ring", "flex_little",
        "pitch_deg", "roll_deg", "ax_g", "ay_g", "az_g", "gx_dps", "gy_dps", "gz_dps"
    )

    fun parse(jsonText: String): Result<ModelMeta> = runCatching {
        val root = JsonReader(jsonText).parseValue() as? Map<*, *>
            ?: throw IllegalArgumentException("Metadata root must be a JSON object.")

        val version = (root["version"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "1.0"
        val labelsRaw = root["labels"] as? List<*>
            ?: throw IllegalArgumentException("Missing 'labels' array in model_meta.json.")
        val labels = labelsRaw.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
        if (labels.isEmpty()) {
            throw IllegalArgumentException("'labels' cannot be empty.")
        }

        val windowLength = (root["windowLength"] as? Number)?.toInt()
            ?: throw IllegalArgumentException("Missing 'windowLength' in model_meta.json.")
        if (windowLength <= 0) {
            throw IllegalArgumentException("'windowLength' must be positive.")
        }

        val channelOrderRaw = root["channelOrder"] as? List<*>
            ?: throw IllegalArgumentException("Missing 'channelOrder' array in model_meta.json.")
        val channelOrder = channelOrderRaw.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
        if (channelOrder.isEmpty()) {
            throw IllegalArgumentException("'channelOrder' cannot be empty.")
        }
        for (ch in channelOrder) {
            val valid = (ch.startsWith("L_") || ch.startsWith("R_")) &&
                ch.substring(2) in VALID_SENSOR_FIELDS
            if (!valid) {
                throw IllegalArgumentException("Unsupported channel name '$ch' in channelOrder.")
            }
        }

        val featureNamesRaw = root["featureNames"] as? List<*>
        val featureNames = featureNamesRaw
            ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
            ?.takeIf { it.isNotEmpty() }
            ?: channelOrder

        val inputShapeRaw = root["inputShape"] as? List<*>
            ?: throw IllegalArgumentException("Missing 'inputShape' in model_meta.json.")
        val inputShape = inputShapeRaw.map {
            (it as? Number)?.toInt() ?: throw IllegalArgumentException("Invalid integer in 'inputShape'.")
        }
        val shapeValid = when (inputShape.size) {
            3 -> inputShape[1] == windowLength && inputShape[2] == channelOrder.size
            2 -> inputShape[0] == windowLength && inputShape[1] == channelOrder.size
            else -> false
        }
        if (!shapeValid) {
            throw IllegalArgumentException(
                "inputShape $inputShape does not match windowLength=$windowLength and channels=${channelOrder.size}."
            )
        }

        val unknownThreshold = ((root["unknownThreshold"] as? Number)?.toFloat() ?: 0.80f)
            .coerceIn(0.05f, 0.99f)
        val samplingHz = ((root["samplingHz"] as? Number)?.toInt() ?: 50).coerceIn(1, 200)
        val handsMode = (root["handsMode"] as? String)?.trim()?.lowercase()
            ?.takeIf { it in setOf("both", "left", "right") }
            ?: inferHandsMode(channelOrder)
        val stride = ((root["stride"] as? Number)?.toInt() ?: 12).coerceAtLeast(1)

        val means = (root["channelMeans"] as? List<*>)?.map {
            (it as? Number)?.toFloat() ?: throw IllegalArgumentException("Invalid float in 'channelMeans'.")
        } ?: emptyList()
        if (means.isNotEmpty() && means.size != channelOrder.size) {
            throw IllegalArgumentException(
                "'channelMeans' length (${means.size}) must match channelOrder (${channelOrder.size})."
            )
        }

        val stds = (root["channelStds"] as? List<*>)?.map {
            (it as? Number)?.toFloat() ?: throw IllegalArgumentException("Invalid float in 'channelStds'.")
        } ?: emptyList()
        if (stds.isNotEmpty() && stds.size != channelOrder.size) {
            throw IllegalArgumentException(
                "'channelStds' length (${stds.size}) must match channelOrder (${channelOrder.size})."
            )
        }

        val metricsObj = root["trainingMetrics"] as? Map<*, *>
        val valAcc = (metricsObj?.get("valAccuracy") as? Number)?.toFloat()
        val testAcc = (metricsObj?.get("testAccuracy") as? Number)?.toFloat()

        ModelMeta(
            version = version,
            labels = labels,
            windowLength = windowLength,
            channelOrder = channelOrder,
            featureNames = featureNames,
            inputShape = inputShape,
            unknownThreshold = unknownThreshold,
            samplingHz = samplingHz,
            handsMode = handsMode,
            stride = stride,
            channelMeans = means,
            channelStds = stds,
            valAccuracy = valAcc,
            testAccuracy = testAcc
        )
    }

    private fun inferHandsMode(channels: List<String>): String {
        val hasL = channels.any { it.startsWith("L_") }
        val hasR = channels.any { it.startsWith("R_") }
        return when {
            hasL && hasR -> "both"
            hasL -> "left"
            hasR -> "right"
            else -> "both"
        }
    }

    private class JsonReader(private val text: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON.")
            return when (val ch = text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '$ch' at index $pos.")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at index $pos.")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' after key '$key' at index $pos.")
                }
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("Unterminated JSON object.")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos.")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (pos >= text.length) throw IllegalArgumentException("Unterminated JSON array.")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos.")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) throw IllegalArgumentException("Unterminated escape.")
                        when (val esc = text[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) throw IllegalArgumentException("Invalid unicode escape.")
                                val hex = text.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'.")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string.")
        }

        private fun parseBoolean(): Boolean {
            return if (text.startsWith("true", pos)) {
                pos += 4
                true
            } else if (text.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalArgumentException("Invalid boolean at index $pos.")
            }
        }

        private fun parseNull(): Any? {
            if (text.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid null literal at index $pos.")
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < text.length && text[pos] in "0123456789+-.eE") {
                pos++
            }
            val raw = text.substring(start, pos)
            return if (raw.contains('.') || raw.contains('e') || raw.contains('E')) {
                raw.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number '$raw'.")
            } else {
                raw.toLongOrNull() ?: throw IllegalArgumentException("Invalid integer '$raw'.")
            }
        }

        private fun skipWhitespace() {
            while (pos < text.length && text[pos].isWhitespace()) {
                pos++
            }
        }
    }
}
