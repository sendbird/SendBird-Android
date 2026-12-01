package com.sendbird.localcaching.sample.compose.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.sendbird.localcaching.sample.compose.R
import com.sendbird.localcaching.sample.compose.ui.PagedState
import com.sendbird.localcaching.sample.compose.ui.theme.SampleTheme

/**
 * The rows of a [PagedState], loading the next page near the end of the list. A failed page shows
 * its error with a retry button: in place of the list when nothing has loaded, else below the rows.
 */
@Composable
fun <T> PagedList(
    state: PagedState<T>,
    onLoadMore: () -> Unit,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        val isLoadingPage = state.isLoading && !state.isRefreshing
        when {
            state.items.isEmpty() -> ScrollableListPlaceholder(Modifier.padding(contentPadding)) {
                when {
                    state.isInitialLoad || isLoadingPage -> FullScreenLoading()
                    state.error != null -> LoadError(state.error, onRetry = onLoadMore, modifier = Modifier.fillMaxSize())
                    else -> EmptyListText()
                }
            }
            else -> {
                val listState = rememberLazyListState()
                listState.OnNearEnd(onLoadMore = onLoadMore)
                LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
                    items(state.items, key = key, itemContent = itemContent)
                    // The footer swaps between loading and error without changing the item count, so
                    // OnNearEnd does not retry a failed page by itself.
                    if (isLoadingPage) {
                        item(key = "loading") { ListLoadingFooter() }
                    } else if (state.error != null) {
                        item(key = "error") { LoadError(state.error, onRetry = onLoadMore, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
}

@Composable
fun LoadError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

@PreviewLightDark
@Composable
private fun PagedListErrorPreview() {
    SampleTheme {
        Surface {
            PagedList(
                state = PagedState(items = listOf("Alice", "Bob"), isInitialLoad = false, error = "Connection timed out."),
                onLoadMore = {},
                key = { it },
            ) { Text(it, Modifier.padding(16.dp)) }
        }
    }
}
