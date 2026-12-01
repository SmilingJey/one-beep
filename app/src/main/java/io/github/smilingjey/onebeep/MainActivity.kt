package io.github.smilingjey.onebeep

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import io.github.smilingjey.onebeep.ui.OneBeepApp
import io.github.smilingjey.onebeep.ui.TimerViewModel

class MainActivity : ComponentActivity() {
    private val timers by lazy {
        val container = (application as OneBeepApplication).container
        ViewModelProvider(this, TimerViewModel.Factory(container))[TimerViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null && intent.getBooleanExtra(OPEN_LIST, false)) timers.showList()
        setContent {
            OneBeepApp(timers)
        }
    }

    override fun onResume() {
        super.onResume()
        timers.resume()
    }

    override fun onStop() {
        timers.stopPreview()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(OPEN_LIST, false)) {
            timers.showList()
        } else if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            timers.showForm()
        }
    }

    companion object {
        const val OPEN_LIST = "open_list"
    }
}
