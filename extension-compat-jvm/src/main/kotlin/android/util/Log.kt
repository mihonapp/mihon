package android.util

object Log {
    const val VERBOSE: Int = 2
    const val DEBUG: Int = 3
    const val INFO: Int = 4
    const val WARN: Int = 5
    const val ERROR: Int = 6
    const val ASSERT: Int = 7

    @JvmStatic
    fun v(tag: String?, msg: String): Int = 0

    @JvmStatic
    fun v(tag: String?, msg: String?, tr: Throwable?): Int = 0

    @JvmStatic
    fun d(tag: String?, msg: String): Int = 0

    @JvmStatic
    fun d(tag: String?, msg: String?, tr: Throwable?): Int = 0

    @JvmStatic
    fun i(tag: String?, msg: String): Int = 0

    @JvmStatic
    fun i(tag: String?, msg: String?, tr: Throwable?): Int = 0

    @JvmStatic
    fun w(tag: String?, msg: String): Int {
        System.err.println("W/${tag.orEmpty()}: $msg")
        return 0
    }

    @JvmStatic
    fun w(tag: String?, msg: String?, tr: Throwable?): Int {
        System.err.println("W/${tag.orEmpty()}: ${msg.orEmpty()}")
        tr?.printStackTrace(System.err)
        return 0
    }

    @JvmStatic
    fun w(tag: String?, tr: Throwable?): Int {
        System.err.println("W/${tag.orEmpty()}: ${tr?.message.orEmpty()}")
        tr?.printStackTrace(System.err)
        return 0
    }

    @JvmStatic
    fun e(tag: String?, msg: String): Int {
        System.err.println("E/${tag.orEmpty()}: $msg")
        return 0
    }

    @JvmStatic
    fun e(tag: String?, msg: String?, tr: Throwable?): Int {
        System.err.println("E/${tag.orEmpty()}: ${msg.orEmpty()}")
        tr?.printStackTrace(System.err)
        return 0
    }
}
