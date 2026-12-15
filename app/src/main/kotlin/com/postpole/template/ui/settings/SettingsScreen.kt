package com.postpole.template.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.template.BuildConfig
import com.postpole.template.R
import com.postpole.template.data.ThemeMode
import com.postpole.template.util.launchSafelyOrToast
import com.postpole.template.util.startExternalActivity
import java.util.Currency

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPro: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    privacyViewModel: PrivacyOptionsViewModel = hiltViewModel(),
) {
    val privacyOptionsRequired by privacyViewModel.required.collectAsStateWithLifecycle()
    val privacyUnavailable = stringResource(com.postpole.core.R.string.core_privacy_options_unavailable)
    val isPro by viewModel.isPro.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by viewModel.dynamicColor.collectAsStateWithLifecycle()
    val currency by viewModel.defaultCurrency.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver
    val snackbarHostState = remember { SnackbarHostState() }

    val dialogs = rememberSettingsDialogState()

    // Storage Access Framework: the system picker grants access to the one chosen file, so no
    // storage permission is needed.
    val exportJson = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { viewModel.exportJson(resolver, it) } }
    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> uri?.let { viewModel.exportCsv(resolver, it) } }
    val pickImport = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> dialogs.pendingImport = uri?.toString() }

    val messages = rememberEventMessages()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { snackbarHostState.showSnackbar(messages(it)) }
    }
    val hasError by viewModel.hasError.collectAsStateWithLifecycle()
    val errorMessage = stringResource(R.string.error_generic)
    LaunchedEffect(hasError) {
        if (hasError) {
            // Consume first so the message cannot reappear after rotation.
            viewModel.onErrorShown()
            snackbarHostState.showSnackbar(errorMessage)
        }
    }
    LaunchedEffect(privacyViewModel, snackbarHostState) {
        privacyViewModel.events.collect { snackbarHostState.showSnackbar(privacyUnavailable) }
    }

    SettingsContent(
        isPro = isPro,
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        currency = currency,
        privacyOptionsRequired = privacyOptionsRequired,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenPro = onOpenPro,
        onThemeClick = { dialogs.showTheme = true },
        onDynamicColorChange = viewModel::setDynamicColor,
        onCurrencyClick = { dialogs.showCurrency = true },
        onExportJson = { context.launchSafelyOrToast { exportJson.launch(backupFileName("json")) } },
        onImportJson = { context.launchSafelyOrToast { pickImport.launch(arrayOf("application/json", "text/plain", "*/*")) } },
        onExportCsv = { context.launchSafelyOrToast { exportCsv.launch(backupFileName("csv")) } },
        onRestore = viewModel::restore,
        onPrivacyOptions = { context.findActivity()?.let(privacyViewModel::open) },
    )

    SettingsDialogs(
        showTheme = dialogs.showTheme,
        onDismissTheme = { dialogs.showTheme = false },
        themeMode = themeMode,
        onThemeSelected = viewModel::setThemeMode,
        showCurrency = dialogs.showCurrency,
        onDismissCurrency = { dialogs.showCurrency = false },
        currency = currency,
        onCurrencySelected = viewModel::setDefaultCurrency,
        pendingImport = dialogs.pendingImport,
        onDismissImport = { dialogs.pendingImport = null },
        onConfirmImport = { viewModel.importJson(resolver, Uri.parse(it)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsContent(
    isPro: Boolean,
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    currency: String?,
    privacyOptionsRequired: Boolean,
    onBack: () -> Unit,
    onOpenPro: () -> Unit,
    onThemeClick: () -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onCurrencyClick: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onRestore: () -> Unit,
    onPrivacyOptions: () -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val context = LocalContext.current
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_settings)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            SectionHeader(R.string.settings_section_appearance)
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_theme)) },
                supportingContent = { Text(stringResource(themeMode.label())) },
                modifier = Modifier.clickable(onClick = onThemeClick),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_dynamic_color)) },
                supportingContent = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                        Text(stringResource(R.string.settings_dynamic_color_unsupported))
                    }
                },
                trailingContent = {
                    Switch(
                        checked = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                        onCheckedChange = onDynamicColorChange,
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                    )
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_currency)) },
                supportingContent = { Text(currency?.let(::currencyLabel) ?: "") },
                modifier = Modifier.clickable(onClick = onCurrencyClick),
            )
            HorizontalDivider()

            SectionHeader(R.string.settings_section_data)
            ListItem(
                headlineContent = { Text(stringResource(R.string.backup_export_json)) },
                supportingContent = { Text(stringResource(R.string.backup_export_json_hint)) },
                modifier = Modifier.clickable(onClick = onExportJson),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.backup_import_json)) },
                supportingContent = { Text(stringResource(R.string.backup_import_json_hint)) },
                modifier = Modifier.clickable(onClick = onImportJson),
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.backup_export_csv)) },
                modifier = Modifier.clickable(onClick = onExportCsv),
            )
            HorizontalDivider()

            SectionHeader(R.string.settings_section_pro)
            if (isPro) {
                ListItem(headlineContent = { Text(stringResource(R.string.pro_active)) })
            } else {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.upgrade_to_pro)) },
                    modifier = Modifier.clickable(onClick = onOpenPro),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.pro_restore)) },
                modifier = Modifier.clickable(onClick = onRestore),
            )
            HorizontalDivider()

            SectionHeader(R.string.settings_section_about)
            // Only where UMP says the user must be able to change their ad consent choices.
            if (privacyOptionsRequired) {
                ListItem(
                    headlineContent = { Text(stringResource(com.postpole.core.R.string.core_privacy_options)) },
                    supportingContent = { Text(stringResource(com.postpole.core.R.string.core_privacy_options_summary)) },
                    modifier = Modifier.clickable(onClick = onPrivacyOptions),
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_version)) },
                supportingContent = { Text(BuildConfig.VERSION_NAME) },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_privacy_policy)) },
                modifier = Modifier.clickable {
                    context.openLink(Intent(Intent.ACTION_VIEW, Uri.parse(context.getString(R.string.privacy_policy_url))))
                },
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_feedback)) },
                supportingContent = { Text(stringResource(R.string.support_email)) },
                modifier = Modifier.clickable {
                    val email = context.getString(R.string.support_email)
                    context.openLink(
                        Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
                            putExtra(
                                Intent.EXTRA_SUBJECT,
                                context.getString(R.string.settings_feedback_subject, context.getString(R.string.app_name)),
                            )
                        },
                    )
                },
            )
        }
    }
}

/** Dialog visibility and the picked import file; saved so they survive rotation. */
internal class SettingsDialogState(
    showTheme: MutableState<Boolean>,
    showCurrency: MutableState<Boolean>,
    pendingImport: MutableState<String?>,
) {
    var showTheme by showTheme
    var showCurrency by showCurrency
    var pendingImport by pendingImport
}

@Composable
internal fun rememberSettingsDialogState(): SettingsDialogState {
    val theme = rememberSaveable { mutableStateOf(false) }
    val currency = rememberSaveable { mutableStateOf(false) }
    val import = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(theme, currency, import) { SettingsDialogState(theme, currency, import) }
}

@Composable
internal fun SettingsDialogs(
    showTheme: Boolean,
    onDismissTheme: () -> Unit,
    themeMode: ThemeMode,
    onThemeSelected: (ThemeMode) -> Unit,
    showCurrency: Boolean,
    onDismissCurrency: () -> Unit,
    currency: String?,
    onCurrencySelected: (String) -> Unit,
    pendingImport: String?,
    onDismissImport: () -> Unit,
    onConfirmImport: (String) -> Unit,
) {
    if (showTheme) {
        ChoiceDialog(
            title = R.string.settings_theme,
            onDismiss = onDismissTheme,
        ) {
            ThemeMode.entries.forEach { mode ->
                Row(
                    Modifier.fillMaxWidthClickable {
                        onThemeSelected(mode)
                        onDismissTheme()
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = mode == themeMode, onClick = null)
                    Text(stringResource(mode.label()), Modifier.padding(start = 12.dp))
                }
            }
        }
    }

    if (showCurrency) {
        val codes = remember { Currency.getAvailableCurrencies().map { it.currencyCode }.sorted() }
        AlertDialog(
            onDismissRequest = onDismissCurrency,
            title = { Text(stringResource(R.string.settings_currency)) },
            text = {
                LazyColumn {
                    items(codes, key = { it }) { code ->
                        Row(
                            Modifier.fillMaxWidthClickable {
                                onCurrencySelected(code)
                                onDismissCurrency()
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = code == currency, onClick = null)
                            Text(currencyLabel(code), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissCurrency) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    pendingImport?.let { uriString ->
        AlertDialog(
            onDismissRequest = onDismissImport,
            title = { Text(stringResource(R.string.backup_import_confirm_title)) },
            text = { Text(stringResource(R.string.backup_import_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfirmImport(uriString)
                        onDismissImport()
                    },
                ) { Text(stringResource(R.string.backup_import_confirm_action)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissImport) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun SectionHeader(titleRes: Int) {
    Text(
        stringResource(titleRes),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun ChoiceDialog(title: Int, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Column { content() } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private tailrec fun Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Modifier.fillMaxWidthClickable(onClick: () -> Unit): Modifier =
    fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 12.dp)

private fun ThemeMode.label(): Int = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

private fun currencyLabel(code: String): String =
    runCatching { "$code — ${Currency.getInstance(code).displayName}" }.getOrDefault(code)

private fun backupFileName(extension: String): String {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    return "backup-$date.$extension"
}

private fun Context.openLink(intent: Intent) {
    startExternalActivity(intent)
}

/** Resolves [SettingsEvent]s to localized text. */
@Composable
private fun rememberEventMessages(): (SettingsEvent) -> String {
    val exported = stringResource(R.string.backup_exported_generic)
    val exportFailed = stringResource(R.string.backup_export_failed)
    val imported = stringResource(R.string.backup_imported_generic)
    val importInvalid = stringResource(R.string.backup_import_invalid)
    val importFailed = stringResource(R.string.backup_import_failed)
    val restoreChecked = stringResource(R.string.restore_checked)
    val restoreFailed = stringResource(R.string.restore_failed)
    return { event ->
        when (event) {
            is SettingsEvent.Exported -> exported
            SettingsEvent.ExportFailed -> exportFailed
            is SettingsEvent.Imported -> imported
            SettingsEvent.ImportInvalid -> importInvalid
            SettingsEvent.ImportFailed -> importFailed
            SettingsEvent.RestoreChecked -> restoreChecked
            SettingsEvent.RestoreFailed -> restoreFailed
        }
    }
}
