package com.metrolist.android.yume

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.android.onboarding.LegacyInstallMigration
import kotlinx.coroutines.launch

@Composable
internal fun YumeLegacyLibraryDialog(
    migration: LegacyInstallMigration,
    onReady: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val working by migration.operationInProgress.collectAsState()
    val result by migration.operationResult.collectAsState()
    var failed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(working, result) {
        val latest = result ?: return@LaunchedEffect
        if (working) return@LaunchedEffect
        migration.clearResult()
        if (latest.isSuccess) onReady() else failed = true
    }
    MaterialTheme(colorScheme = YumeDarkColors) {
        YumeDialog(stringResource(R.string.onboarding_migration_title), onDismiss = {}) {
            Text(
                stringResource(
                    if (failed) R.string.onboarding_migration_recovery_description else R.string.onboarding_migration_description,
                ),
                color = YumeMuted,
                fontSize = 13.sp,
            )
            YumeButton(
                stringResource(
                    if (working) {
                        R.string.loading
                    } else if (failed) {
                        R.string.retry
                    } else {
                        R.string.onboarding_migration_title
                    },
                ),
                {
                    migration.clearResult()
                    scope.launch { migration.migrate() }
                },
                Modifier.fillMaxWidth(),
                primary = true,
                enabled = !working,
            )
            if (failed) {
                YumeButton(
                    stringResource(R.string.onboarding_continue_without_migration),
                    {
                        migration.clearResult()
                        scope.launch { migration.startFresh() }
                    },
                    Modifier.fillMaxWidth(),
                    enabled = !working,
                )
            }
        }
    }
}
