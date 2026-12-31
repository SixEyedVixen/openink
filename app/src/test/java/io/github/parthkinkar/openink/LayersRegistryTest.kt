package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.model.LayerDefinition
import io.github.parthkinkar.openink.model.LayerRegistry
import io.github.parthkinkar.openink.model.NOTES_LAYER_ID
import io.github.parthkinkar.openink.model.isLayerId
import io.github.parthkinkar.openink.storage.LayerStore
import io.github.parthkinkar.openink.storage.NotebookZip
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LayersRegistryTest {
    private val notes = LayerDefinition(NOTES_LAYER_ID, "Notes")

    private fun withDir(test: (File) -> Unit) {
        val dir = kotlin.io.path.createTempDirectory("openink-layers").toFile()
        try { test(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun legacyNotebookHasNotesWithoutNewFiles() = withDir { dir ->
        val old = File(dir, "notebook.json")
        old.writeText("""{"version":3,"pages":[]}""")
        assertEquals(LayerRegistry(), LayerStore.read(dir))
        assertEquals(NOTES_LAYER_ID, LayerStore.read(dir).resolve(null))
        assertEquals(NOTES_LAYER_ID, LayerStore.read(dir).resolve("no-longer-known"))
        LayerStore.write(dir, LayerRegistry())
        assertFalse(File(dir, LayerStore.FILE_NAME).exists())
        assertEquals("""{"version":3,"pages":[]}""", old.readText())
    }

    @Test fun orderIdentityAndStatesSurviveRoundTrip() = withDir { dir ->
        val corrections = LayerDefinition("corrections", "Corrections", visible = false, locked = true)
        val answers = LayerDefinition("answers", "Corrections") // Names need not be unique.
        val registry = LayerRegistry(listOf(answers, notes, corrections))
        LayerStore.write(dir, registry)
        val reopened = LayerStore.read(dir)
        assertEquals(registry, reopened)
        assertEquals("corrections", reopened.resolve("corrections"))
        assertEquals(NOTES_LAYER_ID, reopened.resolve("Corrections"))
        assertFalse(File(dir, LayerStore.FILE_NAME + ".tmp").exists())
        LayerStore.write(dir, LayerRegistry(listOf(notes, corrections.copy(name = "Marking"))))
        val renamed = LayerStore.read(dir)
        assertEquals("corrections", renamed.resolve("corrections"))
        assertEquals("Marking", renamed.layers[1].name)
    }

    @Test fun aSoleNotesDefinitionWithDifferentStateIsNotOmitted() = withDir { dir ->
        for (layer in listOf(
            notes.copy(name = "My notes"),
            notes.copy(visible = false),
            notes.copy(locked = true),
        )) {
            LayerStore.write(dir, LayerRegistry(listOf(layer)))
            assertTrue(File(dir, LayerStore.FILE_NAME).exists())
            assertEquals(listOf(layer), LayerStore.read(dir).layers)
        }
        LayerStore.write(dir, LayerRegistry())
        assertFalse(File(dir, LayerStore.FILE_NAME).exists())
        assertEquals(LayerRegistry(), LayerStore.read(dir))
    }

    @Test fun malformedLayerEntriesKeepValidIdsAndUseSafeDefaults() = withDir { dir ->
        val file = File(dir, LayerStore.FILE_NAME)
        file.writeText("""{"version":1,"layers":[null,1,{},{"id":4,"name":"Not a string id"},
            {"id":"../bad","name":"Bad"},{"id":"bad id"},{"id":"","name":"Bad"},
            {"id":"x","name":7,"visible":"false","locked":"true"},
            {"id":"x","name":"duplicate"},{"id":"ok","name":"Fine","visible":false,"locked":true}]}""")
        val loaded = LayerStore.read(dir)
        assertEquals(listOf(notes, LayerDefinition("x", "x"),
            LayerDefinition("ok", "Fine", visible = false, locked = true)), loaded.layers)
        assertEquals("x", loaded.resolve("x"))
        assertEquals(NOTES_LAYER_ID, loaded.resolve("../bad"))
        assertEquals(NOTES_LAYER_ID, loaded.resolve("4"))
    }

    @Test fun missingAndBrokenRegistryDoNotPreventReadingNotes() = withDir { dir ->
        val file = File(dir, LayerStore.FILE_NAME)
        for (broken in listOf("", "{", "[]", """{"layers":{}}""", """{"layers":[]}""")) {
            file.writeText(broken)
            assertEquals(LayerRegistry(), LayerStore.read(dir))
        }
        file.writeText("""{"layers":[{"id":"notes","name":"Notes","visible":false},{"id":"notes","name":"duplicate"}]}""")
        assertEquals(listOf(notes.copy(visible = false)), LayerStore.read(dir).layers)
    }

    @Test fun idsAreBoundedOpaqueTokensAndRegistryRejectsInvalidDefinitions() {
        assertTrue(isLayerId("x".repeat(128)))
        assertTrue(isLayerId("A_4-7z"))
        for (bad in listOf("", "x".repeat(129), "../foo", "space here", "é", "x/y", "a\n")) {
            assertFalse(isLayerId(bad))
        }
        for (invalid in listOf(emptyList(), listOf(notes, notes), listOf(notes, LayerDefinition("bad id", "Bad")))) {
            assertThrows(IllegalArgumentException::class.java) { LayerRegistry(invalid) }
        }
        val input = mutableListOf(notes)
        val registry = LayerRegistry(input)
        input.clear()
        assertEquals(listOf(notes), registry.layers)
    }

    @Test fun nativeNotebookZipRetainsDefinitionsIncludingHiddenAndLockedLayers() = withDir { dir ->
        val original = File(dir, "original").apply { mkdirs() }
        val imported = File(dir, "imported")
        val zip = File(dir, "backup.openink")
        val registry = LayerRegistry(listOf(notes, LayerDefinition("hidden", "Hidden", visible = false, locked = true)))
        LayerStore.write(original, registry)
        File(original, "notebook.json").writeText("""{"version":3}""")
        NotebookZip.zip(original, zip)
        NotebookZip.unzip(zip, imported)
        assertEquals(registry, LayerStore.read(imported))
        assertEquals("""{"version":3}""", File(imported, "notebook.json").readText())
    }
}
