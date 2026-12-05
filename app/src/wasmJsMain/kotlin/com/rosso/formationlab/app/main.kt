package com.rosso.formationlab.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.rosso.formationlab.engine.JumpFile
import com.rosso.formationlab.engine.JumpLink
import kotlinx.browser.document

private fun hideLoading() { js("{ const e = document.getElementById('loading'); if (e) e.remove(); }") }
private fun pageHash(): String = js("window.location.hash")
private fun clearHash() { js("history.replaceState(null, '', window.location.pathname)") }

/** A jump carried in the page address (#j=...), as jump-file text. Empty text means a broken link. */
private fun linkedJump(): String? {
    val hash = pageHash()
    if (!hash.startsWith("#j=")) return null
    clearHash() // so a reload does not add the same jump again
    return runCatching { JumpFile.encode(JumpLink.decode(hash.removePrefix("#j="))) }.getOrDefault("")
}

private fun onHashChange(changed: () -> Unit) { js("window.addEventListener('hashchange', () => changed())") }

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    var incoming by mutableStateOf(linkedJump())
    // A jump link pasted into a tab where the app is already open arrives as a hash change.
    onHashChange { linkedJump()?.let { incoming = it } }
    ComposeViewport(document.body!!) {
        App(incoming) { incoming = null }
    }
    hideLoading()
}
