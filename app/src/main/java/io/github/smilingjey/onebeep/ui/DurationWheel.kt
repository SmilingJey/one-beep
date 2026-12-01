package io.github.smilingjey.onebeep.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun DurationWheel(
    value: String,
    digits: Int,
    maximum: Int,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    onScrolling: (Boolean) -> Unit,
    onChange: (String) -> Unit,
) {
    val count = maximum + 1
    val middle = count * 1000
    val list = rememberLazyListState(initialFirstVisibleItemIndex = middle + value.toInt())
    val scope = rememberCoroutineScope()
    val change by rememberUpdatedState(onChange)
    val scrolling by rememberUpdatedState(onScrolling)
    val selected by remember {
        derivedStateOf {
            val layout = list.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
                ?: list.firstVisibleItemIndex
        }
    }

    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to selected }.collect { (moving, index) ->
            scrolling(moving)
            change((index % count).toString().padStart(digits, '0'))
            if (!moving) {
                val centered = middle + index % count
                if (list.firstVisibleItemIndex != centered || list.firstVisibleItemScrollOffset != 0) {
                    list.scrollToItem(centered)
                }
            }
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(144.dp).clearAndSetSemantics {
                contentDescription = label
                stateDescription = value
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..maximum.toFloat(), maximum - 1)
                if (!enabled) disabled()
                setProgress { requested ->
                    if (enabled) {
                        scope.launch { list.animateScrollToItem(middle + requested.roundToInt().coerceIn(0, maximum)) }
                    }
                    enabled
                }
            },
        ) {
            Column(Modifier.align(Alignment.Center).fillMaxWidth().height(48.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.weight(1f))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 48.dp),
                flingBehavior = rememberSnapFlingBehavior(list),
                userScrollEnabled = enabled,
            ) {
                items(count * 2001) { index ->
                    Box(
                        Modifier.fillMaxWidth().height(48.dp).clickable(enabled = enabled) {
                            scope.launch { list.animateScrollToItem(index) }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            (index % count).toString().padStart(digits, '0'),
                            fontFamily = FontFamily.Monospace,
                            fontSize = if (index == selected) 28.sp else 20.sp,
                            color = if (index == selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
