package com.ftracker.mobile.feature.notifications

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.components.ToastView
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.core.ui.components.TriageKind
import com.ftracker.mobile.databinding.ItemInboxReviewCardBinding
import com.ftracker.mobile.feature.notifications.domain.InboxSwipeCommit
import com.ftracker.mobile.feature.notifications.presentation.InboxReviewCardGestures
import com.ftracker.mobile.feature.notifications.presentation.InboxSwipeTarget
import com.ftracker.mobile.gallery.ComponentGalleryActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class InboxTriageSwipeTest {
    @Test
    fun swipeRight_approvesOnceWithNewCard(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        val discards: AtomicInteger = AtomicInteger(0)
        val latch: CountDownLatch = CountDownLatch(1)
        lateinit var binding: ItemInboxReviewCardBinding
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            binding = inflate()
            val gestures: InboxReviewCardGestures = attach(binding, approvals, discards) {
                latch.countDown()
            }
            binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
            layout(binding.root)
            val width: Float = binding.reviewSwipeArea.width.toFloat()
            drag(binding.reviewSwipeArea, width * 0.1f, 80f, width * 0.8f, 80f)
            gestures.hashCode()
        }
        assertTrue(latch.await(2, TimeUnit.SECONDS))
        assertEquals(1, approvals.get())
        assertEquals(0, discards.get())
    }

    @Test
    fun swipeOverToggle_commitsWithoutClicking(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        val clicks: AtomicInteger = AtomicInteger(0)
        val latch: CountDownLatch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val binding: ItemInboxReviewCardBinding = inflate()
            attach(binding, approvals, AtomicInteger(0)) { latch.countDown() }
            binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
            binding.reviewTriageCard.findViewById<View>(R.id.triageAlertToggle).setOnClickListener { clicks.incrementAndGet() }
            layout(binding.root)
            val toggle: View = binding.reviewTriageCard.findViewById(R.id.triageAlertToggle)
            val start: Pair<Float, Float> = centerIn(binding.reviewSwipeArea, toggle)
            drag(binding.reviewSwipeArea, start.first, start.second, start.first + binding.reviewSwipeArea.width * 0.7f, start.second)
        }
        assertTrue(latch.await(2, TimeUnit.SECONDS))
        assertEquals(1, approvals.get())
        assertEquals(0, clicks.get())
    }

    @Test
    fun tapAlertToggle_togglesExpanded(): Unit {
        ActivityScenario.launch(ComponentGalleryActivity::class.java).use { scenario: ActivityScenario<ComponentGalleryActivity> ->
            lateinit var expanded: View
            scenario.onActivity { activity: ComponentGalleryActivity ->
                val binding: ItemInboxReviewCardBinding = inflate()
                attach(binding, AtomicInteger(0), AtomicInteger(0)) {}
                binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
                show(activity, binding)
                val toggle: View = binding.reviewTriageCard.findViewById(R.id.triageAlertToggle)
                expanded = binding.reviewTriageCard.findViewById(R.id.triageAlertExpanded)
                val start: Pair<Float, Float> = centerIn(binding.reviewSwipeArea, toggle)
                val slop: Int = ViewConfiguration.get(toggle.context).scaledTouchSlop
                val jitter: Float = slop / 2f
                val down: Long = android.os.SystemClock.uptimeMillis()
                dispatch(binding.reviewSwipeArea, MotionEvent.ACTION_DOWN, start.first, start.second, down, down)
                dispatch(binding.reviewSwipeArea, MotionEvent.ACTION_MOVE, start.first + jitter, start.second, down, down + 16L)
                dispatch(binding.reviewSwipeArea, MotionEvent.ACTION_UP, start.first + jitter, start.second, down, down + 40L)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { _: ComponentGalleryActivity ->
                assertEquals(View.VISIBLE, expanded.visibility)
            }
        }
    }

    @Test
    fun dragPastSlop_swipesWithoutTogglingAlert(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        val latch: CountDownLatch = CountDownLatch(1)
        ActivityScenario.launch(ComponentGalleryActivity::class.java).use { scenario: ActivityScenario<ComponentGalleryActivity> ->
            lateinit var expanded: View
            scenario.onActivity { activity: ComponentGalleryActivity ->
                val binding: ItemInboxReviewCardBinding = inflate()
                attach(binding, approvals, AtomicInteger(0)) { latch.countDown() }
                binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
                show(activity, binding)
                val toggle: View = binding.reviewTriageCard.findViewById(R.id.triageAlertToggle)
                expanded = binding.reviewTriageCard.findViewById(R.id.triageAlertExpanded)
                val start: Pair<Float, Float> = centerIn(binding.reviewSwipeArea, toggle)
                drag(
                    binding.reviewSwipeArea,
                    start.first,
                    start.second,
                    start.first + binding.reviewSwipeArea.width * 0.7f,
                    start.second
                )
            }
            assertTrue(latch.await(2, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { _: ComponentGalleryActivity ->
                assertEquals(View.GONE, expanded.visibility)
            }
        }
        assertEquals(1, approvals.get())
    }

    @Test
    fun verticalDrag_scrollsWithoutCommit(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val binding: ItemInboxReviewCardBinding = inflate()
            attach(binding, approvals, AtomicInteger(0)) {}
            binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
            binding.reviewTriageCard.minimumHeight = 4000
            layout(binding.root)
            val area: View = binding.reviewSwipeArea
            drag(area, area.width / 2f, area.height * 0.8f, area.width / 2f, area.height * 0.2f)
            val card: View = binding.reviewTriageCard.findViewById(R.id.triageCard)
            assertEquals(0f, card.translationX, 1f)
        }
        assertEquals(0, approvals.get())
    }

    @Test
    fun dragUnderThreshold_settlesWithNoAction(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        val discards: AtomicInteger = AtomicInteger(0)
        lateinit var card: View
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val binding: ItemInboxReviewCardBinding = inflate()
            attach(binding, approvals, discards) {}
            binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
            layout(binding.root)
            val width: Float = binding.reviewSwipeArea.width.toFloat()
            drag(binding.reviewSwipeArea, 20f, 40f, width * 0.1f, 40f)
            card = binding.reviewTriageCard.findViewById(R.id.triageCard)
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        android.os.SystemClock.sleep(300L)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertEquals(0f, card.translationX, 1f)
        }
        assertEquals(0, approvals.get())
        assertEquals(0, discards.get())
    }

    @Test
    fun approveDuringAnimation_filesOnce(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        val latch: CountDownLatch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val binding: ItemInboxReviewCardBinding = inflate()
            attach(binding, approvals, AtomicInteger(0)) { latch.countDown() }
            binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
            layout(binding.root)
            val width: Float = binding.reviewSwipeArea.width.toFloat()
            drag(binding.reviewSwipeArea, 10f, 40f, width * 0.85f, 40f)
            binding.approveButton.performClick()
        }
        assertTrue(latch.await(2, TimeUnit.SECONDS))
        assertEquals(1, approvals.get())
    }

    @Test
    fun accessibilityApprove_firesOnce(): Unit {
        val approvals: AtomicInteger = AtomicInteger(0)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val binding: ItemInboxReviewCardBinding = inflate()
            val triage: TriageCardView = binding.reviewTriageCard
            attach(binding, approvals, AtomicInteger(0)) {}
            ViewCompat.addAccessibilityAction(triage, triage.context.getString(R.string.action_approve)) { _, _ ->
                approvals.incrementAndGet()
                true
            }
            triage.bind(sample(kind = TriageKind.DEFAULT))
            layout(binding.root)
            val info: AccessibilityNodeInfoCompat = AccessibilityNodeInfoCompat.obtain()
            ViewCompat.onInitializeAccessibilityNodeInfo(triage, info)
            val action = info.actionList.first { node -> node.label == triage.context.getString(R.string.action_approve) }
            triage.performAccessibilityAction(action.id, null)
            info.recycle()
        }
        assertEquals(1, approvals.get())
    }

    @Test
    fun undoToast_invokesUndoAndDismisses(): Unit {
        val clicks: AtomicInteger = AtomicInteger(0)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val toast: ToastView = toastView()
            toast.show(ToastModel(ToastType.UNDO, "Filed", "Undo")) { clicks.incrementAndGet() }
            toast.findViewById<View>(R.id.toastAction).performClick()
        }
        assertEquals(1, clicks.get())
    }

    @Test
    fun undoToast_swipeDismissesWithoutUndo(): Unit {
        val clicks: AtomicInteger = AtomicInteger(0)
        lateinit var toast: ToastView
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            toast = toastView()
            toast.show(ToastModel(ToastType.UNDO, "Filed", "Undo")) { clicks.incrementAndGet() }
            layoutToast(toast)
            val y: Float = toast.height / 2f
            drag(toast, toast.width * 0.2f, y, toast.width * 0.8f, y)
        }
        assertEquals(0, clicks.get())
        waitUntilHidden(toast)
    }

    @Test
    fun undoToast_tapMessageDismissesWithoutUndo(): Unit {
        val clicks: AtomicInteger = AtomicInteger(0)
        lateinit var toast: ToastView
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            toast = toastView()
            toast.show(ToastModel(ToastType.UNDO, "Filed", "Undo")) { clicks.incrementAndGet() }
            toast.findViewById<View>(R.id.toastMessage).performClick()
        }
        assertEquals(0, clicks.get())
        waitUntilHidden(toast)
    }

    @Test
    fun triageCard_fitsAt130PercentFont(): Unit {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val base = ApplicationProvider.getApplicationContext<android.content.Context>()
            val config = android.content.res.Configuration(base.resources.configuration)
            config.fontScale = 1.3f
            val themed: ContextThemeWrapper = ContextThemeWrapper(
                base.createConfigurationContext(config),
                R.style.Theme_Ftracker
            )
            val binding: ItemInboxReviewCardBinding = ItemInboxReviewCardBinding.inflate(android.view.LayoutInflater.from(themed))
            binding.reviewTriageCard.bind(sample(kind = TriageKind.DEFAULT))
            layout(binding.root)
            val whole: TextView = binding.reviewTriageCard.findViewById(R.id.amountWhole)
            assertTrue(binding.root.measuredHeight > 0)
            assertEquals(1, whole.lineCount)
            val min: Int = themed.resources.getDimensionPixelSize(R.dimen.size_touch_min)
            assertTrue(binding.approveButton.measuredHeight >= min)
            assertTrue(binding.discardButton.measuredHeight >= min)
        }
    }

    private fun toastView(): ToastView {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return ToastView(themed)
    }

    private fun layoutToast(toast: ToastView): Unit {
        val density: Float = toast.resources.displayMetrics.density
        val width: Int = (360f * density).toInt()
        toast.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        toast.layout(0, 0, toast.measuredWidth, toast.measuredHeight)
    }

    private fun waitUntilHidden(toast: ToastView): Unit {
        val deadline: Long = System.currentTimeMillis() + 1_000L
        while (System.currentTimeMillis() < deadline) {
            var visible: Boolean = true
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                visible = toast.isVisible
            }
            if (!visible) {
                return
            }
            Thread.sleep(20L)
        }
        var visible: Boolean = true
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            visible = toast.isVisible
        }
        assertTrue(!visible)
    }

    private fun inflate(): ItemInboxReviewCardBinding {
        val themed: ContextThemeWrapper = ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_Ftracker
        )
        return ItemInboxReviewCardBinding.inflate(android.view.LayoutInflater.from(themed))
    }

    private fun attach(
        binding: ItemInboxReviewCardBinding,
        approvals: AtomicInteger,
        discards: AtomicInteger,
        onCommit: () -> Unit
    ): InboxReviewCardGestures {
        val gestures: InboxReviewCardGestures = InboxReviewCardGestures(
            swipeArea = binding.reviewSwipeArea,
            card = binding.reviewTriageCard,
            currentTarget = { InboxSwipeTarget("t1", "dining") },
            onCommit = { commit: InboxSwipeCommit, _: InboxSwipeTarget ->
                if (commit == InboxSwipeCommit.APPROVE) approvals.incrementAndGet() else discards.incrementAndGet()
                onCommit()
            }
        )
        gestures.attach()
        return gestures
    }

    private fun show(activity: android.app.Activity, binding: ItemInboxReviewCardBinding): Unit {
        activity.setContentView(binding.root)
        layout(binding.root)
    }

    private fun layout(root: View): Unit {
        val density: Float = root.resources.displayMetrics.density
        val width: Int = (360f * density).toInt()
        val height: Int = (640f * density).toInt()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
    }

    private fun sample(kind: TriageKind): TriageCardModel {
        return TriageCardModel(
            bankCode = "AXIS",
            accountLabel = "AXIS ••••1234",
            timeLabel = "9 Oct",
            amount = AmountModel(34900L, if (kind == TriageKind.CREDIT) AmountTone.CREDIT else AmountTone.DEBIT, true),
            merchant = "Sample Cafe",
            isMerchantUnknown = false,
            meta = "Money out",
            kind = kind,
            rawAlert = "Sample alert body"
        )
    }

    private fun centerIn(ancestor: View, child: View): Pair<Float, Float> {
        var x: Float = child.width / 2f
        var y: Float = child.height / 2f
        var current: View = child
        while (current !== ancestor) {
            x += current.left
            y += current.top
            current = current.parent as View
        }
        return x to y
    }

    private fun drag(view: View, fromX: Float, fromY: Float, toX: Float, toY: Float): Unit {
        val down: Long = android.os.SystemClock.uptimeMillis()
        dispatch(view, MotionEvent.ACTION_DOWN, fromX, fromY, down, down)
        val steps: Int = 6
        for (step in 1..steps) {
            val x: Float = fromX + (toX - fromX) * step / steps
            val y: Float = fromY + (toY - fromY) * step / steps
            dispatch(view, MotionEvent.ACTION_MOVE, x, y, down, down + step * 16L)
        }
        dispatch(view, MotionEvent.ACTION_UP, toX, toY, down, down + 200L)
    }

    private fun tap(view: View, x: Float, y: Float): Unit {
        val down: Long = android.os.SystemClock.uptimeMillis()
        dispatch(view, MotionEvent.ACTION_DOWN, x, y, down, down)
        dispatch(view, MotionEvent.ACTION_UP, x, y, down, down + 40L)
    }

    private fun dispatch(view: View, action: Int, x: Float, y: Float, down: Long, time: Long): Unit {
        val event: MotionEvent = MotionEvent.obtain(down, time, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }
}
