package org.sonora.android.mornye

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

class MornyePackageTest {
    @Test
    fun nativePackageSurvivesRestartAndRespectsDisabledState() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = createTempDirectory(context.cacheDir.toPath(), "provider-test").toFile()
        val sources = File(root, "sources").apply { mkdirs() }
        val data = File(root, "data").apply { mkdirs() }
        val archive = File(root, "fixture.mornye-ext")
        val id = "sonora.fixture"
        val manifest = """
            {"name":"$id","displayName":"Fixture","description":"Offline test","version":"1",
             "type":["download_provider"],
             "qualityOptions":[{"id":"original","kind":"lossless","label":"Original"}]}
        """.trimIndent()
        fun bridge() = MornyeRuntimeBridge(
            sources.path, data.path, android.util.Base64.encodeToString(ByteArray(32), android.util.Base64.NO_WRAP),
            "1", 30000uL
        )
        try {
            ZipOutputStream(archive.outputStream()).use { zip ->
                for ((path, body) in mapOf("manifest.json" to manifest,
                    "index.js" to "registerExtension({download(){return {success:false};}});")) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(body.toByteArray())
                    zip.closeEntry()
                }
            }
            val inspector = MornyeProviderCatalogViewModel()
            assertEquals(id, inspector.inspectPackage(archive, id).first)
            assertThrows(IllegalArgumentException::class.java) { inspector.inspectPackage(archive, "wrong-id") }
            val first = bridge()
            try {
                assertEquals(id, JSONObject(first.installPackage(archive.path)).getString("id"))
            } finally {
                first.shutdown()
            }
            val second = bridge()
            try {
                fun providers() = MornyeProviderCatalogParser.parse(second.downloadProvidersJson(emptyList()))
                val provider = providers().single()
                assertEquals(id, provider.id)
                assertEquals("original", provider.qualityOptions.single().id)
                second.setEnabled(id, false)
                assertTrue(providers().isEmpty())
                second.setEnabled(id, true)
                assertEquals(provider, providers().single())
            } finally {
                second.shutdown()
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
