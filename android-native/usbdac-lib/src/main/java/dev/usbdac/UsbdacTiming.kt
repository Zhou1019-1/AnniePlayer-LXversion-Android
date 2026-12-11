package dev.usbdac

public object UsbdacTiming {

    @Volatile
    public var last: String = ""

    private val marks = ArrayList<Pair<String, Long>>()

    public fun mark(name: String) {
        synchronized(marks) { marks.add(name to System.nanoTime()) }
    }

    public fun flush(): String {
        val copy = synchronized(marks) {
            val c = marks.toList()
            marks.clear()
            c
        }
        if (copy.isEmpty()) return ""
        val sb = StringBuilder()
        var prev = copy.first().second
        for ((name, at) in copy) {
            sb.append(name).append('=').append((at - prev) / 1_000_000L).append("ms ")
            prev = at
        }
        last = sb.toString()
        return last
    }

    /** native 侧（`usbdac_core::timing`）的分段耗时，读一次清空。 */
    public fun nativeTiming(): String = runCatching {
        dev.usbdac.internal.Native.nativeTiming()
    }.getOrDefault("")
}
