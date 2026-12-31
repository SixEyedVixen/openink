package io.github.parthkinkar.openink.model

/** The permanent layer for everything saved before layers existed, or without a known layer. */
const val NOTES_LAYER_ID = "notes"

/** Layer ids are opaque, bounded tokens. Names and list positions are not identities. */
fun isLayerId(id: String): Boolean =
    id.length in 1..128 && id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }

/** A notebook-wide layer; its content stays in the existing page or canvas tile files. */
data class LayerDefinition(
    val id: String,
    val name: String,
    val visible: Boolean = true,
    val locked: Boolean = false,
)

/**
 * Ordered layer definitions for a notebook. Notes cannot be removed. A missing/unknown assignment
 * always resolves to Notes (including content re-saved by an older version of the app).
 */
class LayerRegistry(layers: List<LayerDefinition> = listOf(LayerDefinition(NOTES_LAYER_ID, "Notes"))) {
    val layers: List<LayerDefinition> = layers.toList()
    private val ids: Set<String> = this.layers.mapTo(HashSet()) { it.id }

    init {
        require(this.layers.all { isLayerId(it.id) }) { "Invalid layer id" }
        require(ids.size == this.layers.size) { "Duplicate layer id" }
        require(NOTES_LAYER_ID in ids) { "Missing Notes layer" }
    }

    fun resolve(id: String?): String = if (id != null && id in ids) id else NOTES_LAYER_ID

    override fun equals(other: Any?): Boolean = other is LayerRegistry && layers == other.layers
    override fun hashCode(): Int = layers.hashCode()
}
