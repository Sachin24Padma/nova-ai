package com.nova.ai.ai

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object ErrorMessages {
    fun friendly(e: Throwable): String = when (e) {
        is MissingConfigException -> e.message.orEmpty()
        is LlmException -> e.message.orEmpty()
        is UnknownHostException, is ConnectException ->
            "Can't reach the AI service — check your internet connection. Cloud AI needs internet; notes, tasks, tools and saved chats still work offline."
        is SocketTimeoutException -> "The AI provider took too long to respond. Please try again."
        is SSLException -> "Secure connection failed (${e.message}). Check the base URL uses a valid HTTPS certificate."
        is IllegalArgumentException -> "Invalid configuration: ${e.message}"
        else -> e.message ?: e.javaClass.simpleName
    }

    fun isMissingConfig(e: Throwable) = e is MissingConfigException
}
