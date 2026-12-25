# Obsidian Android Fixes, Muse handoff

> **Maintenance rule, mandatory:** update this file with every new discovery, change, edit, build, release, device result, correction, or overturned claim. Add a dated entry to the changelog at the bottom in the same commit as the work. Never leave current version, root cause, or remaining-work sections stale. Mark every claim as device-proven, code/CI-proven only, inferred, or unproven. Never put passwords, tokens, private keys, keystore files, keystore properties values, or any credential value in this public repo.

Last updated: 2026-12-25, America/Chicago.

## 1. What this project is

Obsidian Android Fixes is a Vector/LSPosed module for the user's Obsidian Android app. It fixes problems Obsidian, its WebView/CodeMirror editor, Android IME handling, and the user's vault configuration do not fix on their own:

- U+FFFC OBJECT REPLACEMENT CHARACTER, shown as OBJ boxes, entering notes through typing, composition, paste, clipboard, drop, rich content, and already-persisted note text.
- Live Preview raw markdown staying unrendered or slow to parse.
- Keyboard disappearing on app switch and needing resume.
- Caret, selection teardrop, toolbar, and screen movement while typing, pasting, cutting, adding images, and returning from another app.
- Startup H1 wrap change in one measured cold-start case.
- Reading versus Live Preview layout differences, historically. Current user verdict: UI and parity are good. Do not regress them.

The user is Abdelnasser Abdeljaber, America/Chicago, Galaxy S25 Ultra SM-S938U, GitHub `abdelnasser-tech`. He is a medical student using Obsidian notes heavily. He wants direct work, proof by read-back, no guessing builds, and no claiming a fix from a version bump.

## 2. Identity and current state

- Repo: https://github.com/abdelnasser-tech/obsidian-androidfixes, public.
- Branch: `main`.
- Package: `com.obsidian.androidfixes`.
- Target/scope: `md.obsidian` only.
- Framework on device: Vector v2.2, NeoZygisk, legacy Xposed API 82 module format.
- Obsidian on device, AH2-verified 2026-12-24: 1.16.2, versionCode 438, native interface OFF (`mobileNativeInterface=false`).
- Current delivered and regression-tested module: **2.81, versionCode 89**, commit `e138d87`, release https://github.com/abdelnasser-tech/obsidian-androidfixes/releases/tag/v2.81
- 2.81 APK SHA-256: `bba277ca68af269f886c97fabe6f3b797cb7a49846ca9a4eb7902ff7d3b66a01`, 684,597 bytes, no native libraries, architecture-neutral dex.
- Signer certificate SHA-256 for every install-over build: `c1220e3175f3270e1fc41b76b41e87a91cefd339870499ba424c6c0d9bfd3d16`.
- 2.80, versionCode 88, commit `7ee6e0d`, SHA-256 `bbb89040c5061a7bc0e3d1c2455788f62f9f0643c3886e8dc22de6719e268ad8`.
- 2.79, versionCode 87, commit `19153d6`, SHA-256 `c6142a96c50a1334b6ea07860183339b2be9f6fc3637476e515925babb5eded0`, built and installed by AH2 on device 2026-12-24 21:13 CST.
- There was a local unshipped Muse 2.79 collapsed-caret refresh and an alternate sandbox 2.80 package. Both were superseded. AH2 2.79 is the only 2.79. Alternate 2.80 improvements were merged as 2.81. Never reuse a delivered version number for different code.
- In progress at handoff: user reported white indentation guide lines are inconsistent at deep list levels. Root cause identified in vault CSS fixed guide positions, measurement still owed. See remaining work item 1. No 2.82 build started.

## 3. User standing rules, obey exactly

1. Never use em dashes in replies or drafts. Use commas, periods, or rephrase.
2. UI and Reading versus Live Preview parity are good. No regressions there. Original scope: just fix OBJ. He explicitly reopens narrow areas when he reports a symptom, for example H1 wrap, teardrop, typing jump, indentation guides. A narrow reopening is not permission for broad UI work.
3. In OBJ work, do not change CSS, `swipe-tabs.js`, Live Reading, Parity Guard, scroll restoration, spacing, wrap, or toolbar behavior unless he explicitly reopens it.
4. Combined module owns keyboard resume since v2.0. Old separate `com.obsidian.keyboardresume` stays disabled/absent.
5. Defaults are fine. Do not reintroduce module line-height overrides. Vault CSS itself sets 20px font and 30px line height.
6. Never let `fitImages` touch `img.cm-widgetBuffer`. WidgetBuffer lockdown stays.
7. `pure-black-red.css` and `swipe-tabs.js` stay untouched in module work unless he agrees. They protect tight lists and the tab fraction pill.
8. Device tests: one module at a time, Vector scope `md.obsidian`, install over current build, no uninstall, force-stop Obsidian after install.
9. Never claim fixed from code, CI, a version bump, one sample, or a glance at screenshots. His isolated device test decides. Diff every build against previous delivered build. A version bump is not a fix.
10. Compare paired screenshots line by line, including last line of each paragraph and wrap points.
11. Screenshots alone are not automatically a build request unless current task context clearly continues. Answer what is shown or ask what he wants seen.
12. When he asks for a prompt for AH2, Gemini, or Claude, give the prompt in his framing and stop. When he says implement, implement.
13. Name APK attachments with the real filename ending `.apk`.
14. Deliver a verified APK immediately when assemble finishes. Do not wait for a full builder round. Never ship missing a requested item without flagging it.
15. His repos are his apps. Update directly. Do not stall on cloned-repo approval framing.
16. Background notifications are fully silent. Deliver results in chat when he is awake or returns.
17. Signing material stays outside this public repo, obtained through the user or secure local storage. On 2026-12-24 he ordered a local signing zip delivered for AH2 local work. That does not authorize publishing it. He later asked to include keys in GitHub and was refused because repo is public. Keep refusing public credential publication. Offer private repo or encrypted CI secrets instead.
18. Operit 3 is paused and Obsidian 2 clone is closed. Do not revive either from this project.

## 4. Architecture and key files

- `app/src/main/java/com/obsidian/androidfixes/HookEntry.kt`
  - Xposed entry, package gate `md.obsidian`.
  - WebView constructor/attach hooks, hardware layer enforcement, JS injection on page started/finished and resume, `resumeTimers()`, `invalidate()`.
  - `WebView.onCreateInputConnection` wrapping.
  - ClipboardManager hook inside Obsidian.
  - Keyboard resume: IME visibility tracking, focus restore, WindowInsetsController show, SHOW_FORCED retry fallback since 2.80/2.81.
- `app/src/main/java/com/obsidian/androidfixes/JsHelper.kt`
  - Entire injected JS payload as a Kotlin string. Largest and riskiest file.
  - OBJ paste/beforeinput/drop handling, stored cleanup, vault scrub, Live Preview enforcement, parse nudge, caret guard, dispatch guard, counter-scroll, caret-pin, image fitting, widthdiag, semantic mode-scroll, teardrop refresh, watchdog.
  - Injected style `#oaf-scroll-padding`: scroll-padding-bottom 0, `--autoscroll-padding:0`, widgetBuffer zero size, fold indicator hidden, Live Preview H1 `letter-spacing:-0.57px` since 2.76.
  - Guard rule learned the hard way: log entry and success only after install, guard null roots, never set already-installed before success. Early builds crashed on null head and blocked retry.
- `SanitizingInputConnection.kt`: strips U+FFFC in commitText, setComposingText, commitCompletion, commitCorrection, commitContent label, finish paths, preserves spans with adjusted offsets since 2.77.
- `ObjStripper.kt`: pure stripping helper.
- `MainActivity.kt`: version display only. Update every release.
- `app/build.gradle.kts`: versionCode/versionName, minSdk 26, targetSdk 34, signing config reads local properties outside repo.
- `assets/xposed_init`: `com.obsidian.androidfixes.HookEntry`.
- Manifest: `xposedmodule=true`, `xposedminversion=82`, scope resource `md.obsidian`.

Vault-side owners, not in this repo, that interact with the module:

- `.obsidian/snippets/pure-black-red.css`, 33,039 bytes at 2026-12-24 review, sole typography owner, 427 `!important` rules, fixed 20px/30px, list geometry, indentation guide background gradients Sections 23, 25, 26.
- `.obsidian/snippets/swipe-tabs.js` or vault JS equivalent, unchanged since 2026-12-19 by mtime/hash at review. Swipe tabs, haptics, Clean Paste, folder long-press, auto-focus new notes, plugin auto-update, tab fraction badge. It does call focus for new notes and has a go-to-last-line command, so do not claim zero focus/scroll involvement.
- Live Reading 1.0.7 plugin: same CodeMirror DOM read-only, hides caret/selection layers, native text selection, restores scroll, patches setState. Major parity owner when active. AH2 captures on 2026-12-24 found `.live-reading-cm` count 0 in H1 and reload captures, so it did not own those notes then.
- Parity Guard 0.1.0 plugin: nested-list padding check, click/dblclick handling, possible empty dispatch, requestMeasure, scroll restore, vault JSON write, setState fallback. Known flaw: if nested padding is nonzero from CSS rather than inline style, it can repeatedly dispatch and rewrite its JSON. No evidence it fired in AH2 captures. Parked unless evidence proves owner and user approves.
- `unified-typography-static` is listed enabled in appearance.json but its CSS file is missing from vault. It currently does nothing. Do not restore blindly. Cleanup candidate only with backup and agreement.
- Toolbar: old custom 25-item `mobileToolbarCommands` and `mobileToolbarButtons`, native interface off, no 1.16 formatting keyboard or Markdown Gamepad in docked list. Muscle memory preserved.

## 5. Build, signing, verification, delivery

Signing continuity is existential. Peer builds 2.71 to 2.74 were signed with wrong keys and would not install over installed 2.70. User expects install-over. Always verify signer equals `c1220e31...322d16` before delivery. Never expect uninstall to fix signer mismatch.

Process used on Muse side:

1. Start from current GitHub `main`, read this file and README, check for newer peer/AH2 builds before choosing version.
2. Bump versionName by 0.01 and versionCode by 1 from actual latest pushed source. Update MainActivity and README in same change.
3. Sync source into local build project excluding `.git`, APKs, idsig, signing files, build output.
4. Manual compile path is proven in Muse environment: Kotlin compiler, D8, zipalign, apksigner with local signing material outside repo. Gradle assembleRelease also proven by AH2 on device for 2.79. A clean manual compile does not prove Gradle build for a fresh user, and vice versa. Say which path was used.
5. Verify before delivery:
   - `aapt2 dump badging`: package, versionCode, versionName, label.
   - `apksigner verify --print-certs`: signer SHA-256 exactly `c1220e3175f3270e1fc41b76b41e87a91cefd339870499ba424c6c0d9bfd3d16`.
   - SHA-256 and byte size of APK.
   - Zip contents: manifest, dex, resources, `assets/xposed_init`, signing metadata, no native libraries unless intentionally added. Calling these arm64-v8a APKs is wrong. They are architecture-neutral pure dex and run on arm64-v8a.
   - Dex markers for the specific fix.
   - Source diff against previous delivered version.
   - No signing files, passwords, tokens, APK build output, or local properties in commit.
6. Push clean source to GitHub `main`, create tag `vX.YZ` and GitHub Release, upload signed APK asset named `obsidian-androidfixes-X.YZ.apk`, verify asset size and digest on GitHub. API asset upload returned 401 repeatedly in Muse environment, browser upload with saved GitHub login worked for 2.74 to 2.81. AH2 pushed and released 2.79 from device.
7. Deliver APK in chat immediately with real `.apk` filename, version, signer, hash, what changed, exact device test owed. Do not claim fixed until user reports.
8. Update this HANDOFF.md and README in same commit or immediate follow-up commit.

GitHub public state was verified repeatedly by anonymous clone, raw file read, ls-remote, release download, and search. Gemini failing to fetch the repo is a Gemini fetcher/index limitation, not repo privacy. For Gemini review, provide source zip and diff patches.

## 6. Work done, with evidence level

### OBJ, device-proven for stored cleanup

- 2.71 to 2.74: stored cleanup on note open, Live Reading annotation, vault-wide scrub, per-vault done flag, open-file rechecks, failure counting.
- 2026-12-24 AH2 proof under 2.74: vault U+FFFC recount 0 in 0 files. Prior total 133 in 6 files. obj-clean removed 10 from Hyperprolactinemia, obj-scrub removed other 123 across 5 files, skippedOpen=1, failed=0. User screenshot showed all 10 Hyperprolactinemia OBJ boxes gone, UI unchanged apart from reflow.
- 2.75 OBJ hardening, code-proven, device new-input proof still owed: non-cancelable/composition beforeinput deferred to idle cleanup, text/HTML drop cleanup, DOMParser paste fallback, addToHistory false, no vault rewrite under live editor on dispatch failure, Reading TreeWalker throttle and selection guard later, 1500ms typing-idle OBJ scan, scrub skippedOpen and timeout handling, hook install logging.
- 2.77 audit fixes, code-proven: file/image paste exempt, empty cleaned text deletes selection, range-targeted beforeinput deferred, drop inserts at drop point, stored cleanup scrollTop preservation, clipboard label and span preservation.
- Known tradeoff: literal U+FFFC inside code, inline code, URLs, YAML frontmatter is removed by design. Parser exemption was judged regression risk. Not permanently user-approved beyond delivery explanation.
- New-input OBJ stripping on Obsidian 1.16.2 remains unproven. Regression suite 2026-12-25 could not test it because ADB input with U+FFFC crashed the input tool before reaching editor. No obj-strip log lines were found in searched Vector logs, absence is not proof it never ran.

### Typing jump, root cause proven, fix device-supported

- User reported 2026-12-24 evening: teardrop inconsistent, toolbar needs reload, screen jumps up and down when typing.
- Audit and Gemini review: three competing scroll writers pre-existing since 2.70: caretGuard, dispatch guard stripping scrollIntoView, counter-scroll, plus caret-pin in scoped cases. 2.75 to 2.77 did not introduce typing jump. 2.78 teardrop refresh added risk.
- AH2 evidence proved owner: counter-scroll restored pre-input scrollTop on normal typing, caretGuard then scrolled back. Logs showed counter-scroll delta 49/30/30 alternating with caret gap -44/-25, scrollTop swing +84 in one burst.
- 2.79 fix: counter-scroll only for `insertFromPaste`, `insertFromDrop`, `deleteByCut`. Normal typing no longer restores.
- AH2 device proof: scrollTop monotonic, caret band tight, no counter-scroll lines in targeted window. Regression suite under 2.81: typing jump PASS for IME-commit bursts. Real finger typing on user notes still owed.

### Return, toolbar, teardrop

- AH2 captures prove no page reload on app-switch return: same PID, same activity, single performance.timeOrigin, JS already installed skipping, caret/selection/scroll fixed. Visible effect is roughly 500ms toolbar/keyboard slide-in and redraw/ghosting.
- 2.78 added non-collapsed selection re-issue 600ms after return. It skipped collapsed caret, fired on visibility and focus, lacked composing/typing/touch guards, could trigger selectionchange into caretGuard. Do not call it a complete teardrop fix.
- 2.80/2.81 guards: composing, typing idle 1500ms, touch/beforeinput/keydown cancel, active leaf only, visibility trigger only, watchdog caretGuard typing skip, SHOW_FORCED only retry fallback.
- Regression suite: selected teardrop PASS at settled, keyboard resume PASS, no-reload PASS. Transient slide-in handle position and handle dragging unproven. Collapsed teardrop settled consistent in AH2 capture, user transient inconsistency not pixel-proven.

### H1 startup wrap

- AH2 cold-start proof: CodeMirror width settles 411px to 411.429px, H1 `HbA1c: Insulin Resistance` unwraps, height drops one 47px line, content below shifts 47 CSS px. Live Reading inactive in capture. Fonts already loaded. No other computed style change.
- 2.76 fix: Live Preview H1 letter-spacing -0.57px total, computed was about -0.54px, delta about 0.03px per character. This is a parity change by design, H1 caret/teardrop x and wrap thresholds shift. Arithmetic was estimate, not proof.
- Regression suite: H1 PASS, splash to settled unwrapped, no wrapped phase sampled. Pre-probe transient before first sample remains unproven either way.

### Parity, morph, lists, images

- Long history of Reading versus Live Preview morph and wrap differences under older plugin/CSS/module combinations. AH2 measurements sometimes claimed match while user screenshots still showed wrap difference. User screenshots override AH2 match claims.
- Current strategy: Live Reading same CodeMirror DOM, pure-black-red.css sole typography owner, Parity Guard present, module semantic mode-scroll still present.
- Regression suite 2026-12-25 under 2.81: parity PARTIAL PASS at playground top, identical breaks, scrollTop 0 both, widths 411.429px. Full-note DOM differ not rerun. Blank lines PASS. Images PARTIAL PASS visual square/full-width, numeric spacing not remeasured. Indent guides PARTIAL PASS levels 1 to 3, deeper levels later shown inconsistent by user screenshots.
- Semantic mode-scroll restorer is still present. A 2026-12-21 handoff prepared removal plus requestMeasure nudges, never carried into 2.71 to 2.81. Do not remove without evidence and approval.
- List offset difference was historically recorded and may be changed by current CSS. Pixel effect on 1.16.2 unproven. Do not work on it unless user reopens parity or guide work requires measurement.

### Paste, cut, image caret, raw markdown, keyboard

- Claude caret-pin added in 2.56/2.57 era and kept. No explicit paste/cut/image caret pass recorded through 2.81.
- Regression suite paste/cut PARTIAL: cut attempt produced Copied toast with text intact, clean cut-then-paste round trip not established.
- Raw markdown parse nudge and Live Preview enforcement exist. No explicit pass after recent versions recorded.
- Keyboard resume device-supported in captures and regression suite. Toolbar slide remains visible by design of IME animation.

### TIFF embeds, not a module bug

- User inserted TIFF images 2026-12-24. Obsidian/WebView does not render TIFF inline, shows raw embed in Live Preview and file icon in Reading. Convert to PNG/WebP and update embed. A PNG conversion was delivered in chat. Future automation could be image conversion plugin or module conversion, but user has not ordered module TIFF handling. Do not bundle it into a fix without asking.

## 7. Remaining fixes and bugs, prioritized

### 1. Indentation guide lines inconsistent at deep levels

- Status: open, user reported 2026-12-25 with screenshots. Current in-progress item.
- Symptoms: white vertical guide lines at bullet levels 4, 5, 6 cut through bullet/text, spacing uneven, some lines too close together, level 6 line through the B in Bullet. Levels 1 to 3 look broadly aligned. Numbered level 2 and 3 guides look better than deep bullets.
- Evidence: screenshots show guide x positions drifting relative to bullet x as level increases. Vault CSS Sections 23, 25, 26 draw background gradients at fixed 17, 39, 61, 83px and beyond, 22px step. Actual bullet indent step appears smaller and uneven.
- Root cause: inferred, fixed CSS guide positions do not match actual CodeMirror list padding/text-indent/bullet geometry per level. Not yet measured on device.
- Next steps:
  1. AH2 probe on playground note, Live Preview and Live Reading, levels 1 to 10, bullet, numbered, task.
  2. Measure per level: line padding-left, text-indent, margin-inline-start, bullet/number rect x, text start x, computed background-image guide positions.
  3. Choose one consistent rule, for example guide x equals parent bullet center or fixed offset left of current bullet, whichever matches levels 1 to 3 user-approved look.
  4. Edit only guide background positions in pure-black-red.css Sections 23, 25, 26, or module injected override if user prefers module ownership. Background only, no layout, spacing, wrap, or typography change.
  5. Backup CSS first, hash before/after, screenshot same playground region both modes.
- Verify: guides never cross bullet/text, equal visual rhythm, parity unchanged, wrap unchanged.
- Device test owed: user screenshot levels 1 to 6 both modes.

### 2. Real finger typing confirmation

- Status: unproven final step for typing jump.
- Evidence: IME-commit bursts pass, counter-scroll owner proven and gated.
- Next: user types normally with Yandex in normal notes near toolbar, glide/autocorrect included.
- If jump returns: capture timestamped Vector logs for counter-scroll, caret, AF64 pin, scrollTop stack, toolbarTop, selection, keyboard state during one jumping burst. Owner is whichever log precedes jump frame. Do not guess another scroll change.
- Possible remaining owners: caretGuard 15px gap, dispatch guard threshold, caret-pin settle window, parse nudge/image fitting watchdog, suggestion strip geometry.

### 3. Teardrop transient and dragging

- Status: settled selected and collapsed supported, transient/drag unproven.
- Symptoms historically: inconsistent teardrop during return slide, near toolbar.
- Known risks: 15px caret gap is tight for native handle geometry, 32 to 40px was noted safer but user chose 15px target earlier. Multiple scroll writers can move anchor after native handle placement. Identical selection dispatch does not guarantee native handle redraw.
- Next: capture collapsed and selected handles at return 0/100/300/600ms, handle drag to edge, coordsAtPos, scrollTop, toolbarTop. Only then decide gap change or refresh change. Do not blindly add collapsed re-dispatch.
- Verify: handle stays attached during slide and drag, edge auto-scroll works, no caretGuard fight.

### 4. Paste, cut, image caret round trip

- Status: partial, no clean pass.
- Next: scratch note near bottom, big paste, cut, image add, each with keyboard up. Record caret coords, scrollTop, toolbarTop, keyboard state, Vector caret/pin/counter-scroll logs.
- Fix only proven owner. Caret-pin, counter-scroll paste path, dispatch guard, and image fitting are candidates.
- Verify: caret lands above toolbar, teardrop visible, keyboard stays, no jump after settle timers.

### 5. New OBJ input stripping proof

- Status: stored cleanup proven, new input unproven.
- Next: scratch note tests that actually deliver U+FFFC to editor: Yandex typing/composition if reproducible, paste plain, paste HTML, clipboard, drop text, drop HTML, rich content, voice/scan/drawing if relevant. ADB input crashed input service, do not repeat that method blindly.
- Check Vector obj-strip logs with path and type, note text recount, undo behavior, selection/caret after strip.
- Fix only failing path. Do not touch UI/parity.
- Also decide literal U+FFFC in code/frontmatter policy with user if he cares.

### 6. Double-tap Live Reading to edit

- Status: unproven in 2.81 regression, prior v6 proof 2026-12-22 stands.
- Next: user or AH2 double-tap word in Live Reading, confirm edit mode, word selection, caret, keyboard, scroll stability.
- Owners if fails: Parity Guard dblclick path, Live Reading toggle interception, module Live Preview enforcement.

### 7. Mid-note parity and mode-toggle drift

- Status: top parity partial pass, mid-note drift unmeasured.
- Next: playground and one real note, scroll mid-note, toggle Reading/Live Reading/Live Preview repeatedly, measure scrollTop, top block anchor, wrap breaks, heading/list/image positions.
- Do not change spacing/wrap/CSS unless user reopens and measurement proves owner. Semantic mode-scroll and Parity Guard setState are suspects only with logs.

### 8. Full-note parity DOM differ and image spacing numeric proof

- Status: partial visual only.
- Next: full-note DOM/geometry differ both modes, image pair spacing numeric, list levels, headings, blank lines, code, task, table if present.
- Purpose is regression baseline, not permission to redesign parity.

### 9. Toolbar return ghosting

- Status: no reload proven, slide/ghosting remains user-visible.
- Candidates: IME slide animation, keyboard restore show paths, WebView invalidate/hardware layer/resumeTimers, Capacitor resume relayout, focusin caretGuard.
- 2.81 already reduced redundant SHOW_FORCED. Next test is user return feel under 2.81.
- If still bad: frame capture with timestamps, test removing `webView.invalidate()` in a diagnostic build only, one variable. Do not remove resumeTimers or keyboard restore blindly.

### 10. H1 pre-probe transient

- Status: settled pass, first-paint transient unproven.
- Next: cold start Diabetes note, screen recording from tap, check Resistance line from first paint. Confirm module JS injection timing and injected style presence. Style guard risk: if `#oaf-scroll-padding` already exists in surviving page, old style may persist until force-stop.
- Do not hide until settled. User rejected that as lag.

### 11. Vault cleanup candidates, only with backup and agreement

- Delete AH2 typed `5t5` glyphs in real GLP-1 note before with, if user has not done it. AH2 typed them during reload capture 2026-12-24, deliberately not reverted. Muse cannot edit vault from here unless user provides file or AH2 does it with approval.
- Remove stale `unified-typography-static` enabled entry or restore file deliberately. Do not restore blindly.
- Remove morph probe JSON files from vault root.
- Investigate `.zettel-notes/patches/` writer before deleting.
- Decide Time Machine git integration enabled with no `.git` folder.
- Playground note `morph-playground-20261224.md` stays for stress testing unless user deletes it.
- TIFF files in vault should be converted to PNG/WebP and embeds updated, or left as attachments by user choice.

### 12. Release hygiene and documentation debt

- v2.78 release notes had stale wording from earlier upload. Asset verified, notes only.
- Memory topic file and goal file on Muse side were stale at last audit. This HANDOFF.md is now repo source of truth. Update it every change.
- README must stay aligned with version and claims. No safety or no-regression claim without device proof.
- Regression deliverable hash mismatch 2026-12-25: pasted report hashes did not match uploaded MD/ZIP hashes, entry count differed. Cite uploaded files by their actual hashes, not report hashes.

## 8. Pitfalls and false leads, do not repeat

- Guessing iterations Dec 19 to 21: builds shipped while injected script crashed and never ran, version bumps with no functional diff, morph fixes without root cause, hide-until-settled masking rejected as lag, Obsidian 2 clone closed by user.
- Claiming no regression from diff alone. Competing scroll owners already fought, device geometry decides winner per frame.
- Claiming nothing reloads means nothing is wrong. Toolbar/keyboard slide and ghosting are real user-visible effects even with same PID/page.
- Treating AH2 measurements as overriding user screenshots. They do not.
- Treating Gemini or pasted audits as truth without checking code. Verify line claims, correct errors plainly. Example: H1 letter-spacing delta is about 0.03px per character from computed value, not 0.57px compression per character.
- Yandex causation for U+FFFC is unproven. Same typing jump with Samsung pointed to Obsidian/CodeMirror.
- Clipboard hook coverage is not proof WebView paste always uses hooked Java path.
- `editor.cm` is documented access pattern but untyped. Live Preview detection and state values are empirical internals.
- Native interface on would likely break old toolbar/navbar CSS and swipe-tabs selectors. Inference, not device test. Keep native interface off until module proven and user decides.
- Parity Guard and Live Reading are powerful owners. Do not blame or exonerate them without capture showing active state and logs.
- Counter-scroll was originally meant to prevent jump and became jump owner on normal typing. Any scroll writer must be sequenced against caretGuard, dispatch guard, caret-pin, and native CodeMirror reveal.
- Identical selection dispatch can trigger selectionchange and caretGuard. It is not harmless by definition.
- SHOW_FORCED plus WindowInsetsController.show on same attempt is redundant animation risk. SHOW_FORCED is deprecated and neither show path guarantees settled layout.
- Hardware layer enforcement benefit is unproven and can cost RAM/performance. Do not claim GPU benefit.
- Public repo plus signing material equals permanent signing compromise. Deleting later does not undo clones/forks.

## 9. How to continue cold

1. Read this file, README, latest commits, latest release, and user latest symptom.
2. Verify installed version/signer/scope from device evidence if available. Do not assume chat state is current.
3. Reproduce or measure before building. For scroll/teardrop/toolbar, get timestamped logs and geometry. For CSS guides, get per-level measurements.
4. Change one proven owner at a time. Diff against previous delivered build.
5. Build, sign with original signer, verify badging/signer/hash/dex markers, push source, tag, release, upload asset, verify digest.
6. Deliver APK immediately with exact device test. Update README and this file with dated changelog.
7. Wait for user device verdict before claiming fixed or stacking another guessed change.

## 10. Changelog

- 2026-12-25: HANDOFF.md created at user order for seamless Muse continuation. Current state 2.81 installed/regression-tested, indentation guide inconsistency open and unmeasured, real finger typing and other device tests owed as listed.
- 2026-12-24: 2.81 merged alternate audit package, commit `e138d87`, release asset verified. Regression suite under 2.81 reported passes/partials/unproven listed above.
- 2026-12-24: 2.80 return/typing hardening, commit `7ee6e0d`, release asset verified.
- 2026-12-24: AH2 proved typing jump owner counter-scroll versus caretGuard, built/installed/released 2.79 commit `19153d6`, keystore used locally and not committed.
- 2026-12-24: 2.78 teardrop refresh, 2.77 audit fixes, 2.76 H1 letter-spacing, 2.75 OBJ hardening, 2.74 stored OBJ cleanup proven vault-wide.
- 2026-12-24: Public repo created, signing continuity established, wrong-signer peer builds superseded.
