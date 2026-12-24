# Obsidian Android Fixes

LSPosed (Xposed API 82+) module for Obsidian Android (`md.obsidian`).

Package: `com.obsidian.androidfixes` · Min SDK 26 · Target SDK 34 · Kotlin + Gradle

Since 2.0 this module also includes the former
`com.obsidian.keyboardresume` behavior. Disable that old
module when using 2.0 or later, so keyboard restore and
U+FFFC stripping are not duplicated.

## Fixes

Version 2.20 diagnostic logging in fitImagesToWidth.

Version 2.19 widens embed parents with overflow visible,
caret guard also runs from watchdog.

Version 2.18 caret dispatch uses y start when caret
above top edge, y end otherwise.

Version 2.17 sets Obsidian --autoscroll-padding to 5px,
caret dispatch uses y end with computed yMargin, image
fit marker versioned so stale dataset cannot skip fix.

Version 2.16 caret guard pre-positions at 80px gap
above toolbar matching typing resting position, timers
cancelled on touchmove and beforeinput, composing skip,
diagnostic gap logging.

Version 2.15 image fit sets minWidth and maxWidth in
px, since maxWidth 100 percent meant 100 percent of the
narrow embed parent and capped portrait images.

Version 2.14 overrides cm-scroller scroll-padding-bottom
to 24px. The 80px CSS value made the browser scroll on
every keypress even with caret visible, causing jump.

Version 2.13 fits embedded images to full content
width in Live Preview via inline style plus one
requestMeasure, run in watchdog, on resize, and on
image load. Never touches list DOM or CSS.

Version 2.12 caret guard uses CodeMirror native
scrollIntoView effect via cm.constructor, with retries
at 60, 300, and 700ms for keyboard animation. Manual
scrollTop fought CM scroll anchoring and was reverted.

Version 2.11 caret guard skips for 400ms after typing,
since CodeMirror already scrolls on type and guarding
then double-scrolled the caret too high.

Version 2.10 fixes caret guard snap-back: touchend
listener removed, lastCaretHead gate so scrolling never
triggers, toolbar must be visible on screen.

Version 2.9 adds a caret guard: debounced selection,
touchend, and focus listeners scroll a collapsed caret
above the mobile toolbar before typing, fixing the
caret and teardrop jump on first keypress. Paused in
modals, never moves focus or keyboard.

Version 2.8 never runs the preview bounce while the
editor has focus, so paste cannot drop the keyboard.
Parse nudging still runs while focused; the bounce
retries on a later watchdog pass once unfocused.

Version 2.7 pauses the watchdog entirely while a modal
such as Settings is open, and never passes active true
then, so a background flip or bounce cannot pull the user
out of Settings back to a note.

Version 2.6 tracks IME visibility with a global layout
listener instead of setOnApplyWindowInsetsListener, so the
app's own insets handling for edge-to-edge and keyboard
padding is never replaced.

Version 2.5 adds a 1500ms IME visibility window, never
overwrites a captured keyboard-open state back to false in
the same pause cycle, and restores with SHOW_FORCED plus
WindowInsetsController, since SHOW_IMPLICIT is frequently
ignored by WebView on resume.

Version 2.4 fixes keyboard resume capture: IME visibility
is tracked continuously via window insets while focused,
because the system hides the IME before focus loss fires.
Restore retries with WindowInsetsController plus
showSoftInput and logs each capture and attempt.

Version 2.3 explicitly skips deferred leaves
(leaf.isDeferred, Obsidian 1.7.2+) and caps parse target at
viewport + 100000 chars, matching CodeMirror's background
limit, so very long notes do not pay for full-document
parsing. Scrolling re-triggers further slices.

Version 2.2 stops tab stealing: setViewState is never
called with active true. Flips and bounces pass
active only for the most recent leaf, and hidden background
leaves are skipped entirely until they become active.

Version 2.1 follows the upstream bug analysis (Obsidian
forum thread 121629): CodeMirror's focus-gated ParseWorker
stops mid-note while unfocused and Live Preview decorations
never rebuild past the parsed point. The helper now parses
to the end of the note in 40ms idle slices, repeating until
covered, with throttled [OAF] diag logging of tree length,
document length, viewport, raw state, and focus.

Version 2.0 merges com.obsidian.keyboardresume into this
module: keyboard state is tracked on window focus loss and
restored on return only after Live Preview flips or view
bounces settle (700ms quiet, 2s cap), with a single OBJ
input wrapper instead of the previous double wrap. Disable
the old keyboard module when using 2.0.

Version 1.6 fixes scroll restoration after a view bounce to
use the new editor instance scrollDOM, and treats plain
bullets as a weak raw signal requiring two or more raw bullet
lines, so a single legitimate asterisk line cannot trigger a
refresh while genuinely unrendered lists still do.

Version 1.5 covers plain bullet lines and embeds on the
active line: raw detection matches any unrendered list marker,
checks embeds even on the cursor line (they render there in
Live Preview), scans all rendered lines, and note switching
(file-open / active-leaf-change) nudges at 0, 300, and 1000ms.

Version 1.4 fixes raw markdown staying unrendered after paste:
the raw check now also matches bold list items, bold markers,
and image embeds on non-active, non-code lines; paste and
paste-input events nudge parsing at 0, 80, and 250ms; and if
raw markdown survives a parse and redraw, the leaf bounces
through Reading view back to Live Preview (cooldown raised
to 30 seconds in 1.5),
preserving scroll and cursor, without moving focus.

Version 1.3 fixes a watchdog bug found in audit: the raw
heading check now skips the active cursor line (.cm-active),
where Live Preview intentionally shows markers, is scoped to
the editor contentDOM, and raw-markdown redraws are single-shot
and throttled to once per 3 seconds per editor instead of
looping across 12 frames.

Version 1.2 strengthens Live Preview enforcement after device
reports that notes still opened as raw markdown: a 700ms watchdog
turns the livePreview config back on if it flips off, flips any
markdown leaf stuck in Source mode back to Live Preview, nudges
parsing on all markdown leaves across repeated frames, and
re-injects the helper on every Activity resume. JS diagnostics
are bridged to the LSPosed log with an [OAF] prefix. Note: this
means deliberately toggling a note to Source mode will flip
back to Live Preview.

1. **U+FFFC (OBJ) stripping**
   - Wraps the WebView `InputConnection` and strips U+FFFC in
     `commitText` and `setComposingText` (so `finishComposingText` can
     only commit already-clean text), plus `commitCompletion` and
     `commitCorrection`. The API 33+ `TextAttribute` overloads and
     API 34+ `replaceText`, which bypass the 2-arg methods, are
     hooked reflectively on `InputConnectionWrapper`. Concrete
     WebView subclass overrides of `onCreateInputConnection`
     (CapacitorWebView can return its own connection without calling
     super) are hooked as instances are constructed.
   - Hooks `ClipboardManager.getPrimaryClip()` and returns a sanitized
     copy when plain text or HTML contains U+FFFC, preserving label,
     MIME types, URIs, and intents.
   - Injected JS adds capture-phase `paste` and `beforeinput` listeners
     that strip U+FFFC and insert via `execCommand('insertText')`,
     preserving CodeMirror undo history and the current mode.

2. **Live Preview rendering / unfocused parse freeze**
   - Forces `View.LAYER_TYPE_HARDWARE` on WebViews (constructors,
     attach, and any later `setLayerType` downgrade attempt).
   - `WebView.onResume()` resumes rendering timers immediately and
     re-injects the JS helper if the page lacks it.
   - JS injected on `WebViewClient.onPageFinished` (including the
     concrete Capacitor client subclass override, hooked via
     `setWebViewClient` without wrapping the client) listens to
     `file-open`, `active-leaf-change`, `visibilitychange`, and
     rAF-throttled `scroll`. For a Live Preview `MarkdownView`
     (`mode === "source"`, `state.source !== true`), only when the
     syntax tree lags behind the viewport
     (`syntaxTree(cm.state).length < cm.viewport.to`), it parses
     in 40ms idle slices toward a target capped at
     viewport + 100000 chars (2.1, capped in 2.3), then
     `cm.dispatch({})` and `cm.requestMeasure()`.
     Fully parsed notes are left alone.
     It first tries `require("@codemirror/language")`; on Obsidian
     mobile that require is provided to plugins by the plugin loader
     and is not guaranteed for injected scripts, so when it is
     unavailable the script locates CodeMirror's LanguageState parse
     context in `cm.state.values` and drives the same bounded parse
     (`updateViewport` / `isDone` / `work(40, target)`) that
     `ensureSyntaxTree` performs internally.
     The script never moves focus. Since 1.2 it does change
     view state to enforce Live Preview, as described above.

3. **Selection-scroll edge helper**
   - While a non-collapsed selection exists, `touchmove` within 56px
     of the `.cm-scroller` / `.markdown-preview-view` top or bottom
     edge nudges `scrollTop` per animation frame (6 to 20px/frame by
     depth). Stops immediately on `touchend` / `touchcancel` or when
     the finger leaves the edge zone.

## Install

1. Install the APK.
2. In LSPosed, enable **Obsidian Android Fixes** and keep the scope
   set to Obsidian (`md.obsidian`).
3. Disable the old `com.obsidian.keyboardresume` module if present.
4. Force-stop and reopen Obsidian.

## Build

Requires JDK 17 and Android SDK platform 34 (AGP 8.13.2, Kotlin 2.3.21, Gradle 8.14.9). AGP 8.13 defaults to build-tools 35.0.0 regardless of compileSdk; Gradle auto-downloads it only when SDK licenses are already accepted.

```sh
./gradlew assembleRelease
```

Release signing reads `keystore.properties` in the project root
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) when present.
Minification is off so LSPosed can load `HookEntry` by its exact name
from `assets/xposed_init`.
