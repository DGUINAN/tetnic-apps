package io.vogsphere.tetnic.wallet.wallet

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * M-33 (Claude, 2026-12-16, fault 1): one sentence per failure, so a user is told what is wrong and what
 * to do — never a raw status or a JSON body. [ChatClient] raises [ChatException] with the HTTP status;
 * anything that is not a status (no connection, a timeout) gets the connection sentence. The raw text is
 * kept apart for the tap-through detail and never shown on its own.
 */
object ChatError {

    /** The tetnic is not serving a model right now. */
    const val NO_MODEL = "This tetnic has no AI model running right now."
    /** The phone could not reach the tetnic at all. */
    const val NO_CONNECTION = "This tetnic cannot be reached. Is the phone online?"
    /** The stored access token was refused by this tetnic. */
    const val BAD_TOKEN = "This access token is not valid on this tetnic any more."
    /**
     * This phone has no access key for this tetnic at all (Claude, 2026-12-17, point B). The built-in tetnic
     * has none, so the chat must not claim a token was refused — it says there is no key yet and offers to
     * add one. [BAD_TOKEN] is only for a key that was really sent and refused.
     */
    const val NO_KEY = "You have no access key for this tetnic yet."
    /** Nothing is left on the access token (402, or a balance the tetnic reports as empty). */
    const val EMPTY_TOKEN = "This access key is empty. Load it, and it works again at once."
    /** The tetnic is busy and asks to be asked again. */
    const val BUSY = "The tetnic is busy. Try again in a moment."
    /** The answer did not complete and no status explains it. */
    const val STOPPED = "The answer stopped."
    /** The connection was up but the answer broke off before it finished (Claude, 2026-12-17). */
    const val ANSWER_BROKE_OFF = "The connection was cut during the answer. Try again."

    /**
     * The one sentence for [e]. A [ChatClient.ChatException] maps by its status; an empty body that reads
     * as an empty balance is [EMPTY_TOKEN]; a live connection that broke off mid-answer is [ANSWER_BROKE_OFF];
     * anything else that is not a status is [NO_CONNECTION].
     */
    fun sentence(e: Throwable): String = when {
        e is ChatClient.ChatException -> when (e.status) {
            401, 403 -> BAD_TOKEN
            402 -> EMPTY_TOKEN
            429 -> BUSY
            503 -> NO_MODEL
            else -> STOPPED
        }
        e is UnknownHostException || e is SocketTimeoutException -> NO_CONNECTION
        e is IOException && brokeOffMidAnswer(e) -> ANSWER_BROKE_OFF
        e is IOException -> NO_CONNECTION
        else -> STOPPED
    }

    /**
     * The sentence for a request the tetnic refused (401/403). [BAD_TOKEN] when a key was really sent and
     * refused; [NO_KEY] when this phone has no key for the tetnic at all (Claude, 2026-12-17, point B). The
     * caller knows whether a key was sent — [hadKey] is the tetnic's token being present.
     */
    fun authSentence(e: Throwable, hadKey: Boolean): String = if (hadKey) BAD_TOKEN else NO_KEY

    /** True when an [IOException] wraps a [java.io.EOFException]: the peer closed a live connection before the
     *  answer finished. That is the answer breaking off, not the tetnic being unreachable (Claude, 2026-12-17). */
    private fun brokeOffMidAnswer(e: Throwable): Boolean {
        // "Connection reset", "Software caused connection abort": there was a connection, and it was cut.
        if (e is java.net.SocketException && e !is java.net.ConnectException && e !is java.net.NoRouteToHostException) return true
        var cause: Throwable? = e.cause
        while (cause != null) {
            if (cause is java.io.EOFException) return true
            cause = cause.cause
        }
        return false
    }
}