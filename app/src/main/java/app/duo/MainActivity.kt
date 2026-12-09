package app.duo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.duo.ui.DuoApp
import app.duo.ui.theme.DuoTheme

class MainActivity : ComponentActivity() {
    private val vm: DuoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DuoTheme { DuoApp(vm) } }
    }
}
