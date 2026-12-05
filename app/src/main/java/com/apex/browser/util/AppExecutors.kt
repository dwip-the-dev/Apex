package com.apex.browser.util

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asExecutor
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger

class AppExecutors private constructor() {

    // IO-bound tasks: database, network, file operations
    val ioDispatcher: ExecutorCoroutineDispatcher = Dispatchers.IO

    // CPU-bound tasks: parsing, computation, filtering
    val cpuDispatcher: ExecutorCoroutineDispatcher = Dispatchers.Default

    // Main thread tasks: UI updates
    val mainDispatcher: ExecutorCoroutineDispatcher = Dispatchers.Main

    // Single-threaded executor for sequential operations (e.g., filter list updates)
    private val singleThreadExecutor: Executor = Executors.newSingleThreadExecutor(
        NamedThreadFactory("ApexSingleThread")
    ).also { it.asExecutor() }

    // Scheduled executor for periodic tasks
    private val scheduledExecutor: java.util.concurrent.ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor(NamedThreadFactory("ApexScheduled"))

    companion object {
        @Volatile private var INSTANCE: AppExecutors? = null
        fun getInstance(): AppExecutors = INSTANCE ?: synchronized(this) {
            INSTANCE ?: AppExecutors().also { INSTANCE = it }
        }
    }

    fun getIoExecutor(): Executor = ioDispatcher.asExecutor()
    fun getCpuExecutor(): Executor = cpuDispatcher.asExecutor()
    fun getMainExecutor(): Executor = mainDispatcher.asExecutor()
    fun getSingleThreadExecutor(): Executor = singleThreadExecutor
    fun getScheduledExecutor(): java.util.concurrent.ScheduledExecutorService = scheduledExecutor

    fun shutdown() {
        singleThreadExecutor.asExecutor().execute { /* no-op to trigger shutdown */ }
        scheduledExecutor.shutdown()
    }
}

private class NamedThreadFactory(private val prefix: String) : ThreadFactory {
    private val counter = AtomicInteger(0)
    override fun newThread(r: Runnable): Thread {
        return Thread(r, "$prefix-${counter.incrementAndGet()}").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY
        }
    }
}