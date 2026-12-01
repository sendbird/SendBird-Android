package com.sendbird.localcaching.sample.compose.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.sendbird.android.exception.SendbirdException
import com.sendbird.localcaching.sample.compose.AppContainer
import com.sendbird.localcaching.sample.compose.SampleApplication
import kotlin.coroutines.cancellation.CancellationException

val CreationExtras.appContainer: AppContainer
    get() = (checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) as SampleApplication).container

fun Throwable.toUserMessage(): String = when (this) {
    is SendbirdException -> "Error $code: ${message.orEmpty()}"
    else -> message ?: javaClass.simpleName
}

/**
 * Like [runCatching], but lets [CancellationException] through so that cancelling a
 * view model scope still cancels the work.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
