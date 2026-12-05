package com.rosso.formationlab.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

private fun hideLoading() { js("{ const e = document.getElementById('loading'); if (e) e.remove(); }") }

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(document.body!!) {
        App()
    }
    hideLoading()
}
