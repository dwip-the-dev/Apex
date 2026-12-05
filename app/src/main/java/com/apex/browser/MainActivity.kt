package com.apex.browser

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.activity.compose.setContent
import com.apex.browser.ui.BrowserScreen
import com.apex.browser.ui.MainViewModel
import com.apex.browser.ui.theme.ApexTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            BrowserScreen(
                viewModel = viewModel,
                onExit = { finish() }
            )
        }

        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.dataString?.let { viewModel.loadAddress(it) }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun PreviewPlaceholder() {
    ApexTheme {
        // Preview-only placeholder; the real UI requires a GeckoView runtime.
    }
}
