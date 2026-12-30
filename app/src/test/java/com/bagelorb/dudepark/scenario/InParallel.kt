package com.bagelorb.dudepark.scenario

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.ForkJoinWorkerThread

/**
 * What [transform] makes of each, in order, on threads of its own. A parallel stream won't do: the segmentation uses one too, and while a
 * pool thread waits for that it can begin another item in the middle of the first. The looks for park pins that nobody waits for are then
 * put off until the first item goes on, so the second sees no pins.
 */
fun <T, R> List<T>.inParallel(transform: (T) -> R): List<R> {
    val threads = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())
    return try {
        threads.invokeAll(map { Callable { transform(it) } }).map { it.get() }
    } finally {
        threads.shutdownNow()
    }
}

/** Fails where another item could begin in the middle of this one, see [inParallel]. */
fun checkNotInPool() = check(Thread.currentThread() !is ForkJoinWorkerThread) { "Use inParallel, not a parallel stream" }
