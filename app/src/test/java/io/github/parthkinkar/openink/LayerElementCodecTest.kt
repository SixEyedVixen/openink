package io.github.parthkinkar.openink

import io.github.parthkinkar.openink.audio.InkMark
import io.github.parthkinkar.openink.canvas.OwnFonts
import io.github.parthkinkar.openink.model.Element
import io.github.parthkinkar.openink.model.ImageElement
import io.github.parthkinkar.openink.model.LinkBox
import io.github.parthkinkar.openink.model.LinkMarkElement
import io.github.parthkinkar.openink.model.NOTES_LAYER_ID
import io.github.parthkinkar.openink.model.PassageLink
import io.github.parthkinkar.openink.model.PdfPageElement
import io.github.parthkinkar.openink.model.ShapeElement
import io.github.parthkinkar.openink.model.ShapeKind
import io.github.parthkinkar.openink.model.StickyElement
import io.github.parthkinkar.openink.model.TableCell
import io.github.parthkinkar.openink.model.TableElement
import io.github.parthkinkar.openink.model.TapeElement
import io.github.parthkinkar.openink.model.TapePattern
import io.github.parthkinkar.openink.model.TaskMarkElement
import io.github.parthkinkar.openink.model.TextElement
import io.github.parthkinkar.openink.storage.ElementCodec
import io.github.parthkinkar.openink.storage.StickyInkSidecar
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LayerElementCodecTest {
    private val layer = "revision_1-23"
    private val black = 0xFF1B1B1F.toInt()
    private val yellow = 0xFFF2C94C.toInt()
    private val sticky = StickyElement(
        "sticky", 80f, 90f, 120f, 100f, 0f, "Revision note", 15f, black, yellow,
        baseHeight = 80f, bold = true, underline = true, align = "CENTER", valign = "BOTTOM",
        createdAt = 12345L, link = PassageLink("p1", listOf(LinkBox(1f, 2f, 30f, 40f)), "Linked passage"),
        writeMode = true,
    )
    private val shape = ShapeElement(
        "shape", 80f, 90f, 120f, 100f, 30f, ShapeKind.RECTANGLE, black, 3f, yellow,
        lineStyle = "DASHED", points = listOf(0f, 0.5f, -0.5f, 0f), mirrored = true,
        cornerRadius = 4f, byPen = true, moment = InkMark("recording-1", 1234L),
    )
    private val objects: List<Element> = listOf(
        ImageElement("image", 80f, 90f, 120f, 100f, 30f, "photo.jpg", 2f, black, 4f, 0.75f,
            0.125f, 0.25f, 0.875f, 0.75f, mirrored = true),
        TextElement("text", 80f, 90f, 120f, 100f, 30f, "Month notes", 14f, black, OwnFonts.key("a".repeat(32)),
            bold = true, italic = true, underline = true, strike = true, align = "JUSTIFY", backgroundArgb = yellow,
            lineSpacing = 1.5f, wordSpacing = 0.25f, letterSpacing = -0.05f, snap = true, lineHeight = 48f),
        shape,
        TapeElement("tape", 80f, 90f, 120f, 100f, 30f, yellow, TapePattern.STRIPES),
        sticky,
        TableElement("table", 80f, 90f, 120f, 100f, 30f, listOf(1f), listOf(1f),
            listOf(TableCell("Cell", yellow, black, true, "CENTER", 18f, "SERIF", true, true, true)),
            headerRow = false, headerColumn = true, borderWidth = 2f, borderArgb = black,
            outerBorderWidth = 3f, fillArgb = yellow, fontSize = 14f, textArgb = black, font = "SERIF"),
        PdfPageElement("pdf", 80f, 90f, 120f, 100f, 30f, "source.pdf", 3),
        TaskMarkElement("task", 80f, 90f, 120f, 100f, 30f, "task-1", 14f),
        LinkMarkElement("badge", 80f, 90f, 120f, 100f, 30f, "n1", "p1", 14f,
            targetY = 50f, targetX = -20f, targetZoom = 1.5f, members = listOf("shape", "text"), room = 10f),
    )

    // Structural comparison, using only Android-compatible org.json APIs.
    private fun assertJsonEquals(expected: Any?, actual: Any?) {
        when (expected) {
            is JSONObject -> {
                assertTrue(actual is JSONObject)
                actual as JSONObject
                val keys = expected.keys().asSequence().toSet()
                assertEquals(keys, actual.keys().asSequence().toSet())
                for (key in keys) assertJsonEquals(expected.get(key), actual.get(key))
            }
            is JSONArray -> {
                assertTrue(actual is JSONArray)
                actual as JSONArray
                assertEquals(expected.length(), actual.length())
                for (i in 0 until expected.length()) assertJsonEquals(expected.get(i), actual.get(i))
            }
            else -> assertEquals(expected, actual)
        }
    }

    @Test fun allNineTypesRoundTripWithDefaultAndOptionalMembership() {
        val defaultJson = ElementCodec.encode(objects)
        val defaultRecords = JSONObject(defaultJson).getJSONArray("elements")
        assertEquals(9, defaultRecords.length())
        assertEquals(1, JSONObject(defaultJson).getInt("version"))
        for (i in objects.indices) assertFalse(defaultRecords.getJSONObject(i).has("layerId"))
        assertEquals(objects, ElementCodec.decode(defaultJson))

        val layered = objects.map { it.withLayer(layer) }
        val encoded = ElementCodec.encode(layered)
        val records = JSONObject(encoded).getJSONArray("elements")
        for (i in layered.indices) {
            // Layer is the only new field in the serialized object.
            assertEquals(layer, records.getJSONObject(i).getString("layerId"))
            records.getJSONObject(i).remove("layerId")
            assertJsonEquals(defaultRecords.getJSONObject(i), records.getJSONObject(i))
        }
        val decoded = ElementCodec.decode(encoded)
        assertEquals(layered, decoded)
        assertEquals(defaultJson, ElementCodec.encode(decoded.map { it.withLayer(NOTES_LAYER_ID) }))
    }

    @Test fun customFontAndTypographySurviveLayerReassignmentAndScaling() {
        val text = objects.filterIsInstance<TextElement>().single()
        val onLayer = text.withLayer(layer) as TextElement
        val json = ElementCodec.encode(listOf(onLayer))
        assertEquals(onLayer, ElementCodec.decode(json).single())

        val legacy = JSONObject(json)
        legacy.getJSONArray("elements").getJSONObject(0).remove("layerId")
        assertEquals(text, ElementCodec.decode(legacy.toString()).single())

        val scaled = onLayer.placed(100f, 110f, 240f, 200f, 0f) as TextElement
        assertEquals(onLayer.copy(cx = 100f, cy = 110f, width = 240f, height = 200f, rotation = 0f,
            lineHeight = 96f, fontSize = 28f), scaled)
        assertEquals(scaled, ElementCodec.decode(ElementCodec.encode(listOf(scaled))).single())
        assertEquals(text, onLayer.withLayer(NOTES_LAYER_ID))
    }

    @Test fun oldPlainTextKeepsDefaultFieldsAbsent() {
        val legacy = """{"version":1,"elements":[{"id":"old","type":"text","cx":80,"cy":90,"w":120,"h":100,"text":"Hello","fontSize":14,"color":0}]}"""
        val text = ElementCodec.decode(legacy).single() as TextElement
        assertEquals(TextElement("old", 80f, 90f, 120f, 100f, 0f, "Hello", 14f, 0), text)
        val record = JSONObject(ElementCodec.encode(listOf(text))).getJSONArray("elements").getJSONObject(0)
        for (key in listOf("lineSpacing", "wordSpacing", "letterSpacing", "snap", "lineHeight", "layerId"))
            assertFalse(record.has(key))
    }

    @Test fun invalidMetadataFallsBackWithoutLosingAnyObjectFields() {
        val original = ElementCodec.encode(objects)
        val invalid: List<Any> = listOf(
            JSONObject.NULL, 42, true, JSONArray(), JSONObject(), "", "a/b", "..", "a b",
            "line\nbreak", "notes!", "देवनागरी", "a".repeat(129),
        )
        for (value in invalid) {
            val json = JSONObject(original)
            val rows = json.getJSONArray("elements")
            for (i in 0 until rows.length()) rows.getJSONObject(i).put("layerId", value)
            val decoded = ElementCodec.decode(json.toString())
            assertEquals(value.toString(), objects, decoded)
            assertEquals(original, ElementCodec.encode(decoded))
        }
        // An unknown *syntactically valid* ID is retained by the codec, which has no notebook
        // context. NotebookStore resolves it to Notes against the specific notebook registry.
        val foreign = objects.first().withLayer("foreign-99")
        assertEquals(foreign, ElementCodec.decode(ElementCodec.encode(listOf(foreign))).single())
    }

    @Test fun membershipSurvivesPlacementAndImmutableReassignment() {
        for (objectOnNotes in objects) {
            assertEquals(NOTES_LAYER_ID, objectOnNotes.layerId)
            assertSame(objectOnNotes, objectOnNotes.withLayer(NOTES_LAYER_ID))
            val movedLayer = objectOnNotes.withLayer(layer)
            assertEquals(layer, movedLayer.layerId)
            assertEquals(objectOnNotes.id, movedLayer.id)
            assertSame(movedLayer, movedLayer.withLayer(layer))
            assertEquals(objectOnNotes, movedLayer.withLayer(NOTES_LAYER_ID))
            assertEquals(objectOnNotes, movedLayer.withLayer("invalid/ID"))
            val moved = movedLayer.placed(140f, 150f, 180f, 200f, 0f)
            assertEquals(layer, moved.layerId)
            assertEquals(movedLayer.id, moved.id)
            assertEquals(objectOnNotes.placed(140f, 150f, 180f, 200f, 0f), moved.withLayer(NOTES_LAYER_ID))
            assertEquals(NOTES_LAYER_ID, objectOnNotes.layerId)
        }
        val held = shape.withLayer(layer).placed(12f, 23f, 48f, 60f, 0f) as ShapeElement
        assertTrue(held.byPen)
        assertEquals(shape.moment, held.moment)
    }

    @Test fun foldedStickyKeepsLayerAndSidecarBytes() {
        val root = Files.createTempDirectory("sticky-layer").toFile()
        try {
            // Empty authoritative strokes exercise the sidecar header/checksum without JNI ink.
            val onNotes = sticky.copy(inkBaseWidth = 120f).fold()
            StickyInkSidecar.save(root, listOf(onNotes))
            val file = File(root, "notes/${sticky.id}.ink")
            val before = file.readBytes()
            val onLayer = onNotes.withLayer(layer) as StickyElement
            StickyInkSidecar.save(root, listOf(onLayer))
            assertArrayEquals(before, file.readBytes())
            val encoded = ElementCodec.encode(listOf(onLayer))
            val json = JSONObject(encoded).getJSONArray("elements").getJSONObject(0)
            assertEquals(layer, json.getString("layerId"))
            assertTrue(json.getBoolean("folded"))
            assertFalse(json.has("ink"))
            assertFalse(json.has("inkBaseWidth"))
            val merged = StickyInkSidecar.merge(root, ElementCodec.decode(encoded)).single() as StickyElement
            assertEquals(onLayer, merged)
            assertEquals(layer, merged.opened().layerId)
            assertEquals(layer, merged.opened().placed(80f, 90f, 120f, 100f, 0f).fold().layerId)
            assertEquals(120f, merged.inkBaseWidth, 0f)
            assertArrayEquals(before, file.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }
}
