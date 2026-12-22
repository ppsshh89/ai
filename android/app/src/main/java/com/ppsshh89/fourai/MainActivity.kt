package com.ppsshh89.fourai

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import com.ppsshh89.fourai.ui.ChatScreen
import com.ppsshh89.fourai.ui.ChatUiEvent
import com.ppsshh89.fourai.ui.ChatViewModel
import com.ppsshh89.fourai.ui.theme.FourAiChatTheme

/**
 * 4원소 AI 단톡방 메인 액티비티
 * - Compose UI 호스팅
 */
class MainActivity : ComponentActivity() {

    private val chatViewModel: ChatViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            FourAiChatTheme {
                LaunchedEffect(Unit) {
                    chatViewModel.events.collect { event ->
                        when (event) {
                            is ChatUiEvent.Toast -> {
                                Toast.makeText(this@MainActivity, event.message, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }

                ChatScreen(
                    viewModel = chatViewModel,
                    onShowToast = { msg ->
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}
