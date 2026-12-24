package com.obsidian.androidfixes

import android.content.ClipDescription
import android.os.Bundle
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputContentInfo
import de.robv.android.xposed.XposedBridge

/**
 * Wraps the WebView's InputConnection and strips U+FFFC from every piece of
 * text the keyboard commits or composes, before the WebView ever sees it.
 *
 * finishComposingText() carries no text argument in the Android API: the
 * composing text was already delivered through setComposingText(), which is
 * stripped here, so finishing composition can only commit clean text.
 *
 * Every strip that actually removes a character is logged with its path
 * (2.72), so the LSPosed log proves which input route leaks OBJ on device
 * instead of guessing.
 */
internal class SanitizingInputConnection(target: InputConnection) :
    InputConnectionWrapper(target, true) {

    private fun stripLogged(path: String, text: CharSequence?): CharSequence? {
        val clean = ObjStripper.strip(text)
        if (text != null && clean !== text) {
            val removed = text.length - (clean?.length ?: 0)
            if (removed > 0) {
                XposedBridge.log(
                    "[ObsidianAndroidFixes] obj-strip path=$path removed=$removed"
                )
            }
        }
        return clean
    }

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        return super.commitText(stripLogged("commitText", text), newCursorPosition)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        return super.setComposingText(
            stripLogged("setComposingText", text), newCursorPosition
        )
    }

    override fun finishComposingText(): Boolean {
        // No text argument exists to strip; the composing text was already
        // sanitized in setComposingText() above.
        return super.finishComposingText()
    }

    override fun commitCompletion(completionInfo: CompletionInfo?): Boolean {
        if (completionInfo == null) return super.commitCompletion(null)
        val cleanText = stripLogged("commitCompletion", completionInfo.text)
        if (cleanText === completionInfo.text) {
            return super.commitCompletion(completionInfo)
        }
        return super.commitCompletion(
            CompletionInfo(completionInfo.id, completionInfo.position, cleanText)
        )
    }

    override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean {
        if (correctionInfo == null) return super.commitCorrection(null)
        val cleanOld = stripLogged("commitCorrection.old", correctionInfo.oldText)
        val cleanNew = stripLogged("commitCorrection.new", correctionInfo.newText)
        if (cleanOld === correctionInfo.oldText && cleanNew === correctionInfo.newText) {
            return super.commitCorrection(correctionInfo)
        }
        return super.commitCorrection(
            CorrectionInfo(correctionInfo.offset, cleanOld, cleanNew)
        )
    }

    /**
     * Rich-content insertion (API 25+, so safe at minSdk 26). InputContentInfo
     * carries a content Uri, a ClipDescription, and an optional link Uri; it
     * has no text body, so the only place U+FFFC can ride in is the
     * description label. Strip that, rebuild with the public constructor
     * (no API 30 Builder needed), and log every commitContent so the device
     * log shows whether this path is used at all. Any OBJ placeholder the
     * editor itself creates for the embedded object is removed afterwards
     * by the document cleanup in JsHelper.
     */
    override fun commitContent(
        inputContentInfo: InputContentInfo,
        flags: Int,
        opts: Bundle?
    ): Boolean {
        val description = inputContentInfo.description
        val label = description?.label
        val cleanLabel = stripLogged("commitContent.label", label)
        val mimeTypes = if (description != null) {
            (0 until description.mimeTypeCount).map { description.getMimeType(it) }
        } else {
            emptyList()
        }
        XposedBridge.log(
            "[ObsidianAndroidFixes] obj-strip path=commitContent seen " +
                "mime=${mimeTypes.joinToString(",")} labelHadObj=${cleanLabel !== label}"
        )
        if (cleanLabel === label || description == null) {
            return super.commitContent(inputContentInfo, flags, opts)
        }
        val cleanDescription = ClipDescription(cleanLabel, mimeTypes.toTypedArray())
        val cleanInfo = InputContentInfo(
            inputContentInfo.contentUri,
            cleanDescription,
            inputContentInfo.linkUri
        )
        return super.commitContent(cleanInfo, flags, opts)
    }
}
