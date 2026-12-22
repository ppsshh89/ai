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
import com.ppsshh89.fourai.web.CustomTabHelper

/**
 * 4원소 AI 단톡방 메인 액티비티
 * - Compose UI 호스팅
 * - 삼브 웹 카본 자동 인앱 팝업(Custom Tabs) 실행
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
                            is ChatUiEvent.OpenCarbonReview -> {
                                val opened = CustomTabHelper.openInAppTab(this@MainActivity, event.url)
                                if (!opened) {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "인앱 팝업을 열 수 있는 브라우저를 찾지 못했습니다.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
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
