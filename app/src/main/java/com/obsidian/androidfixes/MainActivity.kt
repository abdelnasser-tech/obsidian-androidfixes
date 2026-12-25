package com.obsidian.androidfixes

import android.app.Activity
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply {
            textSize = 16f
            setPadding(48, 48, 48, 48)
            text = """
                Obsidian Android Fixes 2.77

                LSPosed module for md.obsidian.

                Enable this module in LSPosed, keep the scope set to
                Obsidian (md.obsidian), then force-stop and reopen Obsidian.

                Fixes included:
                1. Strips U+FFFC (OBJ) characters from keyboard input,
                   composing text, clipboard reads, paste, and beforeinput,
                   and deletes OBJ already stored in a note when that
                   note is opened (Live Preview and Reading view).
                2. Hardware layer + immediate WebView timer resume, plus a
                   Live Preview parse helper that only force-parses up to
                   the viewport plus 4000 chars when the syntax tree lags.
                3. Selection auto-scroll when a touch selection reaches
                   within 56px of the scroller edge.
                4. Keyboard resume: if the keyboard was open when you
                   left Obsidian, it reopens on return, after any
                   Live Preview flip or view refresh settles.

                Combined module. Disable the old
                com.obsidian.keyboardresume module; running both
                would double-wrap input and double-restore.
            """.trimIndent()
        }
        setContentView(ScrollView(this).apply { addView(text) })
    }
}
