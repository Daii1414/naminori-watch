package com.nagi.naminori.watch

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) {
            if (intent?.getStringExtra("debug_screen") == "done") vm.debugShowDone()
            intent?.getStringExtra("debug_card")?.let { vm.debugShowCard(it) }
        }
        handleIntent(intent)
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.screen, state.offline.syncing) {
                // Keep the screen on while reviewing and while downloading the offline deck:
                // a watch app that goes to the watch face is frozen by the system.
                if (state.screen == Screen.REVIEW || state.offline.syncing) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            RoundFace { NaminoriApp(state = state, vm = vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** The watch tile opens the app with [EXTRA_QUICK_REVIEW]: go straight to the review. */
    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_QUICK_REVIEW, false) == true) {
            i.removeExtra(EXTRA_QUICK_REVIEW)
            vm.requestQuickReview()
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    companion object {
        const val EXTRA_QUICK_REVIEW = "quick_review"
    }
}

@Composable
fun NaminoriApp(state: UiState, vm: AppViewModel) {
    Box(Modifier.fillMaxSize().background(Bg)) {
        AnimatedContent(
            targetState = state,
            contentKey = { it.screen },
            transitionSpec = {
                (fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.94f)) togetherWith
                    (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.98f))
            },
            label = "screen",
            modifier = Modifier.fillMaxSize()
        ) { s ->
            when (s.screen) {
                Screen.LOADING -> LoadingScreen()
                Screen.SETUP -> TokenScreen(
                    error = s.tokenError,
                    hasToken = s.canCancelToken,
                    onSubmit = vm::submitToken,
                    onCancel = vm::backFromToken
                )
                Screen.HOME -> HomeScreen(s, vm)
                Screen.DECKS -> DecksScreen(s, vm)
                Screen.REVIEW -> ReviewScreen(s, vm)
                Screen.DONE -> DoneScreen(s, vm)
            }
        }
    }
}
