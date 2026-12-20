package com.aegisplus.starry.core.testing

import java.io.File
import kotlin.test.assertEquals
import kotlin.test.fail

/**
 * Golden tests compare Starry's output with output recorded from real SillyTavern.
 *
 * Layout (under a test resources root):
 * ```
 * golden/<case-name>/input.json      what goes into the engine
 * golden/<case-name>/expected.<ext>  what SillyTavern produced
 * golden/<case-name>/README.md       optional: ST version, how it was recorded
 * ```
 * Run with `-Dstarry.updateGolden=true` to rewrite expected files from current output
 * (only when re-recording; review the diff before committing).
 */
data class GoldenCase(val name: String, val dir: File) {
    val input: String get() = File(dir, "input.json").readText()

    fun expectedFile(extension: String) = File(dir, "expected.$extension")

    /** Asserts [actual] equals the expected file, normalising line endings. */
    fun assertMatches(actual: String, extension: String = "txt") {
        val file = expectedFile(extension)
        if (System.getProperty(UPDATE_PROPERTY) == "true") {
            file.writeText(actual)
            return
        }
        if (!file.exists()) fail("Golden case '$name' has no ${file.name}")
        assertEquals(file.readText().normalize(), actual.normalize(), "Golden case '$name' differs")
    }

    private fun String.normalize() = replace("\r\n", "\n").trimEnd()

    companion object {
        const val UPDATE_PROPERTY = "starry.updateGolden"
    }
}

/** All cases under the `golden/` folder of the test classpath (or [root]). */
fun goldenCases(root: File = defaultGoldenRoot()): List<GoldenCase> =
    root.listFiles { f -> f.isDirectory && File(f, "input.json").exists() }
        .orEmpty()
        .sortedBy { it.name }
        .map { GoldenCase(it.name, it) }

private fun defaultGoldenRoot(): File {
    val url = Thread.currentThread().contextClassLoader.getResource("golden")
        ?: error("No 'golden' folder on the test classpath")
    return File(url.toURI())
}
