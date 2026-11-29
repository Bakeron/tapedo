package io.github.bakeron.tapedo.speech

import android.content.Context
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** This phone can recognise speech on the phone itself - otherwise the system may go online by itself. */
fun onDeviceRecognition(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

/** [onDeviceRecognition], checked again on every return to the app - the person may have just installed it. */
@Composable
fun rememberOnDeviceRecognition(): Boolean {
    val context = LocalContext.current
    var available by remember(context) { mutableStateOf(onDeviceRecognition(context)) }
    LifecycleResumeEffect(context) {
        available = onDeviceRecognition(context)
        onPauseOrDispose { }
    }
    return available
}
