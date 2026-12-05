package com.heygobi.app.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.accessibilityservice.GestureDescription
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The Structure's hands on the screen.
 *
 * The user enables this once in Settings -> Accessibility -> The Structure.
 * Through it the app can tap, swipe, scroll, type into the focused field,
 * press back/home/recents, take a screenshot into the Gallery, and enter
 * the screen-lock PIN / password / pattern — all driven by his verified
 * voice only, after the voice lock and the passcode gate.
 *
 * The service never watches the screen on its own: onAccessibilityEvent
 * is intentionally empty. Window content is read only when the command
 * engine asks for it (screen summary, finding a button to tap), and
 * nothing is ever uploaded anywhere. All work is on-device.
 *
 * NOTE: ScreenshotResult and TakeScreenshotCallback are nested classes
 * of AccessibilityService and MUST be imported explicitly (see imports
 * above). On compileSdk 35 the callback delivers a ScreenshotResult
 * (API 30+) with getHardwareBuffer() — there is NO ScreenCapture class
 * with getHardwareBitmap() in the Android SDK; using it fails the build
 * with unresolved references (that was the 2026-12-05 build failure).
 * Build the bitmap with Bitmap.wrapHardwareBuffer(buffer, colorSpace),
 * then copy it to a software bitmap before compressing, and close the
 * HardwareBuffer when done.
 */
class GobiAccessibilityService : AccessibilityService() {

    companion object {
        /** The live service, or null while it is disabled / not yet bound. */
        @Volatile
        var instance: GobiAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No passive listening: the service only acts when asked.
    }

    override fun onInterrupt() {}

    // ------------------------------------------------------------------
    // Gestures
    // ------------------------------------------------------------------

    /** One quick tap at screen coordinates. */
    fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        return dispatchStroke(path, durationMs = 10L)
    }

    /** A straight swipe from one point to another. Used for scroll and drag. */
    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 300L): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        return dispatchStroke(path, durationMs)
    }

    /** One continuous swipe through several points (pattern unlock). */
    fun swipeThrough(points: List<Pair<Float, Float>>, durationMs: Long = 600L): Boolean {
        if (points.size < 2) return false
        val path = Path().apply {
            moveTo(points[0].first, points[0].second)
            for (i in 1 until points.size) lineTo(points[i].first, points[i].second)
        }
        return dispatchStroke(path, durationMs)
    }

    private fun dispatchStroke(path: Path, durationMs: Long): Boolean {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /** Scrolls the current screen. Down = content moves up, like a finger flick. */
    fun scroll(down: Boolean): Boolean {
        val metrics = resources.displayMetrics
        val centreX = metrics.widthPixels / 2f
        val nearTop = metrics.heightPixels * 0.3f
        val nearBottom = metrics.heightPixels * 0.75f
        return if (down) swipe(centreX, nearBottom, centreX, nearTop)
        else swipe(centreX, nearTop, centreX, nearBottom)
    }

    // ------------------------------------------------------------------
    // Screenshot
    // ------------------------------------------------------------------

    /**
     * Captures the screen (AccessibilityService.takeScreenshot, API 30+)
     * and saves it as a PNG in Pictures / The Structure, so it shows up
     * in the Gallery. Calls [onDone] with (true, file name) on success
     * or (false, null) on any failure — the caller speaks the result.
     * No storage permission is needed: MediaStore owns the file.
     */
    fun takeScreenshotToGallery(onDone: (Boolean, String?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onDone(false, null)
            return
        }
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        try {
                            val hardwareBuffer = result.hardwareBuffer
                            val hwBitmap = Bitmap.wrapHardwareBuffer(
                                hardwareBuffer,
                                result.colorSpace
                            )
                            if (hwBitmap == null) {
                                hardwareBuffer.close()
                                onDone(false, null)
                                return
                            }
                            // Hardware bitmaps cannot be compressed — copy to software first.
                            val bitmap = hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap.recycle()
                            hardwareBuffer.close()
                            if (bitmap == null) {
                                onDone(false, null)
                                return
                            }
                            val fileName = "screenshot-" +
                                SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) +
                                ".png"
                            val values = ContentValues().apply {
                                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                                put(
                                    MediaStore.Images.Media.RELATIVE_PATH,
                                    Environment.DIRECTORY_PICTURES + "/The Structure"
                                )
                                put(MediaStore.Images.Media.IS_PENDING, 1)
                            }
                            val uri = contentResolver.insert(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                values
                            )
                            if (uri == null) {
                                bitmap.recycle()
                                onDone(false, null)
                                return
                            }
                            contentResolver.openOutputStream(uri)?.use { out ->
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                            }
                            bitmap.recycle()
                            values.clear()
                            values.put(MediaStore.Images.Media.IS_PENDING, 0)
                            contentResolver.update(uri, values, null, null)
                            onDone(true, fileName)
                        } catch (_: Exception) {
                            onDone(false, null)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        onDone(false, null)
                    }
                }
            )
        } catch (_: Exception) {
            onDone(false, null)
        }
    }

    // ------------------------------------------------------------------
    // Node search and actions
    // ------------------------------------------------------------------

    fun root(): AccessibilityNodeInfo? = rootInActiveWindow

    /** Depth-first search for the first node matching [predicate]. */
    fun findNode(predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val rootNode = root() ?: return null
        return searchTree(rootNode, predicate)
    }

    private fun searchTree(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = searchTree(child, predicate)
            if (found != null) return found
            child.recycle()
        }
        return null
    }

    fun findNodeByText(text: String): AccessibilityNodeInfo? {
        val rootNode = root() ?: return null
        val matches = rootNode.findAccessibilityNodeInfosByText(text)
        val first = matches.firstOrNull()
        matches.forEach { if (it !== first) it.recycle() }
        return first ?: findNode {
            it.text?.toString()?.contains(text, ignoreCase = true) == true
        }
    }

    /** Clicks the first node whose visible text matches [text]. */
    fun tapNodeByText(text: String): Boolean {
        val node = findNodeByText(text) ?: return false
        return clickNode(node)
    }

    /** Clicks the first node whose content description matches [description]. */
    fun tapNodeByDescription(description: String): Boolean {
        val node = findNode {
            it.contentDescription?.toString()?.equals(description, ignoreCase = true) == true
        } ?: return false
        return clickNode(node)
    }

    /** Clicks a node, or walks up to the nearest clickable ancestor. */
    fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            val parent = current.parent
            if (current !== node) current.recycle()
            current = parent
        }
        return false
    }

    /** The currently focused editable field, if any. */
    fun focusedEditable(): AccessibilityNodeInfo? {
        val focus = root()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focus != null && focus.isEditable) return focus
        return findNode {
            it.isEditable && it.className?.toString()?.contains("EditText") == true
        }
    }

    /** Sets text on the focused editable field (voice typing). */
    fun setTextOnFocusedNode(text: String): Boolean {
        val node = focusedEditable() ?: return false
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** All visible text on the current screen, de-duplicated — for "Idi enti?". */
    fun screenTextSummary(maxChars: Int = 2000): String {
        val rootNode = root() ?: return ""
        val seen = LinkedHashSet<String>()
        collectVisibleText(rootNode, seen)
        val joined = seen.joinToString(" | ")
        return if (joined.length > maxChars) joined.take(maxChars) else joined
    }

    private fun collectVisibleText(node: AccessibilityNodeInfo, out: MutableSet<String>) {
        node.text?.toString()?.trim()?.takeIf { it.length > 1 }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.length > 1 }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectVisibleText(child, out)
            child.recycle()
        }
    }

    /** On-screen bounds of a node, or null when it has no size. */
    fun nodeBounds(node: AccessibilityNodeInfo): Rect? {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return if (rect.isEmpty) null else rect
    }
}
