package com.sendbird.localcaching.sample.utils

import android.app.Activity
import android.content.Context
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewTreeObserver
import android.widget.CompoundButton
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.view.MenuProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.sendbird.localcaching.sample.R
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Collects [flow] while this owner is started. Use the view lifecycle owner in a fragment. */
fun <T> LifecycleOwner.collectWhileStarted(flow: Flow<T>, action: suspend (T) -> Unit) {
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            flow.collect { action(it) }
        }
    }
}

/** Shows [toolbar] as the action bar, with an up button that goes back. */
fun AppCompatActivity.setUpActionBar(
    toolbar: Toolbar,
    @DrawableRes upIndicator: Int = R.drawable.ic_arrow_left_white_24_dp,
    @StringRes upDescription: Int = R.string.navigate_up,
) {
    setSupportActionBar(toolbar)
    supportActionBar?.run {
        setDisplayHomeAsUpEnabled(true)
        setHomeAsUpIndicator(upIndicator)
        setHomeActionContentDescription(upDescription)
    }
    addMenuProvider(object : MenuProvider {
        override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) = Unit

        override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
            if (menuItem.itemId != android.R.id.home) return false
            onBackPressedDispatcher.onBackPressed()
            return true
        }
    })
}

/** Sets the title of the host activity's action bar. */
fun Fragment.setActionBarTitle(title: String) {
    (activity as? AppCompatActivity)?.supportActionBar?.title = title
}

/**
 * Calls [onEnd] whenever the scroll state changes while the last item is visible. With a reversed
 * layout, the last item is the one at the top.
 */
fun RecyclerView.doOnScrolledToEnd(onEnd: () -> Unit) {
    addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
            val itemCount = recyclerView.adapter?.itemCount ?: return
            if (layoutManager.findLastVisibleItemPosition() == itemCount - 1) onEnd()
        }
    })
}

/**
 * Calls [onVisible] whenever the last item is visible after a scroll or a layout. Unlike
 * [doOnScrolledToEnd], it is also called when the loaded items do not fill the screen.
 */
fun RecyclerView.doOnLastItemVisible(onVisible: () -> Unit) {
    addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
            val itemCount = recyclerView.adapter?.itemCount ?: return
            if (layoutManager.findLastVisibleItemPosition() >= itemCount - 1) onVisible()
        }
    })
}

/**
 * While the list shows its start, keeps it there when items are inserted or moved to position 0.
 * RecyclerView otherwise keeps its previous first item in place, and the new one stays out of
 * sight, below the bottom of a reversed chat or above the top of a channel list. The layout has not
 * run yet when the observer is called, so the check sees what the user saw.
 *
 * Call it after the layout manager and the adapter are set.
 */
fun RecyclerView.stayAtStartOnInsert() {
    val layoutManager = layoutManager as LinearLayoutManager
    val startDirection = if (layoutManager.reverseLayout) 1 else -1
    checkNotNull(adapter).registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = stayAtStart(positionStart)

        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = stayAtStart(toPosition)

        private fun stayAtStart(changedPosition: Int) {
            if (changedPosition == 0 && !canScrollVertically(startDirection)) layoutManager.scrollToPosition(0)
        }
    })
}

/** Sets the checked state without calling [listener], which is set again afterwards. */
fun CompoundButton.setCheckedSilently(checked: Boolean, listener: CompoundButton.OnCheckedChangeListener?) {
    setOnCheckedChangeListener(null)
    isChecked = checked
    setOnCheckedChangeListener(listener)
}

fun Context.showToast(text: String, duration: Int = Toast.LENGTH_SHORT) {
    Toast.makeText(this, text, duration).show()
}

/**
 * Focuses [view] and shows the keyboard for it. While another window has the focus, such as a
 * dialog that is closing, the keyboard is shown once this window gets the focus back, because a
 * request made before is ignored.
 */
fun Activity.showKeyboard(view: View) {
    view.requestFocus()
    view.doOnWindowFocus { WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.ime()) }
}

/**
 * Calls [action] now if this view's window has the focus, or else once it gets it. In the second
 * case [action] is posted, so that it runs after the input method has connected to the focused view.
 */
private fun View.doOnWindowFocus(action: () -> Unit) {
    if (hasWindowFocus()) {
        action()
        return
    }
    val observer = viewTreeObserver
    observer.addOnWindowFocusChangeListener(object : ViewTreeObserver.OnWindowFocusChangeListener {
        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (!hasFocus) return
            observer.removeOnWindowFocusChangeListener(this)
            post { action() }
        }
    })
}

fun Activity.hideKeyboard(view: View) {
    WindowCompat.getInsetsController(window, view).hide(WindowInsetsCompat.Type.ime())
}

val View.isKeyboardVisible: Boolean
    get() = ViewCompat.getRootWindowInsets(this)?.isVisible(WindowInsetsCompat.Type.ime()) == true

/**
 * Calls [action] once, after the next layout that changes this view's height, such as when the
 * keyboard opens. The height may never change, for example with a floating keyboard, so call the
 * returned function to remove the listener once [action] is no longer wanted.
 */
fun View.doOnNextHeightChange(action: () -> Unit): () -> Unit {
    val listener = object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            view: View,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
            oldLeft: Int,
            oldTop: Int,
            oldRight: Int,
            oldBottom: Int,
        ) {
            if (bottom - top == oldBottom - oldTop) return
            view.removeOnLayoutChangeListener(this)
            action()
        }
    }
    addOnLayoutChangeListener(listener)
    return { removeOnLayoutChangeListener(listener) }
}
