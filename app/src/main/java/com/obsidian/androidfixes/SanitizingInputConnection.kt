package com.obsidian.androidfixes

import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper

/**
 * Wraps the WebView's InputConnection and strips U+FFFC from every piece of
 * text the keyboard commits or composes, before the WebView ever sees it.
 *
 * finishComposingText() carries no text argument in the Android API: the
 * composing text was already delivered through setComposingText(), which is
 * stripped here, so finishing composition can only commit clean text.
 */
internal class SanitizingInputConnection(target: InputConnection) :
    InputConnectionWrapper(target, true) {

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        return super.commitText(ObjStripper.strip(text), newCursorPosition)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        return super.setComposingText(ObjStripper.strip(text), newCursorPosition)
    }

    override fun finishComposingText(): Boolean {
        // No text argument exists to strip; the composing text was already
        // sanitized in setComposingText() above.
        return super.finishComposingText()
    }

    override fun commitCompletion(completionInfo: CompletionInfo?): Boolean {
        if (completionInfo == null) return super.commitCompletion(null)
        val cleanText = ObjStripper.strip(completionInfo.text)
        if (cleanText === completionInfo.text) {
            return super.commitCompletion(completionInfo)
        }
        return super.commitCompletion(
            CompletionInfo(completionInfo.id, completionInfo.position, cleanText)
        )
    }

    override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean {
        if (correctionInfo == null) return super.commitCorrection(null)
        val cleanOld = ObjStripper.strip(correctionInfo.oldText)
        val cleanNew = ObjStripper.strip(correctionInfo.newText)
        if (cleanOld === correctionInfo.oldText && cleanNew === correctionInfo.newText) {
            return super.commitCorrection(correctionInfo)
        }
        return super.commitCorrection(
            CorrectionInfo(correctionInfo.offset, cleanOld, cleanNew)
        )
    }
}
