package com.obsidian.androidfixes

import android.content.ClipData
import android.content.ClipDescription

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
     * otherwise a stripped copy. Spans are intentionally dropped on the
     * stripped copy: the placeholder spans are exactly what is being removed,
     * and plain text is what the editor should receive.
     */
    fun strip(text: CharSequence?): CharSequence? {
        if (text == null) return null
        if (!containsObj(text)) return text
        val sb = StringBuilder(text.length)
        for (i in text.indices) {
            val c = text[i]
            if (c != OBJ) sb.append(c)
        }
        return sb.toString()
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
            if (containsObj(item.text) || containsObj(item.htmlText)) {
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
        val cleaned = ClipData(ClipDescription(description.label, mimeTypes), items[0])
        for (i in 1 until items.size) {
            cleaned.addItem(items[i])
        }
        return cleaned
    }
}
