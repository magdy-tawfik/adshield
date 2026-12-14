package com.magdytawfik.adshield.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.magdytawfik.adshield.BuildConfig
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.ui.components.ShieldCard
import com.magdytawfik.adshield.ui.theme.adShieldColors

@Composable
fun AboutScreen() {
    val colors = adShieldColors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_about")
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.about_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted
        )
        Spacer(Modifier.height(16.dp))

        ShieldCard(title = stringResource(R.string.about_limits_title)) {
            LimitRow(stringResource(R.string.about_limit_1))
            LimitRow(stringResource(R.string.about_limit_2))
            LimitRow(stringResource(R.string.about_limit_3))
            LimitRow(stringResource(R.string.about_limit_4))
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(title = stringResource(R.string.about_privacy_title)) {
            Text(
                text = stringResource(R.string.about_privacy_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(title = stringResource(R.string.about_lists_title)) {
            Text(
                text = stringResource(R.string.about_lists_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(title = stringResource(R.string.about_fonts_title)) {
            Text(
                text = stringResource(R.string.about_fonts_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LimitRow(text: String) {
    val colors = adShieldColors
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 10.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted
        )
    }
}
