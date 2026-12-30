package com.arclune.testing

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.robolectric.Shadows.shadowOf

/**
 * Deterministic Robolectric Compose harness that drives post-initial-composition
 * frames and lays out both Activity and Dialog windows so semantics assertions
 * observe real recomposed UI state (without weakening any test assertions).
 */
@OptIn(ExperimentalCoroutinesApi::class)
object RobolectricComposeHarness {

    fun withCompose(
        activity: ComponentActivity,
        widthPx: Int = 1080,
        heightPx: Int = 2400,
        content: @Composable () -> Unit,
        block: (pump: () -> Unit) -> Unit
    ) {
        val session = startSession(activity, widthPx, heightPx, content)
        try {
            block(session.pump)
        } finally {
            session.close()
        }
    }

    suspend fun withComposeSuspend(
        activity: ComponentActivity,
        widthPx: Int = 1080,
        heightPx: Int = 2400,
        content: @Composable () -> Unit,
        block: suspend (pump: () -> Unit) -> Unit
    ) {
        val session = startSession(activity, widthPx, heightPx, content)
        try {
            block(session.pump)
        } finally {
            session.close()
        }
    }

    private class ComposeSession(
        val pump: () -> Unit,
        val close: () -> Unit
    )

    private fun startSession(
        activity: ComponentActivity,
        widthPx: Int,
        heightPx: Int,
        content: @Composable () -> Unit
    ): ComposeSession {
        val composeDispatcher = StandardTestDispatcher()
        val frameClock = BroadcastFrameClock()
        val composeScope = CoroutineScope(SupervisorJob() + composeDispatcher + frameClock)
        val recomposer = Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L

        fun findRoots(v: View, out: MutableList<View>) {
            if (v is RootForTest) out.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoots(v.getChildAt(i), out)
                }
            }
        }

        fun layoutAllWindows() {
            val roots = mutableListOf<View>()
            val contentRoot = activity.findViewById<ViewGroup>(android.R.id.content)
            if (contentRoot != null) findRoots(contentRoot, roots)
            // Include any open Compose dialog / popup windows registered in WindowManagerGlobal.
            runCatching {
                val wmgClass = Class.forName("android.view.WindowManagerGlobal")
                val wmg = wmgClass.getMethod("getInstance").invoke(null)
                val viewsField = wmgClass.getDeclaredField("mViews").apply { isAccessible = true }
                @Suppress("UNCHECKED_CAST")
                val views = viewsField.get(wmg) as? List<View>
                views?.forEach { findRoots(it, roots) }
            }
            roots.distinct().forEach { root ->
                root.requestLayout()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
                )
                root.layout(0, 0, widthPx, heightPx)
            }
        }

        fun pump(iterations: Int = 6) {
            repeat(iterations) {
                Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
                layoutAllWindows()
            }
        }

        val composeView = ComposeView(activity)
        composeView.setParentCompositionContext(recomposer)
        composeView.setContent(content)
        activity.setContentView(composeView)
        composeScope.launch { recomposer.runRecomposeAndApplyChanges() }
        composeDispatcher.scheduler.runCurrent()
        pump()
        return ComposeSession(
            pump = { pump() },
            close = {
                recomposer.cancel()
                composeScope.cancel()
                shadowOf(Looper.getMainLooper()).idle()
            }
        )
    }

    fun collectAllWindowSemanticsNodes(
        activity: ComponentActivity,
        widthPx: Int = 1080,
        heightPx: Int = 2400
    ): List<SemanticsNode> {
        val roots = mutableListOf<RootForTest>()
        fun findRoots(v: View) {
            if (v is RootForTest) roots.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) findRoots(v.getChildAt(i))
            }
        }
        activity.findViewById<ViewGroup>(android.R.id.content)?.let(::findRoots)
        runCatching {
            val wmgClass = Class.forName("android.view.WindowManagerGlobal")
            val wmg = wmgClass.getMethod("getInstance").invoke(null)
            val viewsField = wmgClass.getDeclaredField("mViews").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val views = viewsField.get(wmg) as? List<View>
            views?.forEach(::findRoots)
        }
        val nodes = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            nodes.add(node)
            node.children.forEach(::collect)
        }
        roots.distinct().forEach { rootForTest ->
            val view = rootForTest as? View
            if (view != null) {
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, widthPx, heightPx)
            }
            collect(rootForTest.semanticsOwner.rootSemanticsNode)
        }
        return nodes
    }
}
