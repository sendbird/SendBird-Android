package com.sendbird.localcaching.sample.compose.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.sendbird.localcaching.sample.compose.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Composable
fun Avatar(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val shape = Modifier
        .size(size)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.secondaryContainer)
    if (url.isNullOrBlank()) {
        Box(modifier.then(shape), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_person),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.then(shape),
        )
    }
}

@Composable
fun BackTopAppBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        modifier = modifier,
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back))
            }
        },
        actions = { actions() },
    )
}

@Composable
fun FullScreenLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/**
 * Fills the list area with [content] and can be dragged, so that a pull-to-refresh container
 * around an empty list still receives the pull.
 */
@Composable
fun ScrollableListPlaceholder(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    LazyColumn(modifier.fillMaxSize()) {
        item { Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center, content = content) }
    }
}

@Composable
fun ListLoadingFooter() {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp))
    }
}

@Composable
fun EmptyListText(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            stringResource(R.string.empty_list),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun LazyListState.OnNearEnd(threshold: Int = 5, onLoadMore: () -> Unit) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val nearEnd by remember(this) {
        derivedStateOf {
            val info = layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 1 - threshold
        }
    }
    val itemCount by remember(this) { derivedStateOf { layoutInfo.totalItemsCount } }
    // Re-check after every page so a short first page keeps loading until the list scrolls.
    LaunchedEffect(nearEnd, itemCount) {
        if (nearEnd) currentOnLoadMore()
    }
}

/**
 * While the list is scrolled to the top, keeps it there when a row is inserted or moved above the
 * first one. With item keys, a lazy list otherwise keeps showing its previous first row, and the
 * new row stays out of sight above it.
 */
@Composable
fun LazyListState.StayAtTopOnInsert(firstKey: Any?) {
    val state = this
    // A plain holder, not a State: nothing reads it during composition.
    val lastFirstKey = remember(state) { arrayOf(firstKey) }
    // Runs before the new rows are measured, so the position read here is the one the user saw.
    SideEffect {
        if (firstKey != lastFirstKey[0] && state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0) {
            state.requestScrollToItem(0)
        }
        lastFirstKey[0] = firstKey
    }
}

/**
 * Collects one-off events from a view model while the screen is at least started. Events sent while
 * the screen is stopped wait in the view model's channel instead of being handled out of sight.
 */
@Composable
fun <T> CollectEvents(events: Flow<T>, onEvent: suspend CoroutineScope.(T) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(events, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Immediate, so that an event is not taken from the channel and then dropped by a stop
            // that happens before it is dispatched.
            withContext(Dispatchers.Main.immediate) {
                events.collect { currentOnEvent(it) }
            }
        }
    }
}

@Composable
fun SnackbarMessages(messages: Flow<String>, hostState: SnackbarHostState) {
    CollectEvents(messages) { hostState.showSnackbar(it) }
}
