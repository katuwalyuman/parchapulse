package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.LocalAppStrings
import com.example.core.UiState
import com.example.core.spoken
import com.example.data.NotificationItem
import com.example.ui.components.EmptyState
import com.example.ui.components.FoldLine
import com.example.ui.components.ListenButton
import com.example.ui.components.SectionTitle
import com.example.ui.components.pageWidth
import com.example.ui.components.stateItems

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdatesSheet(
    notifications: UiState<List<NotificationItem>>,
    onRetry: () -> Unit,
    onMarkRead: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.background) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle(strings.updatesTitle, Modifier.pageWidth(), strings.updatesNote) }
            stateItems(
                state = notifications,
                key = { it.id },
                failedTitle = { it.updatesFailed },
                onRetry = onRetry,
                empty = { EmptyState(strings.noUpdates) },
            ) { UpdateRow(it, onMarkRead) }
        }
    }
}

@Composable
private fun UpdateRow(item: NotificationItem, onMarkRead: (String) -> Unit) {
    val strings = LocalAppStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                item.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (item.readStatus) FontWeight.Normal else null,
            )
            ListenButton(spoken(item.title, item.body), item.title)
        }
        Text(item.body, style = MaterialTheme.typography.bodyMedium)
        Text(
            strings.timeAgo(item.createdAt?.toDate()?.time),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!item.readStatus) TextButton(onClick = { onMarkRead(item.id) }) { Text(strings.markRead) }
        FoldLine(Modifier.padding(top = 8.dp))
    }
}
