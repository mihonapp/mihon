package mihon.core.translation

import java.io.File

/**
 * How many threads to run models on. Models wait for their slowest thread, so slow cores would hold the fast ones up.
 */
internal val fastCoreCount: Int by lazy {
    val speeds = generateSequence(0) { it + 1 }
        .map { File("/sys/devices/system/cpu/cpu$it/cpu_capacity") }
        .takeWhile { it.canRead() }
        .map { it.readText().trim().toInt() }
        .toList()
    fastCoreCount(speeds, Runtime.getRuntime().availableProcessors())
}

/** Counts by the relative [speeds] of the cores, which are empty when all [coreCount] of them are equally fast. */
internal fun fastCoreCount(speeds: List<Int>, coreCount: Int): Int {
    val fastest = speeds.maxOrNull() ?: return coreCount.coerceAtMost(MAX_THREAD_COUNT)
    return speeds.count { it * 2 >= fastest }.coerceIn(minOf(coreCount, 2), MAX_THREAD_COUNT)
}

/** Whether there are instructions that multiply several numbers at once, which about every processor since 2018 has. */
internal fun canMultiplyFast(): Boolean {
    return File("/proc/cpuinfo").readLines()
        .filter { it.startsWith("Features") }
        .all { "asimddp" in it.split(' ') }
}

/** More gets the device hot without being much faster. */
private const val MAX_THREAD_COUNT = 4
