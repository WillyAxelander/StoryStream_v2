package com.storystream.v2.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.storystream.v2.R
import com.storystream.v2.ui.components.InfoCard

@Composable
fun LiveScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.live_heading),
            style = MaterialTheme.typography.headlineSmall,
        )
        InfoCard(
            icon = Icons.Outlined.ContentPaste,
            title = stringResource(R.string.live_quick_read_title),
            body = stringResource(R.string.live_quick_read_body),
        )
        InfoCard(
            icon = Icons.Outlined.Public,
            title = stringResource(R.string.live_browser_title),
            body = stringResource(R.string.live_browser_body),
        )
    }
}
