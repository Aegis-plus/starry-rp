package com.aegisplus.starry.core.testing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GoldenTest {
    @Test
    fun discoversAndChecksCases() {
        val cases = goldenCases()
        assertEquals(listOf("example-echo"), cases.map { it.name })
        val case = cases.single()
        assertTrue(case.input.contains("Hello"))
        // Stand-in for the prompt engine: echo the input text.
        val text = Regex("\"text\":\\s*\"([^\"]*)\"").find(case.input)!!.groupValues[1]
        case.assertMatches(text)
    }
}
