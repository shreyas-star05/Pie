package com.shreyas.pie.core

import kotlin.system.exitProcess

/** Runs the core checks without Gradle: kotlinc core/src/main + CoreChecks.kt + this file. */
object LocalChecks {
    @JvmStatic
    fun main(args: Array<String>) {
        val failures = CoreChecks.run()
        failures.forEach { println("FAILED $it") }
        println("${CoreChecks.all.size - failures.size} of ${CoreChecks.all.size} core checks passed")
        if (failures.isNotEmpty()) exitProcess(1)
    }
}
