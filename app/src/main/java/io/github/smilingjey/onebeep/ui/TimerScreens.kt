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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.net.toUri
import io.github.smilingjey.onebeep.R
import io.github.smilingjey.onebeep.timers.TimerEntry
import io.github.smilingjey.onebeep.timers.TimerStatus
import io.github.smilingjey.onebeep.ui.theme.OneBeepTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    val keyboard = LocalSoftwareKeyboardController.current

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Через", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DurationField(hours, 3, "Часы", Modifier.weight(1.4f)) { hours = it; model.clearError() }
                TimeSeparator()
                DurationField(minutes, 2, "Минуты", Modifier.weight(1f)) { minutes = it; model.clearError() }
                TimeSeparator()
                DurationField(seconds, 2, "Секунды", Modifier.weight(1f)) { seconds = it; model.clearError() }
            }
            Text("От 5 секунд", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Звук", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = chooseSound, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                Text(state.sound.title, modifier = Modifier.padding(vertical = 8.dp), textAlign = TextAlign.Center)
            }
        }
        OutlinedTextField(
            value = comment,
            onValueChange = { comment = it.replace('\n', ' ').replace('\r', ' '); model.clearError() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Комментарий (необязательно)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            enabled = !state.busy,
        )
        Button(
            onClick = { keyboard?.hide(); model.add(hours, minutes, seconds, comment) },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(if (state.busy) "Сохранение…" else "Добавить") }
    }
}

@Composable
private fun DurationField(text: String, digits: Int, label: String, modifier: Modifier, onChange: (String) -> Unit) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(text)) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        BasicTextField(
            value = value,
            onValueChange = change@{ entered ->
                val numbers = entered.text.filter { it in '0'..'9' }
                if (numbers.length > digits && !value.text.all { it == '0' }) return@change
                val filtered = if (numbers.length > digits && value.text.all { it == '0' }) {
                    numbers.trimStart('0').ifEmpty { "0" }.take(digits)
                } else {
                    numbers.take(digits)
                }
                value = if (entered.text == filtered) entered else TextFieldValue(filtered, TextRange(filtered.length))
                onChange(filtered.ifEmpty { "0" })
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }.onFocusChanged { focus ->
                value = if (focus.isFocused) value.copy(selection = TextRange(0, value.text.length))
                    else TextFieldValue(value.text.ifEmpty { "0" }.padStart(digits, '0'))
            }.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        if (event.changes.any { it.previousPressed && !it.pressed }) {
                            value = value.copy(selection = TextRange(0, value.text.length))
                        }
                    }
                }
            },
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace, fontSize = 32.sp,
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TimeSeparator() {
    Text(":", fontFamily = FontFamily.Monospace, fontSize = 28.sp, modifier = Modifier.padding(bottom = 24.dp).width(14.dp), textAlign = TextAlign.Center)
}

@Composable
private fun TimerList(timers: List<TimerEntry>, busy: Boolean, delete: (Long) -> Unit) {
    if (timers.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Пока нет таймеров", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
        items(timers, key = { it.id }) { timer ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 16.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).alpha(if (timer.status == TimerStatus.PENDING) 1f else 0.4f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(formatMoment(timer.triggerAt), style = MaterialTheme.typography.titleMedium)
                    if (timer.comment.isNotEmpty()) Text(timer.comment, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (timer.status != TimerStatus.PENDING) {
                        Text(if (timer.status == TimerStatus.FIRED) "Сработал" else "Пропущен", style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = { delete(timer.id) }, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_delete), contentDescription = "Удалить таймер ${formatMoment(timer.triggerAt)}")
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
