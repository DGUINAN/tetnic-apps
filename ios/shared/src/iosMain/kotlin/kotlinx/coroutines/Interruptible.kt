package kotlinx.coroutines

import kotlin.coroutines.CoroutineContext

/**
 * A blocking call that a time limit can leave behind. On the iPhone a thread cannot be interrupted, so the call ends by its own limits
 * (connect and read) while the one who waited goes on at once.
 */
@OptIn(DelicateCoroutinesApi::class)
suspend fun <T> runInterruptible(context: CoroutineContext, block: () -> T): T = GlobalScope.async(context) { block() }.await()
