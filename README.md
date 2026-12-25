# Obsidian Android Fixes

LSPosed (Xposed API 82+) module for Obsidian Android (`md.obsidian`).

Package: `com.obsidian.androidfixes` · Min SDK 26 · Target SDK 34 · Kotlin + Gradle

Since 2.0 this module also includes the former
`com.obsidian.keyboardresume` behavior. Disable that old
module when using 2.0 or later, so keyboard restore and
U+FFFC stripping are not duplicated.

## Fixes

Version 2.81 merges the alternate 2.80 audit package: cancel teardrop refresh on touchstart, beforeinput, and keydown, use lastInputMs typing idle, log forced keyboard fallback. Version 2.80 builds on the 2.79 typing counter-scroll fix (counter-scroll now runs only for insertFromPaste, insertFromDrop, and deleteByCut) and closes the remaining audit gaps: hardens refreshSelectionHandleAfterReturn() to cancel on touchstart/beforeinput/keydown, gate on isActiveLeaf, non-composing, and 1500ms typing idle, and trigger only on visibilitychange; gates the 700ms watchdog caretGuard on 1500ms typing idle; restricts placeCaretAtDropPoint to non-hidden/active leaves; and avoids redundant SHOW_FORCED on the first API 30+ keyboard restore attempt when WindowInsetsController.show() succeeds. OBJ stripping/scrub, H1 letter-spacing, CSS, Live Reading, and Parity Guard are untouched.

Version 2.79 gates counter-scroll restore in JsHelper.kt to insertFromPaste, insertFromDrop, and deleteByCut so normal typing no longer oscillates against caretGuard.

Version 2.78 adds a teardrop refresh after app-switch return. AH2 evidence showed nothing reloads, caret, selection, and scroll stay fixed, and the toolbar and keyboard slide in for about 500ms. After 600ms, a non-collapsed selection is re-issued identically once so the native handle redraws at current coordinates. Collapsed caret, CSS, toolbar, Live Reading, Parity Guard, spacing, and scroll restoration are untouched.

Version 2.77 is an audit-fix build for caret and teardrop safety. Paste no longer intercepts file or image pastes, empty cleaned paste deletes the selection, text drop inserts at the drop point, range-targeted beforeinput defers to idle cleanup, stored OBJ cleanup preserves scroll position, Reading DOM cleanup skips active selections, pure-Reading vault cleanup rechecks mode inside vault.process and times out, clipboard label OBJ is stripped, and spans on surviving input text are preserved. No caret-guard, caret-pin, counter-scroll, toolbar, Live Reading, or Parity Guard code is changed.

Version 2.76 adds one targeted startup H1 wrap fix. Cold-start evidence showed CodeMirror width settling from 411px to 411.429px, and that 0.429px threshold made a long H1 unwrap after load. The module sets Live Preview H1 letter-spacing to -0.57px, freeing enough width for the settled wrap during initial layout. No body text, vertical spacing, scroll, toolbar, Live Reading, or Parity Guard behavior is changed; only Live Preview H1 letter-spacing.

Version 2.75 hardens OBJ handling only. Non-cancelable and
composition beforeinput events are deferred to idle cleanup
instead of risking duplicate insertion. Text and HTML drops
containing U+FFFC are cleaned without intercepting file drops.
Paste HTML uses DOMParser. Stored cleanup uses
addToHistory=false when available and never rewrites through
vault.process underneath a live editor. Reading DOM cleanup is
throttled. OBJ scanning waits for 1500ms typing idle. Vault
scrub does not mark done when open notes were skipped, rechecks
open state inside vault.process, and times out hung reads or
writes. TextAttribute hook install and failure are logged. No
UI, parity, caret, scroll, toolbar, CSS, Live Reading, or Parity
Guard behavior is changed.

Version 2.74 hardens the vault OBJ scrub with a per-vault done flag, open-file rechecks before read and write, and no done flag after failures. It was device-proven on Dec 24, 2026: obj-clean removed 10 U+FFFC from the open note and obj-scrub removed the other 123 across 5 files, vault recount 0.

Version 2.73 adds the user-approved one-time vault-wide OBJ
scrub. Four seconds after workspace attach it scans every
markdown file sequentially (yielding every 10 files), skips
files open in a leaf (clean-on-open owns those), and rewrites
only files containing U+FFFC via atomic vault.process, logging
obj-scrub per file and a done summary with scanned, cleaned,
removed, and skippedOpen counts. A localStorage flag
(oaf-obj-vault-scrub-v1) is set only after completion, so an
interrupted scan retries next launch and a completed one never
reruns. Manual rerun from the console:
window.__oafObjVaultScrub(true). No CSS or parity surface is
touched. Installs over signed 2.72/2.71.

Version 2.72 closes the remaining OBJ gaps found in the Dec 22
parity handoff. SanitizingInputConnection now overrides
commitContent (rich-content insertion): the description label is
stripped and every commitContent is logged, since InputContentInfo
carries a Uri and description, no text body. Every stripper path
(commitText, setComposingText, completion, correction,
TextAttribute overloads, clipboard, paste, beforeinput, drop) now
logs obj-strip with its path when it removes U+FFFC, so the
LSPosed log proves which route leaks. Existing-note cleanup now
works in Live Reading: its transactionFilter silently drops plain
docChanged dispatches, so the cleanup dispatch carries
Transaction.addToHistory.of(false) there, verifies the document
actually changed, and falls back to vault.process when a filter
still blocks it. The injected style is back to the exact parity
string (the 2.71 widgetBuffer font-size addition is removed); no
cm-line, header, gutter, or background rules are touched.
Note there were two different 2.71 builds (parity copy without
existing-note cleanup, and the signed cleanup build); 2.72
supersedes both and installs over the signed 2.71.

Version 2.71 removes U+FFFC (OBJ) already stored in a note, not
just OBJ arriving through keyboard, clipboard, or paste. Each
visible markdown leaf is scanned (document-identity cached, so
an unchanged note costs nothing on the 700ms watchdog) and every
U+FFFC is deleted through a normal CodeMirror dispatch, so the
file itself is cleaned and syncs clean. Reading view rendered
text is stripped directly, with a throttled vault.process
fallback when no editor instance exists. Skipped while a modal
is open or an IME composition is active. Notes clean themselves
when opened; there is no vault-wide sweep.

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
   - Since 2.71, injected JS also deletes U+FFFC already stored in
     an open note (see above), which the input-side strippers
     could never reach.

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
The installed release line uses signer certificate SHA-256
`c1220e3175f3270e1fc41b76b41e87a91cefd339870499ba424c6c0d9bfd3d16`.
Builds signed with any other key will not install over it. The
keystore and `keystore.properties` are private, are excluded by
`.gitignore`, and must never be committed or shipped in a source zip.
Download installable APKs from GitHub Releases. Source changes from
other builders should be pushed here, then the release APK is built
and signed with the original key before publishing.
Minification is off so LSPosed can load `HookEntry` by its exact name
from `assets/xposed_init`.
