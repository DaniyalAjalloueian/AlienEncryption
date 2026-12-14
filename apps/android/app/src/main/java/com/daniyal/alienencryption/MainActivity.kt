package com.daniyal.alienencryption

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.daniyal.alienencryption.ui.AlienEncryptionApp

class MainActivity : FragmentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      var darkActive by remember { mutableStateOf<Boolean?>(null) }
      AlienEncryptionApp(
        onThemeResolved = { dark ->
          if (dark != darkActive) {
            darkActive = dark
            val barStyle =
              if (dark) {
                SystemBarStyle.dark(Color.TRANSPARENT)
              } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
              }
            enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
          }
        },
      )
    }
  }
}
