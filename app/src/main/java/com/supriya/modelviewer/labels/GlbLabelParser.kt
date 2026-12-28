package com.supriya.modelviewer.labels

import org.json.JSONException
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A labelled node from the glb: node name (to find it in the scene) and label text. */
data class LabelDef(val nodeName: String, val text: String)

/** Reads part labels from the JSON chunk at the start of a .glb file. */
object GlbLabelParser {

    private const val GLB_MAGIC = 0x46546C67   // "glTF" in little-endian
    private const val CHUNK_JSON = 0x4E4F534A  // "JSON" in little-endian
    private const val HEADER_SIZE = 12
    private const val CHUNK_HEADER_SIZE = 8

    fun parse(bytes: ByteArray): List<LabelDef> {
        if (bytes.size < HEADER_SIZE + CHUNK_HEADER_SIZE) return emptyList()

        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.getInt(0) != GLB_MAGIC) return emptyList()

        val jsonLength = buffer.getInt(HEADER_SIZE)
        val chunkType = buffer.getInt(HEADER_SIZE + 4)
        val jsonStart = HEADER_SIZE + CHUNK_HEADER_SIZE
        if (chunkType != CHUNK_JSON || jsonLength <= 0 || jsonStart + jsonLength > bytes.size) {
            return emptyList()
        }

        return try {
            val json = JSONObject(String(bytes, jsonStart, jsonLength, Charsets.UTF_8))
            val nodes = json.optJSONArray("nodes") ?: return emptyList()
            (0 until nodes.length()).mapNotNull { i ->
                val node = nodes.optJSONObject(i) ?: return@mapNotNull null
                val text = node.optJSONObject("extras")?.optString("prop").orEmpty().trim()
                val name = node.optString("name")
                if (text.isEmpty() || name.isEmpty()) null else LabelDef(name, text)
            }
        } catch (e: JSONException) {
            emptyList() // A broken JSON chunk should not crash the app; the model just has no labels.
        }
    }
}
