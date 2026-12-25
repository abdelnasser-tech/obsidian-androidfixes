package com.obsidian.androidfixes

import android.app.Activity
import android.content.Context
import android.os.Build
import android.content.ClipboardManager
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.webkit.WebView
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/**
 * LSPosed entry point, scoped to md.obsidian only.
 *
 * Combined module: Android fixes plus keyboard resume (merged
 * from com.obsidian.keyboardresume in 2.0), coordinated so the
 * keyboard restores only after view changes settle.
 */
class HookEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != TARGET_PACKAGE) return

        log("loading in ${lpparam.packageName} (process ${lpparam.processName})")

        hookInputConnection()
        hookClipboard()
        hookWebViewRendering()
        hookPageFinishedInjection()
        hookActivityResumeInjection()
        hookConsoleLogBridge()
        hookKeyboardResume()
    }

    // ------------------------------------------------------------------
    // Fix 1: strip U+FFFC from keyboard input and clipboard reads.
    // ------------------------------------------------------------------

    private val wrapInputConnectionHook = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            val original = param.result as? InputConnection ?: return
            if (original is SanitizingInputConnection) return
            param.result = SanitizingInputConnection(original)
        }
    }

    /** Subclass onCreateInputConnection overrides already hooked. */
    private val hookedInputMethods: MutableSet<Method> =
        Collections.synchronizedSet(mutableSetOf())

    private fun hookInputConnection() {
        // Hook the WebView override itself. Hooking View would miss it,
        // because WebView overrides onCreateInputConnection.
        XposedHelpers.findAndHookMethod(
            WebView::class.java,
            "onCreateInputConnection",
            EditorInfo::class.java,
            wrapInputConnectionHook
        )
        hookTextAttributeOverloads()
    }

    /**
     * CapacitorWebView overrides onCreateInputConnection and can return
     * its own BaseInputConnection without calling super (when input
     * capture is configured), which would bypass the WebView hook.
     * Hook the most-derived override on each concrete WebView subclass
     * as instances are constructed. Double wrapping is prevented by the
     * SanitizingInputConnection check in the shared hook.
     */
    private fun hookSubclassInputConnection(webViewClass: Class<*>) {
        var clazz: Class<*>? = webViewClass
        while (clazz != null && clazz != WebView::class.java) {
            val method = try {
                clazz.getDeclaredMethod("onCreateInputConnection", EditorInfo::class.java)
            } catch (e: NoSuchMethodException) {
                null
            }
            if (method != null) {
                if (hookedInputMethods.add(method)) {
                    try {
                        XposedBridge.hookMethod(method, wrapInputConnectionHook)
                        log("hooked onCreateInputConnection on ${clazz.name}")
                    } catch (t: Throwable) {
                        hookedInputMethods.remove(method)
                        log("failed to hook onCreateInputConnection on ${clazz.name}: $t")
                    }
                }
                return
            }
            clazz = clazz.superclass
        }
    }

    /**
     * The TextAttribute overloads of commitText / setComposingText
     * (added in API 33) and replaceText (added in API 34) are default
     * interface methods that delegate straight to the target, bypassing
     * the 2-arg overrides in SanitizingInputConnection. Hook them on
     * InputConnectionWrapper reflectively so no API 33+ type is
     * referenced at compile time and older Android versions simply
     * skip this step.
     */
    private fun hookTextAttributeOverloads() {
        val textAttributeClass = try {
            Class.forName("android.view.inputmethod.TextAttribute")
        } catch (t: Throwable) {
            log("obj-strip TextAttribute unavailable: $t")
            return
        }
        hookWrapperTextMethod(
            "commitText", 0,
            CharSequence::class.java, Integer.TYPE, textAttributeClass
        )
        hookWrapperTextMethod(
            "setComposingText", 0,
            CharSequence::class.java, Integer.TYPE, textAttributeClass
        )
        hookWrapperTextMethod(
            "replaceText", 2,
            Integer.TYPE, Integer.TYPE, CharSequence::class.java,
            Integer.TYPE, textAttributeClass
        )
    }

    private fun hookWrapperTextMethod(
        name: String,
        textArgIndex: Int,
        vararg parameterTypes: Class<*>
    ) {
        val method = try {
            InputConnectionWrapper::class.java.getMethod(name, *parameterTypes)
        } catch (t: Throwable) {
            log("obj-strip hook unavailable for InputConnectionWrapper.$name: $t")
            return
        }
        try {
            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val text = param.args.getOrNull(textArgIndex) as? CharSequence
                        ?: return
                    val clean = ObjStripper.strip(text)
                    if (clean !== text) {
                        log(
                            "obj-strip path=$name(TextAttribute) " +
                                "removed=${text.length - (clean?.length ?: 0)}"
                        )
                    }
                    param.args[textArgIndex] = clean
                }
            })
            log("obj-strip hook installed for InputConnectionWrapper.$name")
        } catch (t: Throwable) {
            log("failed to hook InputConnectionWrapper.$name: $t")
        }
    }

    private fun hookClipboard() {
        XposedHelpers.findAndHookMethod(
            ClipboardManager::class.java,
            "getPrimaryClip",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val clip = param.result as? android.content.ClipData ?: return
                    val cleaned = ObjStripper.stripClip(clip)
                    if (cleaned !== clip) {
                        log("obj-strip path=clipboard.getPrimaryClip")
                        param.result = cleaned
                    }
                }
            }
        )
    }

    // ------------------------------------------------------------------
    // Fix 2 (native side): hardware layer + immediate timer resume.
    // ------------------------------------------------------------------

    private fun hookWebViewRendering() {
        val hardwareLayerHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val webView = param.thisObject as? WebView ?: return
                enforceHardwareLayer(webView)
                hookSubclassInputConnection(webView.javaClass)
            }
        }

        // Every WebView constructor.
        XposedBridge.hookAllConstructors(WebView::class.java, hardwareLayerHook)

        // Re-assert when attached to the window. onAttachedToWindow is
        // defined on View, so filter to WebView instances.
        XposedHelpers.findAndHookMethod(
            View::class.java,
            "onAttachedToWindow",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val webView = param.thisObject as? WebView ?: return
                    enforceHardwareLayer(webView)
                }
            }
        )

        // Nothing may downgrade a WebView to a software layer afterwards.
        XposedHelpers.findAndHookMethod(
            View::class.java,
            "setLayerType",
            Integer.TYPE,
            Paint::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (param.thisObject !is WebView) return
                    if (param.args[0] != View.LAYER_TYPE_HARDWARE) {
                        param.args[0] = View.LAYER_TYPE_HARDWARE
                    }
                }
            }
        )

        // Resume rendering timers immediately on return to Obsidian, and
        // re-inject the JS helper if this page does not have it yet
        // (the script itself is idempotent per page).
        XposedHelpers.findAndHookMethod(
            WebView::class.java,
            "onResume",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val webView = param.thisObject as? WebView ?: return
                    try {
                        webView.resumeTimers()
                    } catch (t: Throwable) {
                        log("resumeTimers failed: $t")
                    }
                    enforceHardwareLayer(webView)
                    webView.invalidate()
                    val url = try {
                        webView.url
                    } catch (t: Throwable) {
                        null
                    }
                    if (!url.isNullOrEmpty() && url != "about:blank") {
                        injectJs(webView, url)
                    }
                }
            }
        )
    }

    private fun enforceHardwareLayer(webView: WebView) {
        try {
            if (webView.layerType != View.LAYER_TYPE_HARDWARE) {
                webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            }
        } catch (t: Throwable) {
            log("setLayerType failed: $t")
        }
    }

    // ------------------------------------------------------------------
    // Fix 2 + 3 (JS side): inject helper on page finished.
    // ------------------------------------------------------------------

    private val pageFinishedHook = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            val webView = param.args.getOrNull(0) as? WebView ?: return
            val url = param.args.getOrNull(1) as? String
            injectJs(webView, url)
        }
    }

    /** Client classes whose onPageFinished override is already hooked. */
    private val hookedClientMethods: MutableSet<Method> =
        Collections.synchronizedSet(mutableSetOf())

    private fun hookPageFinishedInjection() {
        // Base implementation, for clients that do not override it.
        XposedHelpers.findAndHookMethod(
            WebViewClient::class.java,
            "onPageFinished",
            WebView::class.java,
            String::class.java,
            pageFinishedHook
        )
        try { XposedHelpers.findAndHookMethod(WebViewClient::class.java, "onPageStarted", WebView::class.java, String::class.java, android.graphics.Bitmap::class.java, pageFinishedHook) } catch (t: Throwable) {}

        // Obsidian/Capacitor installs a WebViewClient subclass that
        // overrides onPageFinished. Capacitor's override calls super,
        // so the base hook would fire for it, but a client that does
        // not call super would be missed. Watch setWebViewClient and
        // hook the override on the
        // concrete class (once per class). The client itself is not
        // wrapped or replaced, so Capacitor behavior is untouched.
        XposedHelpers.findAndHookMethod(
            WebView::class.java,
            "setWebViewClient",
            WebViewClient::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val client = param.args.getOrNull(0) as? WebViewClient ?: return
                    hookClientOnPageFinished(client.javaClass)
                }
            }
        )
    }

    private fun hookClientOnPageFinished(clientClass: Class<*>) {
        var clazz: Class<*>? = clientClass
        while (clazz != null && clazz != WebViewClient::class.java) {
            val method = try {
                clazz.getDeclaredMethod(
                    "onPageFinished",
                    WebView::class.java,
                    String::class.java
                )
            } catch (e: NoSuchMethodException) {
                null
            }
            if (method != null) {
                if (hookedClientMethods.add(method)) {
                    try {
                        XposedBridge.hookMethod(method, pageFinishedHook)
                        log("hooked onPageFinished on ${clazz.name}")
                    } catch (t: Throwable) {
                        hookedClientMethods.remove(method)
                        log("failed to hook onPageFinished on ${clazz.name}: $t")
                    }
                }
                // Only the most-derived override runs; stop here.
                return
            }
            clazz = clazz.superclass
        }
    }

    /** Last injection per WebView, to dedupe base + override double-fire. */
    private val lastInjection: MutableMap<WebView, Pair<String, Long>> =
        Collections.synchronizedMap(WeakHashMap())

    private fun injectJs(webView: WebView, url: String?) {
        val key = url ?: ""
        val now = System.currentTimeMillis()
        synchronized(lastInjection) {
            val last = lastInjection[webView]
            if (last != null && last.first == key && now - last.second < DEDUPE_WINDOW_MS) {
                return
            }
            lastInjection[webView] = key to now
        }
        webView.post {
            try {
                log("injecting JS into $key")
                webView.evaluateJavascript(JsHelper.SCRIPT) { result ->
                    log("evaluateJavascript result: $result")
                }
            } catch (t: Throwable) {
                log("evaluateJavascript failed: $t")
            }
        }
    }


    /**
     * Re-inject on every Activity resume by walking the view tree.
     * Covers cases where onPageFinished fired before hooks were in
     * place, or Obsidian restored a WebView without a page load.
     * The script is idempotent per page, so repeat injection is a
     * no-op when it is already installed.
     */
    private fun hookActivityResumeInjection() {
        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onResume",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (activity.packageName != TARGET_PACKAGE) return
                    val decor = try {
                        activity.window?.decorView
                    } catch (t: Throwable) {
                        null
                    } ?: return
                    for (delay in longArrayOf(300L, 1500L)) {
                        decor.postDelayed({
                            val webViews = mutableListOf<WebView>()
                            collectWebViews(decor, webViews)
                            for (webView in webViews) {
                                enforceHardwareLayer(webView)
                                try {
                                    webView.resumeTimers()
                                } catch (t: Throwable) {
                                }
                                injectJs(webView, webView.url)
                            }
                        }, delay)
                    }
                }
            }
        )
    }

    private fun collectWebViews(view: View, out: MutableList<WebView>) {
        if (view is WebView) {
            out.add(view)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectWebViews(view.getChildAt(i), out)
            }
        }
    }

    /**
     * Surface the JS helper's [OAF] console logs in the LSPosed log
     * so device behavior (mode flips, config resets) is diagnosable
     * without a debugger. Only our prefixed messages are logged.
     */
    private val consoleHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            val message = param.args.getOrNull(0) as? ConsoleMessage ?: return
            val text = message.message() ?: return
            if (text.startsWith("[OAF]")) {
                log("js: $text")
                if (text.contains("flipped to Live Preview") ||
                    text.contains("refreshing view") ||
                    text.contains("livePreview config")) {
                    lastViewChangeMs = System.currentTimeMillis()
                }
            }
        }
    }

    private val hookedChromeMethods: MutableSet<Method> =
        Collections.synchronizedSet(mutableSetOf())

    private fun hookConsoleLogBridge() {
        XposedHelpers.findAndHookMethod(
            WebChromeClient::class.java,
            "onConsoleMessage",
            ConsoleMessage::class.java,
            consoleHook
        )
        XposedHelpers.findAndHookMethod(
            WebView::class.java,
            "setWebChromeClient",
            WebChromeClient::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val client = param.args.getOrNull(0) as? WebChromeClient ?: return
                    var clazz: Class<*>? = client.javaClass
                    while (clazz != null && clazz != WebChromeClient::class.java) {
                        val method = try {
                            clazz.getDeclaredMethod(
                                "onConsoleMessage",
                                ConsoleMessage::class.java
                            )
                        } catch (e: NoSuchMethodException) {
                            null
                        }
                        if (method != null) {
                            if (hookedChromeMethods.add(method)) {
                                try {
                                    XposedBridge.hookMethod(method, consoleHook)
                                } catch (t: Throwable) {
                                    hookedChromeMethods.remove(method)
                                }
                            }
                            return
                        }
                        clazz = clazz.superclass
                    }
                }
            }
        )
    }


    // ------------------------------------------------------------------
    // Keyboard resume (merged from com.obsidian.keyboardresume).
    // Single module now owns both behaviors, so sequencing is
    // coordinated: the keyboard is restored only after any Live
    // Preview flip or view bounce has settled, never during a
    // view recreation. OBJ stripping is handled once by
    // SanitizingInputConnection above; the keyboard module's
    // duplicate wrapper is not carried over.
    // ------------------------------------------------------------------

    @Volatile
    private var wasKeyboardOpen = false

    @Volatile
    private var lastViewChangeMs = 0L

    // Continuously tracked while the window is focused. Capturing
    // only at focus loss fails on device: the system hides the IME
    // before onWindowFocusChanged(false) fires, so insets already
    // report hidden at capture time.
    @Volatile
    private var lastImeVisibleWhileFocused = false

    @Volatile
    private var lastImeVisibleMs = 0L

    private fun imeRecentlyVisible(): Boolean =
        lastImeVisibleWhileFocused ||
            System.currentTimeMillis() - lastImeVisibleMs < 1500L

    private val insetsTrackedViews =
        java.util.Collections.newSetFromMap(
            java.util.WeakHashMap<View, Boolean>()
        )

    private fun hookKeyboardResume() {
        XposedHelpers.findAndHookMethod(
            WebView::class.java,
            "onWindowFocusChanged",
            Boolean::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val webView = param.thisObject as? WebView ?: return
                    val hasFocus = param.args[0] as? Boolean ?: return
                    if (!hasFocus) {
                        // Never overwrite true back to false in the
                        // same pause cycle: gesture nav hides the
                        // IME before focus loss fires.
                        if (imeRecentlyVisible() ||
                            isKeyboardVisible(webView)) {
                            wasKeyboardOpen = true
                        }
                        log("keyboard capture on focus loss: $wasKeyboardOpen")
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val webView = param.thisObject as? WebView ?: return
                    val hasFocus = param.args[0] as? Boolean ?: return
                    if (hasFocus) {
                        trackImeInsets(webView)
                        if (wasKeyboardOpen) {
                            wasKeyboardOpen = false
                            scheduleKeyboardRestore(webView, 0, 0)
                        }
                    }
                }
            }
        )
        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onPause",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (activity.packageName != TARGET_PACKAGE) return
                    if (imeRecentlyVisible()) {
                        wasKeyboardOpen = true
                    }
                    log("keyboard capture on pause: $wasKeyboardOpen")
                }
            }
        )
        XposedHelpers.findAndHookMethod(
            Activity::class.java,
            "onResume",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val activity = param.thisObject as? Activity ?: return
                    if (activity.packageName != TARGET_PACKAGE) return
                    val decor = try {
                        activity.window?.decorView
                    } catch (t: Throwable) {
                        null
                    } ?: return
                    trackImeInsets(decor)
                    if (!wasKeyboardOpen) return
                    decor.postDelayed({
                        if (!wasKeyboardOpen) return@postDelayed
                        val webViews = mutableListOf<WebView>()
                        collectWebViews(decor, webViews)
                        val webView = webViews.firstOrNull()
                            ?: return@postDelayed
                        wasKeyboardOpen = false
                        scheduleKeyboardRestore(webView, 0, 0)
                    }, 350L)
                }
            }
        )
    }

    private fun trackImeInsets(view: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        synchronized(insetsTrackedViews) {
            if (!insetsTrackedViews.add(view)) return
        }
        try {
            // Global layout polling instead of
            // setOnApplyWindowInsetsListener, so the app's own
            // insets listener (edge-to-edge, keyboard padding)
            // is never replaced.
            view.viewTreeObserver.addOnGlobalLayoutListener {
                if (view.hasWindowFocus()) {
                    val visible = view.rootWindowInsets
                        ?.isVisible(WindowInsets.Type.ime()) == true
                    lastImeVisibleWhileFocused = visible
                    if (visible) {
                        lastImeVisibleMs = System.currentTimeMillis()
                    }
                }
            }
        } catch (t: Throwable) {
            log("ime insets tracking failed: $t")
        }
    }

    private fun scheduleKeyboardRestore(
        webView: WebView,
        waitedMs: Long,
        attempt: Int
    ) {
        val sinceViewChange = System.currentTimeMillis() - lastViewChangeMs
        if (sinceViewChange < 700L && waitedMs < 2000L) {
            webView.postDelayed(
                { scheduleKeyboardRestore(webView, waitedMs + 150L, attempt) },
                150L
            )
            return
        }
        try {
            if (attempt == 0) {
                webView.evaluateJavascript(
                    "!!document.querySelector('.modal-container')",
                    { result ->
                        if (result == "true") {
                            log("keyboard restore skipped: modal open")
                            webView.postDelayed(
                                { scheduleKeyboardRestore(webView, waitedMs, 1) },
                                1000L
                            )
                        } else {
                            scheduleKeyboardRestore(webView, waitedMs, 1)
                        }
                    }
                )
                return
            }
            if (!webView.hasWindowFocus()) {
                if (attempt < 6) {
                    webView.postDelayed(
                        { scheduleKeyboardRestore(webView, waitedMs, attempt + 1) },
                        300L
                    )
                } else {
                    log("keyboard restore gave up: no window focus")
                }
                return
            }
            webView.requestFocus()
            var shown = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    webView.windowInsetsController
                        ?.show(WindowInsets.Type.ime())
                    shown = true
                } catch (t: Throwable) {
                }
            }
            val imm = webView.context
                .getSystemService(Context.INPUT_METHOD_SERVICE)
                as? InputMethodManager
            // SHOW_FORCED only as retry fallback. Calling both show paths
            // on attempt 1 drives redundant IME/toolbar slide animation.
            if (!shown || attempt > 1) {
                @Suppress("DEPRECATION")
                imm?.showSoftInput(webView, InputMethodManager.SHOW_FORCED)
            }
            log("keyboard restore attempt $attempt insetsController=$shown")
            if (attempt < 4) {
                webView.postDelayed({
                    if (!isKeyboardVisible(webView)) {
                        scheduleKeyboardRestore(webView, waitedMs, attempt + 1)
                    } else {
                        log("keyboard restored and visible")
                    }
                }, 600L)
            }
        } catch (t: Throwable) {
            log("keyboard restore failed: $t")
        }
    }

    private fun isKeyboardVisible(webView: WebView): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            webView.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
        } else {
            val imm = webView.context
                .getSystemService(Context.INPUT_METHOD_SERVICE)
                as? InputMethodManager
            imm?.isActive(webView) == true
        }
    }

    private fun log(message: String) {
        XposedBridge.log("[ObsidianAndroidFixes] $message")
    }

    private companion object {
        const val TARGET_PACKAGE = "md.obsidian"
        const val DEDUPE_WINDOW_MS = 800L
    }
}
