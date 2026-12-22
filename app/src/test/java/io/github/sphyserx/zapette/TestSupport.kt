package io.github.sphyserx.zapette

/** Puts private fields of a Kotlin object back to null or zero, as in a new process. */
fun resetStatics(type: Class<*>, vararg names: String) {
    for (name in names) {
        val field = type.getDeclaredField(name).apply { isAccessible = true }
        field.set(null, if (field.type == java.lang.Long.TYPE) 0L else null)
    }
}

/** Waits for what a Kotlin object already queued on its `io` threads. */
fun drain(type: Class<*>, threads: Int = 1) {
    val io = type.getDeclaredField("io").apply { isAccessible = true }.get(null) as java.util.concurrent.ExecutorService
    val together = java.util.concurrent.CyclicBarrier(threads)
    List(threads) { io.submit { together.await(10, java.util.concurrent.TimeUnit.SECONDS) } }
        .forEach { it.get(10, java.util.concurrent.TimeUnit.SECONDS) }
}

inline fun <reified T> android.view.View.all(): List<T> {
    val found = ArrayList<T>()
    val next = ArrayDeque<android.view.View>().apply { add(this@all) }
    while (next.isNotEmpty()) {
        val view = next.removeFirst()
        if (view is T) found.add(view)
        if (view is android.view.ViewGroup) for (i in 0 until view.childCount) next.add(view.getChildAt(i))
    }
    return found
}
