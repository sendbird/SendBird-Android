package com.sendbird.localcaching.sample.compose.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PagedState<T>(
    val items: List<T> = emptyList(),
    val isLoading: Boolean = false,
    /** True while [QueryPager.refresh] loads the first page of a new query. */
    val isRefreshing: Boolean = false,
    /** True until the first page has loaded, successfully or not. */
    val isInitialLoad: Boolean = true,
    val error: String? = null,
)

/**
 * One Sendbird list query, such as `BlockedUserListQuery`.
 * Queries are stateful: each `awaitNext()` returns the next page until `hasNext` turns false.
 */
class PageSource<T>(val hasNext: () -> Boolean, val next: suspend () -> List<T>)

/** A list that is loaded at once instead of page by page. It loads again only after a failure. */
fun <T> singlePageSource(load: suspend () -> List<T>): PageSource<T> {
    var isLoaded = false
    return PageSource(hasNext = { !isLoaded }) { load().also { isLoaded = true } }
}

class QueryPager<T>(
    private val scope: CoroutineScope,
    private val newSource: () -> PageSource<T>,
) {
    private val _state = MutableStateFlow(PagedState<T>())
    val state: StateFlow<PagedState<T>> = _state.asStateFlow()
    private var source = newSource()
    private var job: Job? = null

    fun loadMore() {
        if (job?.isActive == true) return
        if (!source.hasNext()) {
            _state.update { it.copy(isInitialLoad = false) }
            return
        }
        load(replace = false)
    }

    /** Old rows stay until the first page of the new query arrives. */
    fun refresh() {
        job?.cancel()
        source = newSource()
        load(replace = true)
    }

    fun updateItems(transform: (List<T>) -> List<T>) {
        _state.update { it.copy(items = transform(it.items)) }
    }

    private fun load(replace: Boolean) {
        val current = source
        _state.update { it.copy(isLoading = true, isRefreshing = replace, error = null) }
        job = scope.launch {
            runCatchingCancellable { current.next() }
                .onSuccess { page ->
                    _state.update {
                        it.copy(
                            items = if (replace) page else it.items + page,
                            isLoading = false,
                            isRefreshing = false,
                            isInitialLoad = false,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(isLoading = false, isRefreshing = false, isInitialLoad = false, error = e.toUserMessage())
                    }
                }
        }
    }
}
