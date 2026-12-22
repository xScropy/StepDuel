package app.stepduel.steps

import android.content.Context
import androidx.compose.runtime.Composable

fun createStepSource(context: Context): StepSource = RecordingApiSource(context)

/** Test controls exist only in debug builds. */
@Composable
fun TestStepControls(onChanged: () -> Unit) = Unit
