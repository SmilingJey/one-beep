package io.github.smilingjey.onebeep.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.net.toUri
import io.github.smilingjey.onebeep.R
import io.github.smilingjey.onebeep.timers.TimerDuration
import io.github.smilingjey.onebeep.timers.TimerOccurrence
import io.github.smilingjey.onebeep.timers.TimerStatus
import io.github.smilingjey.onebeep.ui.theme.OneBeepTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OneBeepApp(model: TimerViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = pickedSound(result.data)
            if (uri != null) model.chooseSound(context.applicationContext, uri)
        }
    }
    val chooseSound = {
        model.stopPreview()
        try {
            picker.launch(
                Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, state.sound.uri.toUri())
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI),
            )
        } catch (_: ActivityNotFoundException) {
            model.reportError("На устройстве недоступен выбор системного звука")
        }
    }
    val allowAlarms = {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()),
                )
            } catch (_: ActivityNotFoundException) {
                model.reportError("Откройте доступ «Будильники и напоминания» в настройках Android")
            }
        }
    }

    OneBeepTheme {
        BackHandler(enabled = state.showForm) { model.showList() }
        Scaffold(
            modifier = Modifier.imePadding(),
            topBar = {
                TopAppBar(
                    title = { Text(if (state.showForm) "Новый таймер" else "Таймеры") },
                    actions = {
                        if (state.showForm) TextButton(onClick = model::showList) { Text("Таймеры") }
                    },
                )
            },
            floatingActionButton = {
                if (!state.showForm) {
                    FloatingActionButton(onClick = model::showForm) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = "Добавить таймер")
                    }
                }
            },
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets)) {
                if (!state.canSchedule) ExactAlarmNotice(allowAlarms)
                state.error?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
                if (state.showForm) {
                    key(state.formVersion) { TimerForm(state, model, chooseSound) }
                } else {
                    TimerList(state.timers, state.busy, model::delete)
                }
            }
        }
    }
}

@Composable
private fun ExactAlarmNotice(allow: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Разрешите точные сигналы", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(4.dp))
            Text("Чтобы таймер сработал вовремя даже при заблокированном экране.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = allow, modifier = Modifier.align(Alignment.End)) { Text("Разрешить") }
        }
    }
}

@Composable
private fun TimerForm(state: TimerUiState, model: TimerViewModel, chooseSound: () -> Unit) {
    var hours by rememberSaveable { mutableStateOf("000") }
    var minutes by rememberSaveable { mutableStateOf("00") }
    var seconds by rememberSaveable { mutableStateOf("00") }
    var comment by rememberSaveable { mutableStateOf("") }
    var repeating by rememberSaveable { mutableStateOf(false) }
    var volumeChanged by remember { mutableStateOf(false) }
    var movingWheels by remember { mutableStateOf(emptySet<String>()) }
    val keyboard = LocalSoftwareKeyboardController.current

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("Один раз", "Повторять").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = repeating == (index == 1),
                    onClick = { repeating = index == 1; model.clearError() },
                    shape = SegmentedButtonDefaults.itemShape(index, 2),
                    enabled = !state.busy,
                ) { Text(label) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DurationWheel(hours, 3, 999, "Часы", !state.busy, Modifier.weight(1.4f),
                onScrolling = { movingWheels = if (it) movingWheels + "hours" else movingWheels - "hours" },
                onChange = { if (hours != it) { hours = it; model.clearError() } },
            )
            TimeSeparator()
            DurationWheel(minutes, 2, 59, "Минуты", !state.busy, Modifier.weight(1f),
                onScrolling = { movingWheels = if (it) movingWheels + "minutes" else movingWheels - "minutes" },
                onChange = { if (minutes != it) { minutes = it; model.clearError() } },
            )
            TimeSeparator()
            DurationWheel(seconds, 2, 59, "Секунды", !state.busy, Modifier.weight(1f),
                onScrolling = { movingWheels = if (it) movingWheels + "seconds" else movingWheels - "seconds" },
                onChange = { if (seconds != it) { seconds = it; model.clearError() } },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Звук", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = chooseSound, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(state.sound.title, modifier = Modifier.padding(vertical = 8.dp), textAlign = TextAlign.Center)
            }
        }
        Column {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Громкость", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${state.volumePercent ?: 100}%", style = MaterialTheme.typography.labelLarge)
                }
                Slider(
                    value = (state.volumePercent ?: 100).toFloat(),
                    onValueChange = { value ->
                        val percent = value.roundToInt()
                        if (percent != state.volumePercent) {
                            volumeChanged = true
                            model.changeVolume(percent)
                        }
                    },
                    onValueChangeFinished = {
                        if (volumeChanged) {
                            volumeChanged = false
                            model.previewVolume()
                        }
                    },
                    valueRange = 0f..100f,
                    enabled = !state.busy && state.volumePercent != null,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Громкость сигнала" },
                )
            }
            // Compensate for built-in control padding while keeping the full touch target.
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                        value = state.vibrationEnabled ?: false,
                        enabled = !state.busy && state.vibrationEnabled != null && state.canVibrate,
                        role = Role.Checkbox,
                        onValueChange = model::changeVibration,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(checked = state.vibrationEnabled ?: false, onCheckedChange = null, enabled = !state.busy && state.vibrationEnabled != null && state.canVibrate)
                    Text("Вибрация", style = MaterialTheme.typography.bodyLarge)
                }
                if (!state.canVibrate) {
                    Text("Вибрация недоступна на этом устройстве", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it.replace('\n', ' ').replace('\r', ' '); model.clearError() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Комментарий (необязательно)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                enabled = !state.busy,
            )
        }
        Button(
            onClick = { keyboard?.hide(); model.add(hours, minutes, seconds, comment, repeating) },
            enabled = !state.busy && state.volumePercent != null && state.vibrationEnabled != null && movingWheels.isEmpty(),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(if (state.busy) "Сохранение…" else "Добавить") }
    }
}

@Composable
private fun TimeSeparator() {
    Text(":", fontFamily = FontFamily.Monospace, fontSize = 28.sp, modifier = Modifier.padding(bottom = 24.dp).width(14.dp), textAlign = TextAlign.Center)
}

@Composable
private fun TimerList(timers: List<TimerOccurrence>, busy: Boolean, delete: (Long) -> Unit) {
    if (timers.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Пока нет таймеров", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
        items(timers, key = { "${it.timer.id}/${it.status}" }) { occurrence ->
            val timer = occurrence.timer
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).alpha(if (occurrence.status == TimerStatus.PENDING) 1f else 0.4f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(formatMoment(occurrence.triggerAt), style = MaterialTheme.typography.titleMedium)
                    if (timer.comment.isNotEmpty()) Text(timer.comment, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    timer.periodMs?.let { Text("Период ${TimerDuration.format(it)}", style = MaterialTheme.typography.bodySmall) }
                    if (occurrence.status != TimerStatus.PENDING) {
                        Text(if (occurrence.status == TimerStatus.FIRED) "Сработал" else "Пропущен", style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = { delete(timer.id) }, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = if (timer.periodMs != null) {
                        "Удалить повторяющийся таймер ${formatMoment(occurrence.triggerAt)}"
                    } else "Удалить таймер ${formatMoment(occurrence.triggerAt)}")
                }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

private fun formatMoment(timestamp: Long): String = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm:ss", Locale.getDefault()))

private fun pickedSound(intent: Intent?): Uri? = if (Build.VERSION.SDK_INT >= 33) {
    intent?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
} else {
    @Suppress("DEPRECATION")
    intent?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
}
