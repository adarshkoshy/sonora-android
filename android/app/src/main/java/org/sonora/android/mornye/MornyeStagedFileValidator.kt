package org.sonora.android.mornye

import java.io.File
import java.io.IOException

/**
 * Validates native-provider output before it can be copied into shared MediaStore storage.
 * Canonical paths prevent traversal and symlink escapes from the app-owned staging root.
 */
internal object MornyeStagedFileValidator {
    @Throws(IOException::class, IllegalArgumentException::class)
    fun validate(root: File, path: String): File {
        val canonicalRoot = root.canonicalFile
        val candidate = File(path).canonicalFile
        require(candidate.toPath().startsWith(canonicalRoot.toPath())) {
            "Download output escaped app staging"
        }
        require(candidate.isFile && candidate.length() > 0L) {
            "Download output is missing or empty"
        }
        return candidate
    }
}
