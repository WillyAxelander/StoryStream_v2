package com.storystream.v2.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.storystream.v2.R
import com.storystream.v2.domain.ServerStatus
import com.storystream.v2.ui.theme.statusColors

@Composable
fun ServerStatusPill(
    status: ServerStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = when (status) {
        ServerStatus.ONLINE -> MaterialTheme.statusColors.statusOnline
        ServerStatus.OFFLINE -> MaterialTheme.statusColors.statusOffline
        ServerStatus.CHECKING -> MaterialTheme.statusColors.statusChecking
        ServerStatus.NOT_CONFIGURED -> MaterialTheme.colorScheme.outline
    }
    val label = stringResource(
        when (status) {
            ServerStatus.ONLINE -> R.string.status_online
            ServerStatus.OFFLINE -> R.string.status_offline
            ServerStatus.CHECKING -> R.string.status_checking
            ServerStatus.NOT_CONFIGURED -> R.string.status_not_configured
        },
    )
    val description = stringResource(R.string.status_description, label)

    Surface(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape),
            )
            Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
