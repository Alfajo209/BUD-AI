package com.bud.ai.ui.capabilities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bud.ai.AppContainer
import com.bud.ai.tools.Risk
import com.bud.ai.tools.ToolSpec
import com.bud.ai.ui.components.BudTopBar
import com.bud.ai.ui.components.GlassPanel
import com.bud.ai.ui.components.SectionLabel
import com.bud.ai.ui.components.VerticalSpace
import com.bud.ai.ui.theme.BudColors
import com.bud.ai.ui.theme.BudShape
import com.bud.ai.ui.theme.BudTheme

/** Spec screen 4. Generated from the tool registry, so it lists only what BUD can really do on this phone. */
@Composable
fun CapabilitiesScreen(container: AppContainer, onBack: () -> Unit) {
    val palette = BudTheme.palette
    val groups = remember {
        container.tools.registry.available()
            .map { it.spec }
            .groupBy { it.category }
            .toSortedMap(compareBy { it.ordinal })
    }

    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        BudTopBar(title = "Capabilities", subtitle = "What BUD can do on this phone", onBack = onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Say or type any of these. BUD checks every request before acting, asks before preparing a message, " +
                        "and never sends messages, places calls or saves events for you — the app it opens lets you finish.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                )
            }
            groups.forEach { (category, specs) ->
                item(key = category.name) {
                    VerticalSpace(6.dp)
                    SectionLabel(category.title)
                }
                items(specs, key = { it.name }) { spec -> CapabilityCard(spec) }
            }
        }
    }
}

@Composable
private fun CapabilityCard(spec: ToolSpec) {
    val palette = BudTheme.palette
    GlassPanel(Modifier.fillMaxWidth(), shape = BudShape.Card, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                spec.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = palette.textPrimary,
                fontWeight = FontWeight.SemiBold,
            )
            if (spec.risk == Risk.CONFIRM) {
                Text(
                    "Asks you first",
                    Modifier
                        .clip(BudShape.Pill)
                        .background(BudColors.Attention.copy(alpha = 0.18f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = BudColors.Attention,
                )
            }
        }
        VerticalSpace(4.dp)
        Text(spec.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        VerticalSpace(8.dp)
        spec.examples.forEach { example ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("“", style = MaterialTheme.typography.bodyMedium, color = palette.accentText)
                Spacer(Modifier.width(2.dp))
                Text("$example”", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
            }
        }
    }
}
