package com.obsidian.androidfixes

/**
 * JavaScript injected into the Obsidian WebView via evaluateJavascript.
 *
 * Hard rules honored by this script:
 * - It never moves focus and never opens the keyboard.
 * - Live Preview is enforced: if Obsidian drops a note into raw
 *   Source mode or the livePreview config flips off, the watchdog
 *   flips it back (added in 1.2 after device reports that the
 *   parse nudge alone was not strong enough).
 * - Live Preview parsing is bounded: only when the syntax tree lags behind
 *   the viewport, and never more than viewport + 4000 chars, with a 50ms
 *   budget, inside requestAnimationFrame.
 * - Paste / beforeinput stripping inserts through execCommand insertText so
 *   CodeMirror undo history stays intact.
 */
internal object JsHelper {

    val SCRIPT: String = """
(function () {
  'use strict';
  try { console.log('[OAF] script evaluated'); } catch (e) {}
  if (window.__obsidianAndroidFixesInstalled) {
    try { console.log('[OAF] already installed, skipping'); } catch (e) {}
    return;
  }
  var oafRoot = document.head || document.documentElement;
  if (!oafRoot) {
    try { console.log('[OAF] DOM not ready, retrying in 150ms'); } catch (e) {}
    setTimeout(function () {
      try {
        var retryRoot = document.head || document.documentElement;
        if (retryRoot && !window.__obsidianAndroidFixesInstalled) {
          window.__obsidianAndroidFixesRetry = true;
          console.log('[OAF] DOM ready on retry, awaiting re-injection');
        }
      } catch (e) {}
    }, 150);
    return;
  }
  try { console.log('[OAF] helper installing'); } catch (e) {}
  try {

  var OBJ = String.fromCharCode(0xFFFC);
  var EDGE_PX = 56;
  var PARSE_AHEAD = 4000;
  var PARSE_BUDGET_MS = 50;

  function stripObj(s) {
    if (!s || s.indexOf(OBJ) === -1) return s;
    return s.split(OBJ).join('');
  }
  function hasObj(s) {
    return !!s && s.indexOf(OBJ) !== -1;
  }

  /* ---------------------------------------------------------------
     Fix 1 (JS side): strip U+FFFC on paste and beforeinput.
     Capture phase so Obsidian/CodeMirror never sees the character.
     Insertion goes through execCommand('insertText'), which the
     contenteditable editor handles as a normal edit, preserving
     undo history and the current mode.
     --------------------------------------------------------------- */
  var insertingCleanText = false;
  var lastObjInputMs = 0;
  var objComposing = false;
  document.addEventListener('beforeinput', function () {
    lastObjInputMs = Date.now();
  }, true);
  document.addEventListener('input', function () {
    lastObjInputMs = Date.now();
  }, true);
  document.addEventListener('compositionstart', function () {
    objComposing = true;
    lastObjInputMs = Date.now();
  }, true);
  document.addEventListener('compositionend', function () {
    objComposing = false;
    lastObjInputMs = Date.now();
  }, true);
  function htmlToText(html) {
    try {
      var doc = new DOMParser().parseFromString(stripObj(html), 'text/html');
      return (doc && doc.body && doc.body.textContent) || '';
    } catch (e) { return ''; }
  }
  function cleanDataTransferText(dt) {
    var plain = '';
    var html = '';
    try { plain = dt.getData('text/plain') || ''; } catch (e) {}
    try { html = dt.getData('text/html') || ''; } catch (e2) {}
    if (!hasObj(plain) && !hasObj(html)) return null;
    var clean = stripObj(plain);
    if (!clean && html) clean = htmlToText(html);
    return clean;
  }

  function insertCleanText(text) {
    if (!text) {
      // Pasting only OBJ over a selection should delete the selection,
      // matching native paste of empty cleaned content.
      try { return document.execCommand('delete', false, null); }
      catch (eDel) { return false; }
    }
    insertingCleanText = true;
    try {
      return document.execCommand('insertText', false, text);
    } catch (e) {
      return false;
    } finally {
      insertingCleanText = false;
    }
  }

  document.addEventListener('paste', function (e) {
    if (insertingCleanText) return;
    var cd = e.clipboardData;
    if (!cd) return;
    // Never convert a file/image paste to text.
    try {
      if (cd.files && cd.files.length) return;
      var pasteTypes = cd.types || [];
      for (var pt = 0; pt < pasteTypes.length; pt++) {
        if (pasteTypes[pt] === 'Files') return;
      }
    } catch (eFiles) {}
    var plain = '';
    var html = '';
    try { plain = cd.getData('text/plain') || ''; } catch (err) {}
    try { html = cd.getData('text/html') || ''; } catch (err2) {}
    if (!hasObj(plain) && !hasObj(html)) return;

    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();

    var clean = stripObj(plain);
    try { console.log('[OAF] obj-strip path=paste plainRemoved=' +
      (plain.length - clean.length) + ' htmlHadObj=' + hasObj(html)); } catch (eLog) {}
    if (!clean && html) clean = htmlToText(html);
    insertCleanText(clean);
  }, true);

  document.addEventListener('beforeinput', function (e) {
    if (insertingCleanText) return;
    var type = e.inputType || '';
    var composition = objComposing || e.isComposing ||
      type === 'insertCompositionText' || type === 'deleteCompositionText';
    // Composition beforeinput is not reliably cancelable. Intercepting
    // it and inserting cleaned text can duplicate the original text.
    // Let it land; idle clean-on-open removes any OBJ afterward.
    if (composition || e.cancelable === false) {
      if (hasObj(e.data)) {
        try { console.log('[OAF] obj-strip path=beforeinput-deferred type=' +
          type + ' cancelable=' + !!e.cancelable); } catch (eLog) {}
      }
      return;
    }
    var data = e.data;
    if (hasObj(data) && type !== 'insertText' &&
        type !== 'insertReplacementText') {
      // Unknown/range-targeted input types are not safely replaceable
      // with insertText at the current selection. Defer to idle cleanup.
      try { console.log('[OAF] obj-strip path=beforeinput-deferred type=' +
        type + ' reason=target-range'); } catch (eLog2) {}
      return;
    }
    if (hasObj(data)) {
      try { console.log('[OAF] obj-strip path=beforeinput type=' +
        type); } catch (eLog) {}
      e.preventDefault();
      e.stopPropagation();
      e.stopImmediatePropagation();
      insertCleanText(stripObj(data));
      return;
    }
    if ((type === 'insertFromPaste' || type === 'insertFromDrop') && e.dataTransfer) {
      var cleanDrop = cleanDataTransferText(e.dataTransfer);
      if (cleanDrop !== null) {
        try { console.log('[OAF] obj-strip path=beforeinput-drop type=' +
          type); } catch (eLog) {}
        e.preventDefault();
        e.stopPropagation();
        e.stopImmediatePropagation();
        insertCleanText(cleanDrop);
      }
    }
  }, true);

  function placeCaretAtDropPoint(e) {
    try {
      var leaves = getMarkdownLeaves();
      for (var i = 0; i < leaves.length; i++) {
        var leaf = leaves[i];
        if (!leaf || !leaf.view || leaf.isDeferred) continue;
        if (!isActiveLeaf(leaf) && leafIsHidden(leaf)) continue;
        var cm = cmOfStrict(leaf.view);
        if (!cm || typeof cm.posAtCoords !== 'function') continue;
        var pos = cm.posAtCoords({ x: e.clientX, y: e.clientY });
        if (pos == null) continue;
        cm.dispatch({ selection: { anchor: pos } });
        return true;
      }
    } catch (ePos) {}
    return false;
  }

  document.addEventListener('drop', function (e) {
    if (insertingCleanText || !e.dataTransfer) return;
    // Never intercept file or image drops. Text-only drops containing
    // OBJ are replaced with cleaned plain text.
    try {
      if (e.dataTransfer.files && e.dataTransfer.files.length) return;
      var types = e.dataTransfer.types || [];
      for (var i = 0; i < types.length; i++) {
        if (types[i] === 'Files') return;
      }
    } catch (eTypes) {}
    var clean = cleanDataTransferText(e.dataTransfer);
    if (clean === null) return;
    // Insert at the drop point, not the old caret. If the drop point
    // cannot be resolved, let native drop run and idle cleanup remove OBJ.
    if (!placeCaretAtDropPoint(e)) return;
    try { console.log('[OAF] obj-strip path=drop'); } catch (eLog) {}
    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();
    insertCleanText(clean);
  }, true);

  /* ---------------------------------------------------------------
     Fix 2 (JS side): unfreeze Live Preview rendering.
     When a note opens unfocused, CodeMirror's parse worker can stall
     before the viewport is parsed, leaving raw markdown visible.
     Nudge parsing, bounded to viewport + 4000 chars, only while the
     syntax tree actually lags behind the viewport.
     --------------------------------------------------------------- */
  var languageModule = null;
  var languageModuleLastTry = 0;

  function getLanguageModule() {
    if (languageModule) return languageModule;
    // Retry at most every 5s instead of giving up permanently: the
    // module loader may appear after this script first runs. Note
    // that on Obsidian mobile, require for built-in modules is
    // provided to plugins by Obsidian's plugin loader and is not
    // guaranteed to exist for injected scripts, so this can
    // legitimately keep failing; getParseContext below is the
    // fallback for that case.
    var now = Date.now();
    if (now - languageModuleLastTry < 5000) return null;
    languageModuleLastTry = now;
    try {
      var req = window.require;
      if (typeof req !== 'function') return null;
      languageModule = req('@codemirror/language');
    } catch (e) {
      languageModule = null;
    }
    return languageModule;
  }

  var stateModule = null;
  var stateModuleLastTry = 0;
  function getStateModule() {
    if (stateModule) return stateModule;
    var now = Date.now();
    if (now - stateModuleLastTry < 5000) return null;
    stateModuleLastTry = now;
    try {
      var req = window.require;
      if (typeof req !== 'function') return null;
      stateModule = req('@codemirror/state');
    } catch (e) {
      stateModule = null;
    }
    return stateModule;
  }

  // Fallback when require('@codemirror/language') is unavailable:
  // locate CodeMirror's LanguageState value in the editor state.
  // It carries the parse context (tree, treeLen, work, isDone,
  // updateViewport), which is exactly what ensureSyntaxTree uses
  // internally, so the same bounded parse can be driven directly.
  // Shape-checked and guarded; returns null if internals change.
  function getParseContext(cm) {
    try {
      var values = cm.state.values;
      if (!values || typeof values.length !== 'number') return null;
      for (var i = 0; i < values.length; i++) {
        var v = values[i];
        if (v && v.tree && typeof v.tree.length === 'number' &&
            v.context && typeof v.context.treeLen === 'number' &&
            typeof v.context.work === 'function' &&
            typeof v.context.isDone === 'function' &&
            typeof v.context.updateViewport === 'function') {
          return v.context;
        }
      }
    } catch (e) {}
    return null;
  }

  function log(msg) {
    try { console.log('[OAF] ' + msg); } catch (e) {}
  }

  function getMarkdownLeaves() {
    var leaves = [];
    try {
      var app = window.app;
      if (!app || !app.workspace) return leaves;
      if (typeof app.workspace.getLeavesOfType === 'function') {
        leaves = app.workspace.getLeavesOfType('markdown') || [];
      }
      if (!leaves.length) {
        var leaf = null;
        if (typeof app.workspace.getMostRecentLeaf === 'function') {
          leaf = app.workspace.getMostRecentLeaf();
        }
        if (!leaf) leaf = app.workspace.activeLeaf;
        if (leaf) leaves = [leaf];
      }
    } catch (e) {}
    return leaves;
  }

  function modalOpen() {
    try {
      var modals = document.querySelectorAll('.modal-container, .modal');
      for (var i = 0; i < modals.length; i++) {
        if (modals[i].offsetParent !== null ||
            (modals[i].getClientRects &&
             modals[i].getClientRects().length > 0)) return true;
      }
    } catch (e) {}
    return false;
  }

  function isActiveLeaf(leaf) {
    if (modalOpen()) return false;
    try {
      var ws = window.app && window.app.workspace;
      if (!ws || !leaf) return false;
      if (typeof ws.getMostRecentLeaf === 'function' &&
          ws.getMostRecentLeaf() === leaf) return true;
      return ws.activeLeaf === leaf;
    } catch (e) { return false; }
  }

  function leafIsHidden(leaf) {
    try {
      var el = leaf && leaf.view && leaf.view.containerEl;
      if (!el) return false;
      return el.offsetParent === null &&
        (!el.getClientRects || el.getClientRects().length === 0);
    } catch (e) { return false; }
  }

  function viewState(view) {
    var state = {};
    try { state = (typeof view.getState === 'function' && view.getState()) || {}; } catch (e) {}
    var mode = null;
    try { mode = (typeof view.getMode === 'function' && view.getMode()) || state.mode; } catch (e2) {}
    return { state: state, mode: mode };
  }

  function cmOf(view) {
    var cm = null;
    if (view.editor && view.editor.cm) cm = view.editor.cm;
    else if (view.cm) cm = view.cm;
    else if (view.editMode && view.editMode.cm) cm = view.editMode.cm;
    if (!cm) {
      try {
        var els = document.querySelectorAll('.cm-editor');
        for (var i = 0; i < els.length; i++) {
          var cand = els[i].cmView && (els[i].cmView.view || els[i].cmView);
          if (cand && cand.state && cand.viewport) { cm = cand; break; }
        }
      } catch (e) {}
    }
    if (!cm || !cm.state || !cm.state.doc || !cm.viewport) return null;
    return cm;
  }

  /* ---------------------------------------------------------------
     Fix 1b (2.71): remove U+FFFC that is ALREADY in a note.
     The input/clipboard/paste strippers only stop new OBJ from
     entering through those routes. OBJ already stored in the file
     (pasted before the module, synced from another device, written
     by a plugin or an external editor) rendered forever as dashed
     OBJ boxes, e.g. two before a bold span and three before a
     heading line. So scan each visible markdown leaf's document
     and delete every U+FFFC through a normal CodeMirror dispatch:
     selection maps through the changes, cleanup is excluded from
     undo history when the state module is available, and Obsidian
     saves/syncs the cleaned file.
     Every note therefore cleans itself when opened; there is no
     vault-wide sweep and no sync storm. Reading view has no
     contenteditable to protect, so its rendered text nodes are
     stripped directly for an immediate visual fix, with a
     vault.process fallback when no editor instance exists.
     Never touches .cm-content DOM text nodes: CodeMirror owns
     that DOM and would read the mutation back as a user edit.
     --------------------------------------------------------------- */
  var objCleanDocSeen = (typeof WeakMap === 'function') ? new WeakMap() : null;
  var objPreviewLastWalk = (typeof WeakMap === 'function') ? new WeakMap() : null;
  var objVaultInFlight = {};
  var objVaultLastTry = {};

  // Merge consecutive U+FFFC into one deletion range each.
  // Returns { changes: [{from,to}...], count: totalChars }.
  function buildObjChanges(text) {
    var changes = [];
    var count = 0;
    var i = text.indexOf(OBJ);
    while (i !== -1) {
      var j = i + 1;
      while (j < text.length && text.charAt(j) === OBJ) j++;
      changes.push({ from: i, to: j });
      count += (j - i);
      i = text.indexOf(OBJ, j);
    }
    return { changes: changes, count: count };
  }

  // Strict editor lookup for cleaning: no DOM fallback, so a
  // preview leaf can never dispatch into another leaf's editor.
  function cmOfStrict(view) {
    var cm = null;
    if (view.editor && view.editor.cm) cm = view.editor.cm;
    else if (view.cm) cm = view.cm;
    else if (view.editMode && view.editMode.cm) cm = view.editMode.cm;
    if (!cm || !cm.state || !cm.state.doc || typeof cm.dispatch !== 'function') {
      return null;
    }
    return cm;
  }

  function stripPreviewDom(leaf) {
    // Reading view only. Returns how many U+FFFC were removed
    // from rendered text nodes. Throttled per leaf so the 700ms
    // watchdog does not walk every text node forever.
    var nowWalk = Date.now();
    if (objPreviewLastWalk && leaf &&
        nowWalk - (objPreviewLastWalk.get(leaf) || 0) < 5000) return 0;
    var removed = 0;
    try {
      var root = leaf.view && leaf.view.containerEl;
      if (!root || !root.querySelector) return 0;
      var preview = root.querySelector('.markdown-preview-view');
      if (!preview) return 0;
      // Do not mutate text nodes under an active Reading selection;
      // native teardrop anchors can collapse or shift.
      try {
        var sel = window.getSelection && window.getSelection();
        if (sel && !sel.isCollapsed && sel.anchorNode &&
            preview.contains(sel.anchorNode)) return 0;
      } catch (eSel) {}
      if (objPreviewLastWalk && leaf) objPreviewLastWalk.set(leaf, nowWalk);
      var walker = document.createTreeWalker(preview, NodeFilter.SHOW_TEXT);
      var node;
      while ((node = walker.nextNode())) {
        var v = node.nodeValue;
        if (v && v.indexOf(OBJ) !== -1) {
          var clean = stripObj(v);
          removed += (v.length - clean.length);
          node.nodeValue = clean;
        }
      }
    } catch (e) {}
    return removed;
  }

  function cleanObjInLeaf(leaf) {
    if (!leaf || !leaf.view || leaf.isDeferred) return;
    if (!isActiveLeaf(leaf) && leafIsHidden(leaf)) return;
    var vs = viewState(leaf.view);
    var path = '';
    try { path = (leaf.view.file && leaf.view.file.path) || ''; } catch (e) {}
    var cm = cmOfStrict(leaf.view);
    if (cm) {
      // Do not dispatch into an active IME composition; the
      // watchdog retries once composition ends.
      if (cm.composing) return;
      var doc = cm.state.doc;
      // CodeMirror docs are immutable: same object means the
      // document has not changed since the last clean check.
      if (objCleanDocSeen && objCleanDocSeen.get(cm) === doc) {
        if (vs.mode === 'preview') stripPreviewDom(leaf);
        return;
      }
      var text = '';
      try { text = doc.toString(); } catch (e2) { return; }
      if (text.indexOf(OBJ) === -1) {
        if (objCleanDocSeen) objCleanDocSeen.set(cm, doc);
        if (vs.mode === 'preview') stripPreviewDom(leaf);
        return;
      }
      var built = buildObjChanges(text);
      if (!built.changes.length) return;
      // Live Reading (2.72): its transactionFilter blocks docChanged
      // transactions unless they carry allowLiveReadingChange, are
      // remote, or have addToHistory === false with no userEvent.
      // A plain {changes} dispatch is silently dropped there, which
      // is why OBJ survived in Live Reading. Annotate accordingly
      // when the leaf is in Live Reading; the deletion then is not
      // in undo history, which is fine for a placeholder character.
      var spec = { changes: built.changes };
      var liveReading = false;
      try {
        var rootEl = leaf.view.containerEl;
        liveReading = !!(rootEl && rootEl.querySelector &&
          rootEl.querySelector('.live-reading-cm')) ||
          (cm.contentDOM &&
           cm.contentDOM.getAttribute('contenteditable') === 'false');
      } catch (eLR) {}
      var stateMod = getStateModule();
      if (stateMod && stateMod.Transaction &&
          stateMod.Transaction.addToHistory) {
        spec.annotations = stateMod.Transaction.addToHistory.of(false);
      } else if (liveReading) {
        // Without addToHistory=false, Live Reading may block the
        // dispatch. Do not rewrite the file under a live editor;
        // retry on a later idle pass.
        log('obj-clean deferred liveReading annotation unavailable for ' +
            (path || '?'));
        return;
      }
      var scrollEl = null;
      var scrollBefore = 0;
      try {
        scrollEl = cm.scrollDOM || null;
        if (scrollEl) scrollBefore = scrollEl.scrollTop;
      } catch (eScroll) {}
      try {
        cm.dispatch(spec);
        // Keep the viewport anchored during idle cleanup so deleting
        // OBJ above the caret does not fling the screen or teardrop.
        if (scrollEl && scrollEl.scrollTop !== scrollBefore) {
          scrollEl.scrollTop = scrollBefore;
        }
      } catch (e3) {
        // Never vault.process underneath a live editor after a failed
        // dispatch. It can fight unsaved edits. Retry when idle.
        log('obj-clean dispatch failed, deferred for ' +
            (path || '?') + ': ' + e3);
        return;
      }
      // Verify, do not assume: a transaction filter can drop the
      // change without throwing. If OBJ is still in the document,
      // clean the file through vault.process instead; Obsidian
      // reloads the leaf from disk and Live Reading rerenders.
      var after = '';
      try { after = cm.state.doc.toString(); } catch (e4) {}
      if (after.indexOf(OBJ) !== -1) {
        log('obj-clean dispatch blocked, deferred (liveReading=' +
            liveReading + ') for ' + (path || '?'));
        if (vs.mode === 'preview') stripPreviewDom(leaf);
        return;
      }
      if (objCleanDocSeen) objCleanDocSeen.set(cm, cm.state.doc);
      log('obj-clean removed ' + built.count + ' U+FFFC from ' +
          (path || 'open note') + ' liveReading=' + liveReading);
      if (vs.mode === 'preview') stripPreviewDom(leaf);
      return;
    }
    // No editor instance (pure Reading view): fix the rendered
    // DOM now and the file itself via vault.process.
    if (vs.mode !== 'preview') return;
    var domRemoved = stripPreviewDom(leaf);
    if (domRemoved) vaultCleanLeaf(leaf, path);
  }

  // Clean one file on disk via vault.process, throttled per file
  // so the 700ms watchdog cannot loop on it. Used when there is
  // no editor, or when a transaction filter blocked the dispatch.
  function vaultCleanLeaf(leaf, path) {
    try {
      var app = window.app;
      var file = leaf && leaf.view && leaf.view.file;
      if (!app || !app.vault || typeof app.vault.process !== 'function' ||
          !file || !path) return;
      var now = Date.now();
      if (objVaultInFlight[path]) return;
      if (now - (objVaultLastTry[path] || 0) < 10000) return;
      objVaultLastTry[path] = now;
      objVaultInFlight[path] = true;
      var done = function () { delete objVaultInFlight[path]; };
      var removed = 0;
      setTimeout(function () {
        if (objVaultInFlight[path]) {
          delete objVaultInFlight[path];
          log('obj-clean vault.process timeout for ' + path);
        }
      }, 15000);
      var p = app.vault.process(file, function (data) {
        // Recheck inside the transform: if the leaf gained an editor
        // while process was pending, do not write under it.
        try {
          if (cmOfStrict(leaf.view)) return data;
          var nowVs = viewState(leaf.view);
          if (nowVs.mode !== 'preview') return data;
        } catch (eRecheck) { return data; }
        var clean = stripObj(data);
        removed = data.length - clean.length;
        return clean;
      });
      if (p && typeof p.then === 'function') {
        p.then(function () {
          done();
          log('obj-clean vault.process removed ' + removed +
              ' U+FFFC from ' + path);
        }, done);
      } else {
        done();
      }
    } catch (e) {}
  }

  function cleanObjInOpenNotes() {
    if (modalOpen()) return;
    // Typing safety: no OBJ scan or dispatch during composition or
    // within 1500ms of input. This keeps cleanup off the typing path
    // so it cannot contribute to screen movement or jank while typing.
    if (objComposing || Date.now() - lastObjInputMs < 1500) return;
    try {
      var leaves = getMarkdownLeaves();
      for (var i = 0; i < leaves.length; i++) {
        cleanObjInLeaf(leaves[i]);
      }
    } catch (e) {}
  }

  /* One-time vault-wide OBJ scrub (2.73, user-approved Dec 22;
     hardened in 2.74). Input strippers and clean-on-open cannot
     reach OBJ already stored in notes that are never opened
     (vault scan found 133 U+FFFC across 6 notes). This scans
     every markdown file once, sequentially, yielding to the UI
     thread, and rewrites only files that actually contain
     U+FFFC, via vault.process so the write is atomic. Files open
     in a leaf are skipped: the clean-on-open path owns those,
     and process() under a live editor could fight unsaved
     edits. Open state is re-checked per file, immediately
     before both the read and the write, so a note opened
     mid-scan is skipped too. The done flag is per-vault
     (localStorage is app-wide, so a single flag would leave a
     second vault unscrubbed) and is set only after a scan with
     zero read/write failures, so an interrupted or partially
     failed run retries on next launch; the scrub is idempotent.
     Manual rerun: window.__oafObjVaultScrub(true) forces a
     fresh scan. */
  var OBJ_SCRUB_FLAG = 'oaf-obj-vault-scrub-v1';
  function objScrubFlagKey(app) {
    var id = '';
    try {
      if (app && app.vault && typeof app.vault.getName === 'function') {
        id = app.vault.getName() || '';
      }
    } catch (eName) {}
    try {
      var adapter = app && app.vault && app.vault.adapter;
      var base = '';
      if (adapter) {
        if (typeof adapter.getBasePath === 'function') {
          base = adapter.getBasePath() || '';
        } else if (adapter.basePath) {
          base = adapter.basePath;
        }
      }
      if (base) id = id + '|' + base;
    } catch (eBase) {}
    if (!id) return OBJ_SCRUB_FLAG;
    try { id = encodeURIComponent(id); } catch (eEnc) {}
    return OBJ_SCRUB_FLAG + ':' + id;
  }
  function scrubVaultOnce(force) {
    try {
      if (window.__oafObjScrubRunning) return;
      var app = window.app;
      if (!app || !app.vault ||
          typeof app.vault.getMarkdownFiles !== 'function' ||
          typeof app.vault.read !== 'function' ||
          typeof app.vault.process !== 'function') return;
      var flagKey = objScrubFlagKey(app);
      if (!force) {
        try {
          if (window.localStorage &&
              window.localStorage.getItem(flagKey)) return;
        } catch (eFlag) {}
        if (window.__oafObjScrubDone &&
            window.__oafObjScrubDoneKey === flagKey) return;
      }
      window.__oafObjScrubRunning = true;
      var isOpen = function (path) {
        try {
          var leaves = getMarkdownLeaves();
          for (var i = 0; i < leaves.length; i++) {
            var f = leaves[i].view && leaves[i].view.file;
            if (f && f.path === path) return true;
          }
        } catch (eLeaves) {}
        return false;
      };
      var files = app.vault.getMarkdownFiles();
      var scanned = 0, cleanedFiles = 0, removedTotal = 0;
      var skippedOpen = 0, failed = 0;
      log('obj-scrub starting, ' + files.length + ' markdown files');
      var idx = 0;
      var finish = function () {
        window.__oafObjScrubRunning = false;
        if (failed === 0 && skippedOpen === 0) {
          window.__oafObjScrubDone = true;
          window.__oafObjScrubDoneKey = flagKey;
          try {
            if (window.localStorage) {
              window.localStorage.setItem(flagKey, JSON.stringify({
                at: new Date().toISOString(), scanned: scanned,
                cleanedFiles: cleanedFiles, removed: removedTotal
              }));
            }
          } catch (eSet) {}
        }
        log('obj-scrub done scanned=' + scanned +
            ' cleanedFiles=' + cleanedFiles +
            ' removed=' + removedTotal +
            ' skippedOpen=' + skippedOpen +
            ' failed=' + failed +
            ((failed || skippedOpen) ?
              ' (flag not set, will retry next launch)' : ''));
      };
      var step = function () {
        var batch = 0;
        var next = function () {
          if (idx >= files.length) { finish(); return; }
          if (batch >= 10) { setTimeout(step, 50); return; }
          batch++;
          var file = files[idx++];
          if (!file || !file.path) { next(); return; }
          if (isOpen(file.path)) { skippedOpen++; next(); return; }
          scanned++;
          var settled = false;
          var timeout = setTimeout(function () {
            if (settled) return;
            settled = true;
            failed++;
            log('obj-scrub timeout for ' + file.path);
            next();
          }, 15000);
          var settle = function () {
            if (settled) return false;
            settled = true;
            clearTimeout(timeout);
            return true;
          };
          app.vault.read(file).then(function (data) {
            if (settled) return;
            if (!data || data.indexOf(OBJ) === -1) {
              if (settle()) next();
              return;
            }
            if (isOpen(file.path)) {
              skippedOpen++;
              if (settle()) next();
              return;
            }
            var removed = 0;
            var openedInProcess = false;
            app.vault.process(file, function (current) {
              if (isOpen(file.path)) {
                openedInProcess = true;
                return current;
              }
              var clean = stripObj(current);
              removed = current.length - clean.length;
              return clean;
            }).then(function () {
              if (!settle()) return;
              if (openedInProcess) {
                skippedOpen++;
              } else if (removed > 0) {
                cleanedFiles++;
                removedTotal += removed;
                log('obj-scrub removed ' + removed +
                    ' U+FFFC from ' + file.path);
              }
              next();
            }, function (eProcess) {
              if (!settle()) return;
              failed++;
              log('obj-scrub write failed for ' + file.path +
                  ': ' + eProcess);
              next();
            });
          }, function (eRead) {
            if (!settle()) return;
            failed++;
            log('obj-scrub read failed for ' + file.path +
                ': ' + eRead);
            next();
          });
        };
        next();
      };
      step();
    } catch (e) {
      window.__oafObjScrubRunning = false;
      log('obj-scrub failed: ' + e);
    }
  }
  window.__oafObjVaultScrub = scrubVaultOnce;

  /* Enforce Live Preview. Two failure shapes seen on device:
     (a) the vault livePreview config flips off, so every note
         opens in raw Source mode;
     (b) an individual leaf comes back with state.source === true
         even though Live Preview is the configured default.
     Flip both back. Never moves focus, never opens the keyboard.
     Throttled per leaf so a user deliberately toggling Source
     mode is not fought more than once every few seconds... in
     practice this module now owns the mode: Source mode will
     keep flipping back to Live Preview. */
  var lastFlip = (typeof WeakMap === 'function') ? new WeakMap() : null;

  function enforceLivePreview() {
    if (modalOpen()) return;
    try {
      var app = window.app;
      if (!app) return;
      if (app.vault && typeof app.vault.getConfig === 'function' &&
          typeof app.vault.setConfig === 'function') {
        if (app.vault.getConfig('livePreview') === false) {
          app.vault.setConfig('livePreview', true);
          log('livePreview config was off, turned back on');
        }
      }
      var leaves = getMarkdownLeaves();
      for (var i = 0; i < leaves.length; i++) {
        var leaf = leaves[i];
        if (!leaf || !leaf.view) continue;
        if (leaf.isDeferred) continue;
        if (leaf.isDeferred) continue;
      if (!isActiveLeaf(leaf) && leafIsHidden(leaf)) continue;
        var vs = viewState(leaf.view);
        if (vs.mode !== 'source') continue;
        if (vs.state.source !== true) continue;
        var now = Date.now();
        if (lastFlip) {
          var prev = lastFlip.get(leaf) || 0;
          if (now - prev < 10000) continue;
          lastFlip.set(leaf, now);
        }
        var newState = {};
        for (var k in vs.state) newState[k] = vs.state[k];
        newState.mode = 'source';
        newState.source = false;
        var flipped = false;
        try {
          if (typeof leaf.setViewState === 'function') {
            leaf.setViewState({ type: 'markdown', state: newState, active: isActiveLeaf(leaf) });
            flipped = true;
          }
        } catch (e) {}
        if (!flipped) {
          try {
            if (typeof leaf.view.setState === 'function') {
              leaf.view.setState(newState, { history: false });
              flipped = true;
            }
          } catch (e2) {}
        }
        log('leaf was in Source mode, flipped to Live Preview: ' + flipped);
        if (flipped) {
          setTimeout(scheduleParseNudge, 100);
          setTimeout(scheduleParseNudge, 600);
        }
      }
    } catch (e3) {}
  }

  var RAW_PATTERNS = [
    /^#{1,6}\s/,
    /\*\*[^*\n]+\*\*/
  ];
  // Plain bullets are a weak signal alone (a rendered line can
  // legitimately start with an asterisk), so two or more raw
  // bullet lines are required. Rendered bullets show a bullet
  // glyph, not an asterisk, in textContent.
  var RAW_BULLET_PATTERN = /^\s*[*+-]\s+\S/;
  // Embeds render even on the active line in Live Preview, so a
  // raw embed is stuck regardless of cursor position.
  var RAW_EMBED_PATTERN = /!\[\[[^\]]+\]\]/;

  function rawMarkdownVisible(cm) {
    // Live Preview decorations missing: a visible non-active line
    // still shows raw markdown markers (headings, bold, embeds).
    // Scoped to this editor's contentDOM. Skips the active cursor
    // line (.cm-active), where Live Preview intentionally shows
    // markers, and code lines, where markers are literal content.
    try {
      var root = cm.contentDOM || cm.dom || document;
      var lines = root.querySelectorAll('.cm-line');
      var weakBullets = 0;
      for (var i = 0; i < lines.length; i++) {
        var line = lines[i];
        if (line.classList && line.classList.contains('HyperMD-codeblock')) continue;
        if (line.closest && line.closest('code, pre')) continue;
        if (line.querySelector &&
            line.querySelector('code, .cm-inline-code')) continue;
        var t = line.textContent || '';
        if (!t) continue;
        if (RAW_EMBED_PATTERN.test(t)) return true;
        if (line.classList && line.classList.contains('cm-active')) continue;
        for (var j = 0; j < RAW_PATTERNS.length; j++) {
          if (RAW_PATTERNS[j].test(t)) return true;
        }
        if (RAW_BULLET_PATTERN.test(t)) {
          weakBullets++;
          if (weakBullets >= 2) return true;
        }
      }
    } catch (e) {}
    return false;
  }

  // Throttle raw-markdown redraws per editor so a genuinely stuck
  // view is not dispatched at watchdog cadence forever.
  var lastRawRedraw = (typeof WeakMap === 'function') ? new WeakMap() : null;

  var parseScheduled = false;
  function scheduleParseNudge() {
    if (parseScheduled) return;
    parseScheduled = true;
    requestAnimationFrame(function () {
      parseScheduled = false;
      nudgeParse();
    });
  }

  var lastViewRefresh = (typeof WeakMap === 'function') ? new WeakMap() : null;

  // Last resort when raw markdown survives a parse + redraw:
  // bounce the leaf through Reading view and back to Live
  // Preview, preserving scroll position and cursor. Throttled
  // to once per 30s per leaf. Never moves focus.
  function refreshLeafView(leaf, cm) {
    if (modalOpen()) return;
    // Never bounce while focused: preview toggle blurs the
    // WebView and drops the keyboard, e.g. right after paste.
    // Parse nudging still runs while focused.
    if (cm && cm.hasFocus) {
      log('bounce skipped: editor focused');
      return;
    }
    try {
      if (!leaf || !leaf.view || typeof leaf.setViewState !== 'function') return;
      var now = Date.now();
      if (lastViewRefresh) {
        var prev = lastViewRefresh.get(leaf) || 0;
        if (now - prev < 5000) return;
        lastViewRefresh.set(leaf, now);
      }
      var vs = viewState(leaf.view);
      var base = {};
      for (var k in vs.state) base[k] = vs.state[k];
      var scroller = cm.scrollDOM || null;
      var scrollTop = scroller ? scroller.scrollTop : null;
      var head = null;
      try { head = cm.state.selection.main.head; } catch (e) {}
      var previewState = {};
      for (var k2 in base) previewState[k2] = base[k2];
      previewState.mode = 'preview';
      leaf.setViewState({ type: 'markdown', state: previewState, active: isActiveLeaf(leaf) });
      log('raw markdown stuck, refreshing view via preview bounce');
      setTimeout(function () {
        try {
          var lpState = {};
          for (var k3 in base) lpState[k3] = base[k3];
          lpState.mode = 'source';
          lpState.source = false;
          leaf.setViewState({ type: 'markdown', state: lpState, active: isActiveLeaf(leaf) });
        } catch (e2) {}
        setTimeout(function () {
          try {
            var cm2 = cmOf(leaf.view) || cm;
            if (head !== null && cm2.dispatch) {
              cm2.dispatch({ selection: { anchor: head } });
            }
            var scroller2 = cm2.scrollDOM || scroller;
            if (scroller2 && scrollTop !== null) scroller2.scrollTop = scrollTop;
            if (cm2.requestMeasure) cm2.requestMeasure();
          } catch (e3) {}
          scheduleParseNudge();
        }, 120);
      }, 60);
    } catch (e4) {}
  }

  var lastDiagMs = 0;
  function diag(cm, treeLength, docLen, rawVisible) {
    var now = Date.now();
    if (now - lastDiagMs < 5000) return;
    lastDiagMs = now;
    log('diag tree=' + treeLength + ' doc=' + docLen +
        ' viewportTo=' + cm.viewport.to + ' raw=' + rawVisible +
        ' focused=' + !!cm.hasFocus);
  }

  function nudgeOne(cm, roundsLeft, leaf) {
    var lang = getLanguageModule();
    var parseContext = null;
    var treeLength = null;

    if (lang && typeof lang.syntaxTree === 'function') {
      try {
        var tree = lang.syntaxTree(cm.state);
        if (tree) treeLength = tree.length;
      } catch (e) {}
    }
    if (treeLength === null) {
      parseContext = getParseContext(cm);
      if (!parseContext) return;
      treeLength = parseContext.tree.length;
    }

    var docLen = cm.state.doc.length;
    var rawVisible = rawMarkdownVisible(cm);
    // Upstream bug (Obsidian forum 121629): the focus-gated
    // ParseWorker stops mid-note while unfocused and decorations
    // never rebuild past the parsed point. Parse to the end of
    // the note in idle slices, repeating until covered, instead
    // of stopping at viewport + margin.
    var lagging = treeLength < Math.min(docLen, cm.viewport.to + 100000) &&
      (treeLength < cm.viewport.to || rawVisible);
    var raw = false;
    if (!lagging && rawVisible) {
      var now = Date.now();
      var prev = lastRawRedraw ? (lastRawRedraw.get(cm) || 0) : 0;
      if (now - prev >= 200) {
        raw = true;
        if (lastRawRedraw) lastRawRedraw.set(cm, now);
      }
    }
    if (!lagging && !raw) return;
    diag(cm, treeLength, docLen, rawVisible);

    // Cap at viewport + 100k, matching CodeMirror's own
    // background parse limit, so very long notes do not pay
    // for a full-document parse. Idle slices still repeat
    // until that target is covered, and scrolling re-triggers.
    var target = docLen;
    try {
      if (lang && typeof lang.forceParsing === 'function') {
        lang.forceParsing(cm, target, PARSE_BUDGET_MS);
      } else if (lang && typeof lang.ensureSyntaxTree === 'function') {
        lang.ensureSyntaxTree(cm.state, target, PARSE_BUDGET_MS);
      } else {
        var cx = parseContext || getParseContext(cm);
        if (!cx) return;
        var oldViewport = cx.viewport;
        cx.updateViewport({ from: 0, to: target });
        if (!cx.isDone(target)) cx.work(PARSE_BUDGET_MS, target);
        cx.updateViewport(oldViewport);
      }
      // {} changes nothing once the tree is complete. Unfocused, re-set
      // the selection so Live Preview gets a reason to rebuild.
      cm.dispatch(raw && !cm.hasFocus ? { selection: cm.state.selection } : {});
      if (typeof cm.requestMeasure === 'function') cm.requestMeasure();
      if (raw && leaf) {
        setTimeout(function () {
          if (rawMarkdownVisible(cm) && Date.now() - lastPasteMs >= 5000 && treeLength < docLen) refreshLeafView(leaf, cm);
        }, 300);
      }
    } catch (e2) {}

    // Keep going in idle slices until the whole note is parsed.
    // Raw-markdown redraws are single-shot, never a frame loop.
    if (lagging && roundsLeft > 0) {
      var next = function () { nudgeOne(cm, roundsLeft - 1, leaf); };
      if (typeof requestIdleCallback === 'function') {
        requestIdleCallback(next, { timeout: 200 });
      } else {
        requestAnimationFrame(next);
      }
    }
  }

  function nudgeParse() {
    if (modalOpen()) return;
    enforceLivePreview();
    var leaves = getMarkdownLeaves();
    for (var i = 0; i < leaves.length; i++) {
      var leaf = leaves[i];
      if (!leaf || !leaf.view) continue;
      if (leaf.isDeferred) continue;
        if (leaf.isDeferred) continue;
      if (!isActiveLeaf(leaf) && leafIsHidden(leaf)) continue;
      var vs = viewState(leaf.view);
      if (vs.mode !== 'source') continue;
      if (vs.state.source === true) continue; // flip in flight
      var cm = cmOf(leaf.view);
      if (cm) nudgeOne(cm, 80, leaf);
    }
  }



  /* scroll-padding-bottom 80px in user CSS makes the browser
     scroll on every keypress even when caret already visible,
     causing the jump. Override to 24px from the module. */
  var styleRoot = document.head || document.documentElement;
  if (styleRoot && !document.getElementById('oaf-scroll-padding')) {
    var oafStyle = document.createElement('style');
    oafStyle.id = 'oaf-scroll-padding';
    oafStyle.textContent = '.markdown-source-view.mod-cm6 .cm-scroller{scroll-padding-bottom:0px!important}:root{--autoscroll-padding:0px!important}.markdown-source-view.mod-cm6 img.cm-widgetBuffer{display:inline!important;width:0!important;min-width:0!important;max-width:0!important;height:0!important;margin:0!important;padding:0!important}.markdown-source-view.mod-cm6 .cm-fold-indicator{display:none!important}.markdown-source-view.mod-cm6 .cm-line.HyperMD-header-1{letter-spacing:-0.57px!important}';
    styleRoot.appendChild(oafStyle);
  }

  /* Caret guard: pre-position caret at typing resting gap.
     Typing scrolls caret to about 80px above toolbar, so
     guard matches that gap on caret move only, never scroll. */
  var caretTimers = [];
  var lastCaretHead = -1;
  var lastInputMs = 0;
  var lastPasteMs = 0;
  function clearCaretTimers() {
    while (caretTimers.length) clearTimeout(caretTimers.pop());
  }
  function caretGuard(force, toEnd) {
    try {
      if (modalOpen()) return;
      if (!force && Date.now() - lastInputMs < 400) return;
      var toolbar = document.querySelector('.mobile-toolbar');
      if (!toolbar) return;
      var rect = toolbar.getBoundingClientRect();
      if (!rect || rect.height <= 0 || rect.top >= window.innerHeight - 200) return;
      var leaves = getMarkdownLeaves();
      for (var i = 0; i < leaves.length; i++) {
        var leaf = leaves[i];
        if (!leaf || !leaf.view || leaf.isDeferred) continue;
        if (!isActiveLeaf(leaf)) continue;
        var cm = cmOf(leaf.view);
        if (!cm || cm.composing) continue;
        if (cm.__afStop) continue; // caret pin owns scrolling
        if (!force && !cm.hasFocus) continue;
        var sel = cm.state.selection && cm.state.selection.main;
        if (!sel || !sel.empty) continue;
        if (!force && sel.head === lastCaretHead) continue;
        lastCaretHead = sel.head;
        var caret = null;
        try { caret = cm.coordsAtPos(sel.head); } catch (e) {}
        // Paste/cut: coordsAtPos is null when the caret is off-screen
        // (e.g. below a big image), and scrollIntoView does not need
        // coords, so do not bail out on the toEnd path.
        if (!caret && !toEnd) continue;
        if (!cm.__oafDispatchGuard) {
          cm.__oafDispatchGuard = true;
          var origDispatch = cm.dispatch.bind(cm);
          cm.dispatch = function (spec) {
            try {
              if (spec && Date.now() - lastPasteMs > 1500 && Date.now() - lastInputMs < 250 && cm.hasFocus && !cm.composing) {
                var s2 = cm.state.selection && cm.state.selection.main;
                var tb = document.querySelector('.mobile-toolbar');
                if (s2 && s2.empty && tb) {
                  var r2 = tb.getBoundingClientRect();
                  var c2 = cm.coordsAtPos(s2.head);
                  if (c2 && c2.bottom <= r2.top - 5 && c2.top >= 56) {
                    if (spec.scrollIntoView) spec = Object.assign({}, spec, {scrollIntoView: false});
                    if (spec.effects) {
                      var effs = Array.isArray(spec.effects) ? spec.effects : [spec.effects];
                      var kept = effs.filter(function (e) {
                        return !(e && e.value && e.value.range && typeof e.value.range.from === 'number');
                      });
                      if (kept.length !== effs.length) spec = Object.assign({}, spec, {effects: kept});
                    }
                  }
                }
              }
            } catch (e) {}
            var args = Array.prototype.slice.call(arguments);
            args[0] = spec;
            return origDispatch.apply(null, args);
          };
          if (!cm.scrollDOM.__oafScrollSpy) {
            cm.scrollDOM.__oafScrollSpy = true;
            var desc = Object.getOwnPropertyDescriptor(Element.prototype, 'scrollTop');
            Object.defineProperty(cm.scrollDOM, 'scrollTop', {
              get: function () { return desc.get.call(this); },
              set: function (v) {
                var old = desc.get.call(this);
                if (Math.abs(v - old) >= 3 && Math.abs(v - old) < 80) {
                  log('scrollTop ' + Math.round(old) + '->' + Math.round(v) +
                      ' stack=' + String((new Error()).stack).split('\n').slice(1, 5).join(' | '));
                }
                return desc.set.call(this, v);
              },
              configurable: true
            });
          }
        }
        var safeBottom = rect.top - 15;
        if (caret) {
          log('caret head=' + sel.head + ' top=' + Math.round(caret.top) +
              ' bottom=' + Math.round(caret.bottom) +
              ' toolbarTop=' + Math.round(rect.top) +
              ' gap=' + Math.round(rect.top - caret.bottom) +
              ' toEnd=' + !!toEnd);
        } else {
          log('caret head=' + sel.head + ' coords=null' +
              ' toolbarTop=' + Math.round(rect.top) +
              ' toEnd=' + !!toEnd);
        }
        if (!force && caret && caret.bottom <= safeBottom && caret.top >= 56) continue;
        if (force && caret && Math.abs(rect.top - caret.bottom - 15) < 5 && caret.top >= 56) continue;
        if (force) log('cg force=' + force + ' head=' + sel.head + ' empty=' + !!sel.empty + ' focus=' + !!cm.hasFocus + ' comp=' + !!cm.composing + ' top=' + (caret ? Math.round(caret.top) : 'null') + ' bot=' + (caret ? Math.round(caret.bottom) : 'null') + ' tbTop=' + Math.round(rect.top) + ' ih=' + window.innerHeight + ' scrollTop=' + Math.round(cm.scrollDOM.scrollTop));
        var EV = cm.constructor;
        if (EV && typeof EV.scrollIntoView === 'function') {
          var scRect = cm.scrollDOM.getBoundingClientRect();
          var yMargin = Math.max(5, Math.round(scRect.bottom - rect.top + 15));
          // Paste/cut must land above the toolbar. The old code used
          // y 'start' whenever caret.top < 56, which is exactly where
          // a big paste/cut leaves the caret, so the guard pinned it
          // to the top instead of bringing it down.
          var useStart = !toEnd && caret && caret.top < 56;
          cm.dispatch({
            effects: EV.scrollIntoView(sel.head, {
              y: useStart ? 'start' : 'end',
              yMargin: useStart ? 56 : yMargin
            })
          });
        }
      }
    } catch (e3) {}
  }
  function scheduleCaretGuard(force, toEnd) {
    clearCaretTimers();
    caretTimers.push(setTimeout(function () { caretGuard(force, toEnd); }, 60));
    caretTimers.push(setTimeout(function () { caretGuard(force, toEnd); }, 250));
    caretTimers.push(setTimeout(function () { caretGuard(force, toEnd); }, 600));
  }
  if (!window.__oafCaretGuardInstalled) {
    window.__oafCaretGuardInstalled = true;
    var preInputScrollTop = null;
    var preInputCm = null;
    function activeCm() {
      var leaves = getMarkdownLeaves();
      for (var i = 0; i < leaves.length; i++) {
        var leaf = leaves[i];
        if (!leaf || !leaf.view || leaf.isDeferred) continue;
        if (!isActiveLeaf(leaf)) continue;
        var cm = cmOf(leaf.view);
        if (cm && cm.hasFocus) return cm;
      }
      return null;
    }
    document.addEventListener('beforeinput', function () {
      lastInputMs = Date.now();
      clearCaretTimers();
      preInputCm = activeCm();
      preInputScrollTop = preInputCm ? preInputCm.scrollDOM.scrollTop : null;
    }, true);
    document.addEventListener('input', function (ev) {
      lastInputMs = Date.now();
      // Counter-scroll restore only for paste/cut/drop. On normal
      // typing it fought caretGuard (AH2 Dec 24 logs: repeated
      // restore+scroll oscillation while typing), causing screen jump.
      var inputType = (ev && ev.inputType) || '';
      if (inputType !== 'insertFromPaste' && inputType !== 'insertFromDrop' && inputType !== 'deleteByCut') return;
      if (preInputCm && preInputScrollTop !== null) {
        var cm = preInputCm;
        var target = preInputScrollTop;
        var restore = function () {
          try {
            if (cm.__afStop) return;
            var delta = cm.scrollDOM.scrollTop - target;
            if (Math.abs(delta) < 3 || Math.abs(delta) > 60) return;
            var toolbar = document.querySelector('.mobile-toolbar');
            var sel = cm.state.selection && cm.state.selection.main;
            if (!toolbar || !sel) return;
            var caret = cm.coordsAtPos(sel.head);
            var rect = toolbar.getBoundingClientRect();
            if (caret && caret.bottom < rect.top - 5) {
              cm.scrollDOM.scrollTop = target;
              log('counter-scroll delta=' + Math.round(delta) +
                  ' restored=' + Math.round(target));
            }
          } catch (e) {}
        };
        requestAnimationFrame(restore);
        setTimeout(restore, 60);
        setTimeout(restore, 150);
        setTimeout(restore, 300);
      }
    }, true);
    document.addEventListener('selectionchange', function () {
      scheduleCaretGuard(false);
    }, true);
    document.addEventListener('focusin', function () {
      lastCaretHead = -1;
      scheduleCaretGuard(true);
    }, true);
    document.addEventListener('touchmove', function () {
      clearCaretTimers();
    }, { capture: true, passive: true });
  }

  var workspaceEventsAttached = false;
  function attachWorkspaceEvents() {
    if (workspaceEventsAttached) return true;
    try {
      var app = window.app;
      if (!app || !app.workspace || typeof app.workspace.on !== 'function') return false;
      var delayedNudges = function () {
        cleanObjInOpenNotes();
        scheduleParseNudge();
        setTimeout(cleanObjInOpenNotes, 300);
        setTimeout(scheduleParseNudge, 300);
        setTimeout(cleanObjInOpenNotes, 1000);
        setTimeout(scheduleParseNudge, 1000);
      };
      app.workspace.on('file-open', delayedNudges);
      app.workspace.on('active-leaf-change', delayedNudges); app.workspace.on('active-leaf-change', function(leaf){ if(window.__oafSemanticAttach) window.__oafSemanticAttach(leaf); }); app.workspace.on('layout-change', function(){ try{ var leaf=app.workspace.activeLeaf; if(leaf&&window.__oafSemanticAttach) window.__oafSemanticAttach(leaf); }catch(e){} });
      if (!window.__oafModeScrollAttached) { window.__oafModeScrollAttached=true; app.workspace.on('active-leaf-change', function(leaf){ if(window.__oafModeScrollHandler) window.__oafModeScrollHandler(leaf); }); }
      workspaceEventsAttached = true;
      setTimeout(function () { scrubVaultOnce(false); }, 4000);
      cleanObjInOpenNotes();
      scheduleParseNudge();
      setTimeout(cleanObjInOpenNotes, 300);
      setTimeout(scheduleParseNudge, 300);
      setTimeout(cleanObjInOpenNotes, 1000);
      setTimeout(scheduleParseNudge, 1000);
      return true;
    } catch (e) {
      return false;
    }
  }

  if (!window.__oafModeScrollInstalled) {
    window.__oafModeScrollInstalled = true;
var lastModeScroll = new WeakMap();
  var modeScrollTouched = 0;
  document.addEventListener('touchmove', function(){ modeScrollTouched = Date.now(); }, true);
  function oafScroller(leaf){ try{ var v=leaf&&leaf.view; if(!v) return null; var mode=v.getMode&&v.getMode(); var root=v.containerEl||document; var el=root.querySelector(mode==='preview'?'.markdown-preview-view':'.cm-scroller')||root.querySelector('.cm-scroller,.markdown-preview-view'); return {mode:mode, el:el, view:v}; }catch(e){ return null; } }
  function oafHeading(info){ try{ var el=info.el, r=el.getBoundingClientRect(); var hs=el.querySelectorAll(info.mode==='preview'?'h1,h2,h3,h4,h5,h6':'.HyperMD-header'); for(var i=0;i<hs.length;i++){ var hr=hs[i].getBoundingClientRect(); if(hr.top>=r.top-40) return {text:(hs[i].textContent||'').trim(), offset:hr.top-r.top}; } }catch(e){} return null; }
  function oafSaveModeScroll(leaf){ var info=oafScroller(leaf); if(!info||!info.el) return; var el=info.el; var h=oafHeading(info); lastModeScroll.set(leaf,{mode:info.mode,ratio:el.scrollTop/Math.max(1,el.scrollHeight-el.clientHeight),top:el.scrollTop,headingText:h?h.text:null,headingOffset:h?h.offset:0}); }
  function oafRestoreModeScroll(leaf,prev){ if(!prev) return; var delays=[0,80,200]; delays.forEach(function(d){ setTimeout(function(){ requestAnimationFrame(function(){ try{ if(Date.now()-modeScrollTouched<500) return; if(document.querySelector('.modal-container')) return; var info=oafScroller(leaf); if(!info||!info.el||info.mode===prev.mode) return; if(info.view&&info.view.editor&&info.view.editor.cm&&info.view.editor.cm.hasFocus) return; var el=info.el,target=null,method='ratio'; if(prev.headingText){ var hs=el.querySelectorAll(info.mode==='preview'?'h1,h2,h3,h4,h5,h6':'.HyperMD-header'); for(var i=0;i<hs.length;i++){ if((hs[i].textContent||'').trim()===prev.headingText){ target=el.scrollTop+hs[i].getBoundingClientRect().top-el.getBoundingClientRect().top-prev.headingOffset; method='heading'; break; } } } if(target===null) target=prev.ratio*Math.max(1,el.scrollHeight-el.clientHeight); if(Math.abs(el.scrollTop-target)>=4){ var before=el.scrollTop; el.scrollTop=target; console.log('[OAF] mode-scroll from='+prev.mode+' to='+info.mode+' method='+method+' target='+Math.round(target)+' prev='+Math.round(before)); } }catch(e){} }); },d); }); }
  window.__oafModeScrollHandler=function(leaf){ var prev=leaf&&lastModeScroll.get(leaf); oafRestoreModeScroll(leaf,prev); setTimeout(function(){oafSaveModeScroll(leaf);},300); };
  document.addEventListener('scroll',function(e){ try{ var leaf=window.app&&window.app.workspace&&window.app.workspace.activeLeaf; if(leaf) requestAnimationFrame(function(){oafSaveModeScroll(leaf);}); }catch(err){} },true);
  }

  if (!window.__oafSemanticInstalled) {
    window.__oafSemanticInstalled = true;
    var semState = new WeakMap();
    function norm(t){ return (t||'').replace(/\s+/g,' ').trim().slice(0,80); }
    function blocks(info){ var el=info.el; var sel=info.mode==='preview'?'h1,h2,h3,h4,h5,h6,p,li':'.HyperMD-header,.cm-line,.HyperMD-list-line'; return Array.prototype.slice.call(el.querySelectorAll(sel)); }
    function kindOf(el,mode){ if(mode==='preview') return /^H[1-6]$/.test(el.tagName)?'heading':(el.tagName==='LI'?'list':'paragraph'); return el.classList.contains('HyperMD-header')?'heading':(el.classList.contains('HyperMD-list-line')?'list':'paragraph'); }
    function saveAnchor(leaf){ try{ var st=semState.get(leaf); if(st&&st.restoring) return; var info=window.__oafScrollerForLeaf?window.__oafScrollerForLeaf(leaf):null; }catch(e){} }
    // Reuse existing oafScroller via handler exposure below is limited; implement local scroller
    function scroller(leaf){ try{ var v=leaf.view, mode=v.getMode(), root=v.containerEl, el=root.querySelector(mode==='preview'?'.markdown-preview-view':'.cm-scroller'); return {mode:mode,el:el,view:v}; }catch(e){return null;} }
    function cache(leaf){ var st=semState.get(leaf)||{}; if(st.restoring) return; var info=scroller(leaf); if(!info||!info.el) return; var sr=info.el.getBoundingClientRect(); var bs=blocks(info); for(var i=0;i<bs.length;i++){ var r=bs[i].getBoundingClientRect(); if(r.bottom>sr.top+4){ var kind=kindOf(bs[i],info.mode), txt=norm(bs[i].textContent); if(!txt) continue; var occ=0; for(var j=0;j<i;j++){ if(kindOf(bs[j],info.mode)===kind&&norm(bs[j].textContent)===txt) occ++; } st.anchor={kind:kind,normText:txt,occIndex:occ,topDelta:r.top-sr.top,frac:r.height>sr.height*0.4?(sr.top-r.top)/r.height:null,mode:info.mode,path:info.view.file?info.view.file.path:''}; st.lastMode=info.mode; semState.set(leaf,st); return; } } }
    function restore(leaf,prevMode,nextMode){ var st=semState.get(leaf); if(!st||!st.anchor) return; st.restoring=true; st.cancelled=false; semState.set(leaf,st); var cancel=function(){st.cancelled=true;st.restoring=false;}; ['touchstart','pointerdown','wheel','beforeinput','keydown','compositionstart'].forEach(function(ev){document.addEventListener(ev,cancel,{once:true,capture:true});}); setTimeout(function(){st.restoring=false;},600);
      function attempt(){ if(st.cancelled) return; var info=scroller(leaf); if(!info||!info.el||info.mode!==nextMode) return; var sr=info.el.getBoundingClientRect(); var bs=blocks(info), matches=[]; bs.forEach(function(b){ if(kindOf(b,info.mode)===st.anchor.kind&&norm(b.textContent)===st.anchor.normText) matches.push(b); }); var dest=matches[st.anchor.occIndex]; if(!dest) return; var dr=dest.getBoundingClientRect(); var target=info.el.scrollTop+(dr.top-sr.top)-(st.anchor.frac!=null?-st.anchor.frac*dr.height:st.anchor.topDelta); if(Math.abs(info.el.scrollTop-target)>=2){ var prev=info.el.scrollTop; info.el.scrollTop=target; console.log('[OAF] mode-scroll from='+prevMode+' to='+nextMode+' kind='+st.anchor.kind+' target='+target.toFixed(2)+' prev='+prev.toFixed(2)); } }
      requestAnimationFrame(function(){requestAnimationFrame(attempt);}); setTimeout(attempt,120);
    }
    function attach(leaf){ try{ if(!leaf||!leaf.view||!leaf.view.containerEl) return; var st=semState.get(leaf)||{}; if(st.observer) {cache(leaf); return;} st.lastMode=leaf.view.getMode(); var obs=new MutationObserver(function(){ try{ var mode=leaf.view.getMode(); var cur=semState.get(leaf)||st; if(mode!==cur.lastMode&&(mode==='preview'||mode==='source')){ var prev=cur.lastMode; cur.lastMode=mode; semState.set(leaf,cur); restore(leaf,prev,mode); } }catch(e){} }); obs.observe(leaf.view.containerEl,{attributes:true,attributeFilter:['class','data-mode'],childList:true,subtree:false}); st.observer=obs; semState.set(leaf,st); cache(leaf); }catch(e){} }
    window.__oafSemanticAttach=attach;
    document.addEventListener('scroll',function(){ try{ var leaf=window.app&&window.app.workspace&&window.app.workspace.activeLeaf; if(leaf) requestAnimationFrame(function(){cache(leaf);}); }catch(e){} },true);
  }
  if (!attachWorkspaceEvents()) {
    var attachTimer = setInterval(function () {
      if (attachWorkspaceEvents()) clearInterval(attachTimer);
    }, 500);
  }


  /* Fit embedded images to full content width in Live Preview.
     Inline style only, never touches cm-line or list DOM.
     requestMeasure once after changes so CM heightMap updates
     cleanly instead of glitching list spacing. */
  function fitImagesToWidth() {
    try {
      if (modalOpen()) return;
      var leaves = getMarkdownLeaves();
      for (var i = 0; i < leaves.length; i++) {
        var leaf = leaves[i];
        if (!leaf || !leaf.view || leaf.isDeferred) continue;
        if (!isActiveLeaf(leaf)) continue;
        var cm = cmOf(leaf.view);
        if (!cm || !cm.contentDOM) continue;
        var targetW = cm.contentDOM.clientWidth || window.innerWidth;
        if (!targetW || targetW < 100) continue;
        var buffers = cm.contentDOM.querySelectorAll('img.cm-widgetBuffer');
        for (var bi = 0; bi < buffers.length; bi++) {
          if (buffers[bi].dataset.oafFitW) {
            buffers[bi].removeAttribute('style');
            delete buffers[bi].dataset.oafFitW;
          }
        }
        var imgs = cm.contentDOM.querySelectorAll('img:not(.cm-widgetBuffer)');
        var changed = false;
        for (var j = 0; j < imgs.length; j++) {
          var img = imgs[j];
          if (img.dataset && img.dataset.oafFitW === String(targetW) + 'v3') continue;
          img.style.display = 'block';
          img.style.width = targetW + 'px';
          img.style.minWidth = targetW + 'px';
          img.style.maxWidth = targetW + 'px';
          img.style.height = 'auto';
          img.style.borderRadius = '0px';
          if (img.dataset) img.dataset.oafFitW = String(targetW) + 'v3';
          var parent = img.closest ? img.closest(
            '.internal-embed, .image-embed') : null;
          if (parent) {
            parent.style.width = targetW + 'px';
            parent.style.maxWidth = targetW + 'px';
            parent.style.overflow = 'visible';
          }
          changed = true;
        }
        if (imgs.length && changed) {
          var first = imgs[0];
          var widths = [];
          for (var wi = 0; wi < imgs.length; wi++) {
            widths.push(imgs[wi].clientWidth);
          }
          try {
          var lines = cm.contentDOM.querySelectorAll('.cm-line');
          var lh = [];
          for (var li = 0; li < Math.min(lines.length, 30); li++) {
            var kids=[]; for (var ki=0;ki<lines[li].children.length;ki++){var ch=lines[li].children[ki]; kids.push(ch.tagName+'.'+ch.className+':'+ch.offsetHeight);}
            lh.push(lines[li].offsetHeight + ':' + lines[li].textContent.slice(0,12) + '[' + kids.join(',') + ']');
          }
          log('lines ' + lh.join(' | '));
        } catch (e) {}
        log('fitImages imgs=' + imgs.length + ' targetW=' + targetW +
              ' widths=' + widths.join(',') + ' imgW=' + first.clientWidth +
              ' parentW=' + (first.parentElement ?
                first.parentElement.clientWidth : -1) +
              ' computedW=' + getComputedStyle(first).width +
              ' changed=' + changed);
        }
        if (changed && typeof cm.requestMeasure === 'function') {
          cm.requestMeasure();
        }
      }
    } catch (e) {}
  }
  if (!window.__oafImageFitInstalled) {
    window.__oafImageFitInstalled = true;
    var resizeTimer = null;
    window.addEventListener('resize', function () {
      if (resizeTimer) clearTimeout(resizeTimer);
      resizeTimer = setTimeout(fitImagesToWidth, 150);
    });
    document.addEventListener('load', function (e) {
      if (e.target && e.target.tagName === 'IMG') fitImagesToWidth();
    }, true);
  }

  // AH2 evidence Dec 24 2026: on app-switch return nothing reloads,
  // caret/selection/scroll stay fixed, but toolbar/keyboard slide in
  // for about 500ms. A native selection handle drawn from pre-switch
  // screen coordinates can look displaced during that window. After
  // the slide settles, re-issue the identical selection once so the
  // handle redraws at current coords. Collapsed caret is untouched.
  var handleRefreshTimer = null;
  var handleRefreshTouchMs = 0;
  document.addEventListener('touchstart', function () {
    handleRefreshTouchMs = Date.now();
    if (handleRefreshTimer) {
      clearTimeout(handleRefreshTimer);
      handleRefreshTimer = null;
    }
  }, true);
  function refreshSelectionHandleAfterReturn() {
    var scheduledMs = Date.now();
    if (handleRefreshTimer) clearTimeout(handleRefreshTimer);
    handleRefreshTimer = setTimeout(function () {
      handleRefreshTimer = null;
      try {
        if (document.visibilityState !== 'visible') return;
        if (objComposing || Date.now() - lastObjInputMs < 1500) return;
        if (handleRefreshTouchMs > scheduledMs) return;
        var leaves = getMarkdownLeaves();
        for (var i = 0; i < leaves.length; i++) {
          var leaf = leaves[i];
          if (!leaf || !leaf.view || leaf.isDeferred) continue;
          if (!isActiveLeaf(leaf)) continue;
          var cm = cmOfStrict(leaf.view);
          if (!cm || !cm.state || !cm.state.selection) continue;
          var main = cm.state.selection.main;
          if (!main || main.anchor === main.head || cm.composing) continue;
          if (typeof cm.requestMeasure === 'function') cm.requestMeasure();
          cm.dispatch({ selection: { anchor: main.anchor, head: main.head } });
          log('teardrop-refresh selection ' + main.anchor + '/' + main.head);
        }
      } catch (e) {}
    }, 600);
  }
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible') {
      scheduleParseNudge();
      refreshSelectionHandleAfterReturn();
    }
  });

  // Watchdog: Obsidian can drop Live Preview or stall parsing at
  // times no workspace event covers (return from background,
  // split-screen, plugin reload). Cheap checks, 700ms cadence.
  setInterval(function () {
    if (document.visibilityState !== 'visible') return;
    cleanObjInOpenNotes();
    nudgeParse();
    fitImagesToWidth();
    if (Date.now() - lastObjInputMs >= 1500) caretGuard(false);
    try{ var rvP=document.querySelector('.markdown-preview-view p'); var rvS=document.querySelector('.markdown-preview-sizer'); if(rvP&&!window.__oafWidthDiagRV){window.__oafWidthDiagRV=true;var cs=getComputedStyle(rvP),ss=rvS?getComputedStyle(rvS):null;console.log('[OAF] widthdiag RV pW='+rvP.getBoundingClientRect().width.toFixed(2)+' pad='+cs.paddingLeft+'/'+cs.paddingRight+' ws='+cs.whiteSpace+' fs='+cs.fontSize+' lh='+cs.lineHeight+' sizerW='+(rvS?rvS.getBoundingClientRect().width.toFixed(2):'none')+' ls='+cs.letterSpacing+' ws2='+cs.wordSpacing+' fw='+cs.fontWeight+' fk='+cs.fontKerning+' ffs='+cs.fontFeatureSettings+' fvl='+cs.fontVariantLigatures+' tr='+cs.textRendering+' wb='+cs.wordBreak+' ow='+cs.overflowWrap+' sizerPad='+(ss?ss.paddingLeft+'/'+ss.paddingRight:'none'));} }catch(e){}
    try{ var lpL=document.querySelector('.markdown-source-view.mod-cm6 .cm-line'); var lpC=document.querySelector('.markdown-source-view.mod-cm6 .cm-content'); var lpS=document.querySelector('.markdown-source-view.mod-cm6 .cm-sizer'); var lpG=document.querySelector('.markdown-source-view.mod-cm6 .cm-gutters'); if(lpL&&lpL.textContent.trim()&&!window.__oafWidthDiagLP){window.__oafWidthDiagLP=true;var lcs=getComputedStyle(lpL),ccs=lpC?getComputedStyle(lpC):null,gcs=lpG?getComputedStyle(lpG):null;console.log('[OAF] widthdiag LP lineW='+lpL.getBoundingClientRect().width.toFixed(2)+' linePad='+lcs.paddingLeft+'/'+lcs.paddingRight+' ws='+lcs.whiteSpace+' fs='+lcs.fontSize+' lh='+lcs.lineHeight+' contentW='+(lpC?lpC.getBoundingClientRect().width.toFixed(2):'none')+' contentPad='+(ccs?ccs.paddingLeft+'/'+ccs.paddingRight:'none')+' sizerW='+(lpS?lpS.getBoundingClientRect().width.toFixed(2):'none')+' gutterW='+(lpG?lpG.getBoundingClientRect().width.toFixed(2):'none')+' ls='+lcs.letterSpacing+' ws2='+lcs.wordSpacing+' fw='+lcs.fontWeight+' fk='+lcs.fontKerning+' ffs='+lcs.fontFeatureSettings+' fvl='+lcs.fontVariantLigatures+' tr='+lcs.textRendering+' wb='+lcs.wordBreak+' ow='+lcs.overflowWrap+' gutterDisp='+(gcs?gcs.display:'none'));} }catch(e){}
  }, 700);
  // Paste can leave raw markdown unrendered even when the tree
  // is fully parsed. Nudge immediately and again as the editor
  // settles. Bubble phase, so the capture-phase OBJ stripper
  // above has already cleaned the text.
  function pasteNudges() {
    lastPasteMs = Date.now();
    scheduleParseNudge();
    setTimeout(scheduleParseNudge, 80);
    setTimeout(scheduleParseNudge, 250);
  }
  document.addEventListener('paste', pasteNudges, false);
  document.addEventListener('cut', pasteNudges, false);
  document.addEventListener('input', function (e) {
    if (e.inputType === 'insertFromPaste' ||
        e.inputType === 'insertFromDrop') {
      pasteNudges();
    }
  }, false);

  window.__obsidianAndroidFixesInstalled = true;
  // caret-pin for AndroidFixes 2.56 (versionCode 64)
(() => {
  const V = 64, GAP = 15, WINDOW = 4000;
  if (window.__afCaretV === V) return;
  window.__afCaretV = V;
  const log = (...a) => console.log('[OAF] AF' + V, ...a);
  let lastClip = 0;

  const toolbarTop = (min) => {
    for (const el of document.querySelectorAll('.mobile-toolbar')) {
      const r = el.getBoundingClientRect();
      if (r.height > 0 && r.top > min) return r.top;
    }
    return Infinity;
  };

  function pin(view) {
    const sc = view.scrollDOM;
    // Native caret reveal can scroll overflow:hidden parents and leave a blank below.
    for (let p = sc.parentElement; p; p = p.parentElement) {
      if (p.scrollTop && getComputedStyle(p).overflowY === 'hidden') {
        log('reset parent', p.className, p.scrollTop);
        p.scrollTop = 0;
      }
    }
    const sel = view.state.selection.main;
    if (!sel.empty) return;
    const box = sc.getBoundingClientRect();
    const vv = window.visualViewport;
    const floor = Math.min(box.bottom, vv ? vv.offsetTop + vv.height : innerHeight,
                           toolbarTop(box.top)) - GAP;
    const c = view.coordsAtPos(sel.head, -1) || view.coordsAtPos(sel.head, 1);
    // Line not rendered yet: estimate from the height map, corrected on a later pass.
    const y = c ? c.bottom : view.documentTop + view.lineBlockAt(sel.head).bottom;
    if (Math.abs(y - floor) <= 3) return;
    const old = sc.scrollTop;
    sc.scrollTop += y - floor;
    if (sc.scrollTop !== old)
      log('pin caretY', Math.round(y), 'floor', Math.round(floor), 'exact', !!c,
          'scrollTop', Math.round(old), '->', Math.round(sc.scrollTop));
  }

  function settle(view, why) {
    view.__afStop?.();
    // Mark this head handled so the old guard cannot snap back afterwards.
    lastCaretHead = view.state.selection.main.head;
    const sc = view.scrollDOM, vv = window.visualViewport;
    let raf = 0, live = true;
    const run = () => {
      cancelAnimationFrame(raf);
      raf = requestAnimationFrame(() => {
        if (!live || !sc.isConnected) return;
        try { pin(view); } catch (e) { log('pin error', e.message); }
      });
    };
    const ro = new ResizeObserver(run); // images, widgets, keyboard resize
    const timers = [80, 300, 800, 1600].map(t => setTimeout(run, t));
    const stop = () => {
      live = false;
      ro.disconnect();
      timers.forEach(clearTimeout);
      cancelAnimationFrame(raf);
      vv?.removeEventListener('resize', run);
      sc.removeEventListener('touchstart', stop, true);
      view.__afStop = null;
    };
    timers.push(setTimeout(stop, WINDOW));
    sc.addEventListener('touchstart', stop, { capture: true, passive: true });
    vv?.addEventListener('resize', run);
    ro.observe(view.contentDOM);
    ro.observe(sc);
    view.__afStop = stop;
    log('armed', why, 'innerHeight', innerHeight, 'toolbarTop',
        Math.round(toolbarTop(sc.getBoundingClientRect().top)),
        'composing', view.composing, 'focus', view.hasFocus);
  }

  function hook(view) {
    if (!view || view.__afHook) return;
    view.__afHook = V;
    const next = view.dispatch;
    view.dispatch = (...args) => {
      const a = view.state.doc;
      next.apply(view, args);
      try {
        const b = view.state.doc;
        if (a === b) return;
        const dLen = b.length - a.length, head = view.state.selection.main.head;
        const img = dLen >= 8 && b.sliceString(Math.max(0, head - 300), head).includes('![');
        const big = Math.abs(dLen) >= 200 || Math.abs(b.lines - a.lines) >= 4;
        // Focus/clipboard test keeps background file reloads from moving the view.
        if (img || (big && (view.hasFocus || Date.now() - lastClip < 2000)))
          settle(view, img ? 'image' : dLen < 0 ? 'cut' : 'paste');
      } catch (e) { log('hook error', e.message); }
    };
  }

  const attach = () => hook(window.app?.workspace?.activeEditor?.editor?.cm);
  const later = () => setTimeout(attach, 50);

  (function boot() {
    if (!window.app?.workspace) return setTimeout(boot, 300);
    for (const t of ['paste', 'cut'])
      document.addEventListener(t, () => { lastClip = Date.now(); }, true);
    document.addEventListener('focusin', later, true);
    window.app.workspace.on('active-leaf-change', later);
    attach();
    log('installed');
  })();
})();

  log('helper installed ok');

  var scrollTicking = false;
  document.addEventListener('scroll', function () {
    if (scrollTicking) return;
    scrollTicking = true;
    requestAnimationFrame(function () {
      scrollTicking = false;
      nudgeParse();
    });
  }, true);

  /* ---------------------------------------------------------------
     Fix 3: selection-scroll edge helper.
     Android WebView often stalls text selection at the screen edge.
     While a non-collapsed selection exists and the touch point is
     within 56px of the scroller's top or bottom edge, nudge
     scrollTop each animation frame. Stops on touchend/touchcancel
     or when the finger leaves the edge zone.
     --------------------------------------------------------------- */
  var selScroller = null;
  var selDirection = 0;
  var selSpeed = 0;
  var selRafId = 0;
  var selTouching = false;

  function hasActiveSelection() {
    try {
      var sel = window.getSelection();
      if (!sel || sel.isCollapsed) return false;
      var text = sel.toString();
      return !!text && text.length > 0;
    } catch (e) {
      return false;
    }
  }

  function findScroller(target) {
    var node = target;
    while (node && node !== document.body) {
      if (node.classList &&
          (node.classList.contains('cm-scroller') ||
           node.classList.contains('markdown-preview-view'))) {
        return node;
      }
      node = node.parentElement;
    }
    try {
      var sel = window.getSelection();
      if (sel && sel.anchorNode) {
        var anchor = sel.anchorNode.nodeType === 1
          ? sel.anchorNode
          : sel.anchorNode.parentElement;
        while (anchor && anchor !== document.body) {
          if (anchor.classList &&
              (anchor.classList.contains('cm-scroller') ||
               anchor.classList.contains('markdown-preview-view'))) {
            return anchor;
          }
          anchor = anchor.parentElement;
        }
      }
    } catch (e) {}
    return document.querySelector('.cm-scroller') ||
           document.querySelector('.markdown-preview-view');
  }

  function stopSelectionScroll() {
    selDirection = 0;
    selSpeed = 0;
    if (selRafId) {
      cancelAnimationFrame(selRafId);
      selRafId = 0;
    }
  }

  function selectionScrollStep() {
    selRafId = 0;
    if (!selTouching || !selScroller || selDirection === 0) return;
    if (!hasActiveSelection()) {
      stopSelectionScroll();
      return;
    }
    selScroller.scrollTop += selDirection * selSpeed;
    selRafId = requestAnimationFrame(selectionScrollStep);
  }

  document.addEventListener('touchmove', function (e) {
    if (!e.touches || e.touches.length === 0) return;
    if (!hasActiveSelection()) {
      stopSelectionScroll();
      return;
    }
    var touch = e.touches[0];
    var scroller = findScroller(e.target);
    if (!scroller) {
      stopSelectionScroll();
      return;
    }
    var rect = scroller.getBoundingClientRect();
    var y = touch.clientY;
    var direction = 0;
    var depth = 0;
    if (y < rect.top + EDGE_PX) {
      direction = -1;
      depth = (rect.top + EDGE_PX - y) / EDGE_PX;
    } else if (y > rect.bottom - EDGE_PX) {
      direction = 1;
      depth = (y - (rect.bottom - EDGE_PX)) / EDGE_PX;
    }
    if (direction === 0) {
      stopSelectionScroll();
      return;
    }
    selTouching = true;
    selScroller = scroller;
    selDirection = direction;
    // 6px/frame at the zone edge, up to 20px/frame at the very edge.
    selSpeed = 6 + Math.min(1, Math.max(0, depth)) * 14;
    if (!selRafId) {
      selRafId = requestAnimationFrame(selectionScrollStep);
    }
  }, { passive: true, capture: true });

  function endSelectionTouch() {
    selTouching = false;
    selScroller = null;
    stopSelectionScroll();
  }
  document.addEventListener('touchend', endSelectionTouch, true);
  document.addEventListener('touchcancel', endSelectionTouch, true);
} catch (err) { try { console.log('[OAF] script error: ' + (err && err.stack || err)); } catch (e) {} }
})();
""".trimIndent()
}

