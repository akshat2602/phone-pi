package dev.remotepi

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class PairScanner : com.journeyapps.barcodescanner.CaptureActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
    }
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<RemoteModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent { Screens(model.state.collectAsStateWithLifecycle().value, model::dispatch) }
    }

    override fun onStart() {
        super.onStart()
        model.start()
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.stop()
        super.onStop()
    }
}
