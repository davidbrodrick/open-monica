package au.csiro.atnf.monica

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import au.csiro.atnf.monica.ui.MonicaApp
import au.csiro.atnf.monica.ui.MonicaViewModel
import au.csiro.atnf.monica.ui.theme.MonicaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MonicaTheme {
                val vm: MonicaViewModel = viewModel()
                MonicaApp(viewModel = vm)
            }
        }
    }
}
