package com.shreyas.pie.core

import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    @Test
    fun everyCoreCheckPasses() {
        val failures = CoreChecks.run()
        failures.forEach { println("FAILED $it") }
        println("${CoreChecks.all.size - failures.size} of ${CoreChecks.all.size} core checks passed")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
