package com.ppsshh89.fourai

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import com.ppsshh89.fourai.ui.ChatScreen
import com.ppsshh89.fourai.ui.ChatUiEvent
import com.ppsshh89.fourai.ui.ChatViewModel
import com.ppsshh89.fourai.ui.theme.FourAiChatTheme

/**
 * 4원소 AI 단톡방 메인 액티비티
 * - Compose UI 호스팅
 * - SAF JSON 백업 파일 선택기 연동
 */
class MainActivity : ComponentActivity() {

    private val chatViewModel: ChatViewModel by viewModels()

    private val openBackupPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            chatViewModel.restoreFromPickedUri(uri)
        }
    }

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
                            ChatUiEvent.OpenBackupFilePicker -> {
                                openBackupPickerLauncher.launch(
                                    arrayOf("application/json", "text/plain", "*/*")
                                )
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
