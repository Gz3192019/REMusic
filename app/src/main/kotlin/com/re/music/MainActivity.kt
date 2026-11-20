package com.re.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.re.music.ui.RemusicApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // 最先装崩溃兜底：后面任何一步炸了都能看到堆栈
        installCrashCatcher(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            RemusicApp()
        }
    }
}
