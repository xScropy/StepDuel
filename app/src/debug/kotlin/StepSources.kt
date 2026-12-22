package app.stepduel.steps

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

fun createStepSource(context: Context): StepSource = FakeStepSource(context, RecordingApiSource(context))

/** Test builds only: replaces the recorder with steps added by button. */
class FakeStepSource(context: Context, private val real: StepSource) : StepSource {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override suspend fun ensureRecording() =
        if (prefs.getBoolean(ENABLED, false)) SourceStatus.READY else real.ensureRecording()

    override suspend fun read(fromMs: Long, toMs: Long): List<MinuteSteps> {
        if (!prefs.getBoolean(ENABLED, false)) return real.read(fromMs, toMs)
        return prefs.all.mapNotNull { (key, value) -> key.toLongOrNull()?.let { MinuteSteps(it, value as Int) } }
            .filter { it.minute * MINUTE_MS in fromMs until toMs }.sortedBy { it.minute }
    }

    companion object {
        const val PREFS = "fake_steps"
        const val ENABLED = "enabled"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TestStepControls(onChanged: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences(FakeStepSource.PREFS, Context.MODE_PRIVATE)
    var enabled by remember { mutableStateOf(prefs.getBoolean(FakeStepSource.ENABLED, false)) }
    fun add(minutesAgo: Int, minutes: Int, rate: Int) {
        val end = System.currentTimeMillis() / MINUTE_MS - minutesAgo
        prefs.edit().apply {
            for (m in end - minutes + 1..end) putInt("$m", minOf(240, prefs.getInt("$m", 0) + rate))
        }.commit()
        onChanged()
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(enabled, label = { Text("TEST: fake steps") }, onClick = {
            enabled = !enabled
            prefs.edit().putBoolean(FakeStepSource.ENABLED, enabled).commit(); onChanged()
        })
        if (enabled) {
            OutlinedButton({ add(0, 10, 100) }) { Text("+1000 now") }
            OutlinedButton({ for (d in 1..9) add(d * 1440 - d * 37, 20 + d * 7 % 60, 105) }) { Text("Fill 9 days") }
        }
    }
}
