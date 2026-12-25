package com.obsidian.androidfixes

import android.content.ClipData
import android.content.ClipDescription
import android.text.SpannableStringBuilder
import android.text.Spanned

/**
 * Removes U+FFFC OBJECT REPLACEMENT CHARACTER from text.
 *
 * Some keyboards and some clipboard sources emit
 * U+FFFC as a placeholder for embedded objects. Obsidian/CodeMirror then
 * stores that character in the note, where it corrupts rendering and sync.
 */
internal object ObjStripper {

    const val OBJ: Char = '\uFFFC'

    fun containsObj(text: CharSequence?): Boolean {
        if (text == null) return false
        for (i in text.indices) {
            if (text[i] == OBJ) return true
        }
        return false
    }

    /**
     * Returns [text] unchanged (same instance) when it contains no U+FFFC,
     * otherwise a stripped copy. Spans on surviving text are preserved
     * with adjusted offsets so IME composing/annotation display is kept.
     */
    fun strip(text: CharSequence?): CharSequence? {
        if (text == null) return null
        if (!containsObj(text)) return text
        val sb = StringBuilder(text.length)
        val map = IntArray(text.length + 1)
        for (i in text.indices) {
            map[i] = sb.length
            val c = text[i]
            if (c != OBJ) sb.append(c)
        }
        map[text.length] = sb.length
        if (text !is Spanned) return sb.toString()
        val out = SpannableStringBuilder(sb)
        for (span in text.getSpans(0, text.length, Any::class.java)) {
            val start = map[text.getSpanStart(span).coerceIn(0, text.length)]
            val end = map[text.getSpanEnd(span).coerceIn(0, text.length)]
            if (end > start) {
                out.setSpan(span, start, end, text.getSpanFlags(span))
            }
        }
        return out
    }

    fun stripString(text: String?): String? {
        if (text == null) return null
        if (text.indexOf(OBJ) < 0) return text
        return text.replace(OBJ.toString(), "")
    }

    /**
     * Returns a sanitized copy of [clip] if any item's plain text or HTML
     * contains U+FFFC, otherwise returns [clip] itself. Label, MIME types,
     * URIs and intents are preserved.
     */
    fun stripClip(clip: ClipData?): ClipData? {
        if (clip == null) return null
        var dirty = false
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i)
            if (containsObj(item.text) || containsObj(item.htmlText) || containsObj(clip.description.label)) {
                dirty = true
                break
            }
        }
        if (!dirty) return clip

        val description = clip.description
        val mimeTypes = Array(description.mimeTypeCount) { description.getMimeType(it) }
        val items = (0 until clip.itemCount).map { i ->
            val item = clip.getItemAt(i)
            ClipData.Item(strip(item.text), stripString(item.htmlText), item.intent, item.uri)
        }
        if (items.isEmpty()) return clip
        val cleaned = ClipData(ClipDescription(strip(description.label), mimeTypes), items[0])
        try { cleaned.description.extras = description.extras } catch (_: Throwable) {}
        for (i in 1 until items.size) {
            cleaned.addItem(items[i])
        }
        return cleaned
    }
}
