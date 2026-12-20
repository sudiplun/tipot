package com.sudiplun.tipot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sudiplun.tipot.ui.TipotApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val coreError = (application as NoteSafeApplication).coreError
        setContent { TipotApp(coreError) }
    }
}
