package com.postpole.core.prompt.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.postpole.core.R
import com.postpole.core.prompt.ProPromptDismissMethod
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The app's copy for one trigger. [body] takes the Play price as `%1$s`; [bodyNoPrice] is used until
 * a price has loaded. Keep [benefits] to 2-3 entries. [preview] is an optional real-feature preview
 * (it should set its own semantics description).
 */
data class ProPromptContent(
    @param:StringRes val title: Int,
    @param:StringRes val body: Int,
    @param:StringRes val bodyNoPrice: Int,
    val benefits: List<Int>,
    val preview: (@Composable () -> Unit)? = null,
)

@Composable
private fun bodyText(content: ProPromptContent, price: String?): String =
    if (price != null) stringResource(content.body, price) else stringResource(content.bodyNoPrice)

/** Dismissible bottom sheet. Never full screen. [onDismiss] is reported once, after the sheet has animated away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProPromptSheet(
    content: ProPromptContent,
    price: String?,
    onUnlock: () -> Unit,
    onDismiss: (ProPromptDismissMethod) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val reported = remember { AtomicBoolean(false) }
    fun report(method: ProPromptDismissMethod) {
        if (reported.compareAndSet(false, true)) onDismiss(method)
    }
    fun hideThenReport(method: ProPromptDismissMethod) {
        scope.launch {
            sheetState.hide()
            report(method)
        }
    }

    ModalBottomSheet(
        // Scrim tap, drag and system back all arrive here.
        onDismissRequest = { report(ProPromptDismissMethod.SWIPE) },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = stringResource(content.title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(top = 12.dp),
                )
                IconButton(
                    onClick = { hideThenReport(ProPromptDismissMethod.CLOSE) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.core_pro_prompt_close_sheet_cd))
                }
            }
            Text(
                text = bodyText(content, price),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            content.benefits.forEach { BenefitRow(it) }
            content.preview?.let { preview ->
                Box(Modifier.fillMaxWidth().heightIn(max = 160.dp).clip(MaterialTheme.shapes.medium)) { preview() }
            }
            Button(
                onClick = onUnlock,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    if (price != null) {
                        stringResource(R.string.core_pro_prompt_unlock_price, price)
                    } else {
                        stringResource(R.string.core_pro_prompt_unlock_no_price)
                    },
                )
            }
            TextButton(
                onClick = { hideThenReport(ProPromptDismissMethod.NOT_NOW) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.core_pro_prompt_not_now))
            }
        }
    }
}

@Composable
private fun BenefitRow(@StringRes text: Int) {
    val label = stringResource(text)
    val description = stringResource(R.string.core_pro_prompt_benefit_cd, label)
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Dismissible inline card for a main screen's list header. It never covers content. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProPromptCard(
    content: ProPromptContent,
    price: String?,
    onSeePro: () -> Unit,
    onDismiss: (ProPromptDismissMethod) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = stringResource(content.title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(top = 12.dp),
                )
                IconButton(
                    onClick = { onDismiss(ProPromptDismissMethod.CLOSE) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.core_pro_prompt_close_card_cd))
                }
            }
            Text(text = bodyText(content, price), style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilledTonalButton(onClick = onSeePro, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.core_pro_prompt_see_pro))
                }
                TextButton(
                    onClick = { onDismiss(ProPromptDismissMethod.NOT_NOW) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.core_pro_prompt_not_now))
                }
            }
        }
    }
}
