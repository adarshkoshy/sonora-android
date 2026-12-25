package org.sonora.android.mornye

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class MornyeStagedFileValidatorTest {
    @Test
    fun acceptsNonEmptyFileInsideStagingRoot() {
        val root = Files.createTempDirectory("sonora-staging").toFile()
        try {
            val output = File(root, "track.flac").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertEquals(output.canonicalFile, MornyeStagedFileValidator.validate(root, output.path))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsPathTraversalOutsideStagingRoot() {
        val parent = Files.createTempDirectory("sonora-staging-parent").toFile()
        val root = File(parent, "staging").apply { mkdirs() }
        val outside = File(parent, "escape.mp3").apply { writeBytes(byteArrayOf(1)) }
        try {
            assertThrows(IllegalArgumentException::class.java) {
                MornyeStagedFileValidator.validate(root, outside.path)
            }
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun rejectsEmptyFiles() {
        val root = Files.createTempDirectory("sonora-staging-empty").toFile()
        try {
            val output = File(root, "empty.mp3").apply { createNewFile() }
            assertThrows(IllegalArgumentException::class.java) {
                MornyeStagedFileValidator.validate(root, output.path)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsMissingOutput() {
        val root = Files.createTempDirectory("sonora-staging-missing").toFile()
        try {
            assertThrows(IllegalArgumentException::class.java) {
                MornyeStagedFileValidator.validate(root, File(root, "missing.mp3").path)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsSymlinkThatEscapesStagingRoot() {
        val parent = Files.createTempDirectory("sonora-staging-symlink").toFile()
        val root = File(parent, "staging").apply { mkdirs() }
        val outside = File(parent, "outside.flac").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        val link = File(root, "linked.flac")
        try {
            Files.createSymbolicLink(link.toPath(), outside.toPath())
            assertThrows(IllegalArgumentException::class.java) {
                MornyeStagedFileValidator.validate(root, link.path)
            }
        } finally {
            parent.deleteRecursively()
        }
    }
    @Test
    fun sanitizesProviderFilenameAndPreservesAudioExtension() {
        val name = MornyeStagedFileValidator.safeDisplayName(
            requestedName = "../../Music\\track.flac",
            title = "Track",
            extension = "flac",
        )
        assertFalse(name.contains('/'))
        assertFalse(name.contains('\\'))
        assertTrue(name.endsWith(".flac"))
    }

    @Test
    fun appendsStagedExtensionWhenProviderNameHasNone() {
        assertEquals(
            "Track Name.m4a",
            MornyeStagedFileValidator.safeDisplayName("Track Name", "ignored", "m4a"),
        )
    }

    @Test
    fun stagedAudioExtensionReplacesConflictingProviderSuffix() {
        assertEquals(
            "Track Name.flac",
            MornyeStagedFileValidator.safeDisplayName("Track Name.mp3", "ignored", "flac"),
        )
    }

}
