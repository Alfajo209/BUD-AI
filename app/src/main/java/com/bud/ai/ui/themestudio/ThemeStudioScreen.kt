package com.bud.ai.ui.themestudio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bud.ai.AppContainer
import com.bud.ai.assistant.OrbState
import com.bud.ai.data.preferences.AccentOption
import com.bud.ai.data.preferences.OrbStyle
import com.bud.ai.data.preferences.ThemeMode
import com.bud.ai.data.preferences.ThemePreferences
import com.bud.ai.data.preferences.WallpaperOption
import com.bud.ai.ui.components.AiOrb
import com.bud.ai.ui.components.BudLogo
import com.bud.ai.ui.components.BudTopBar
import com.bud.ai.ui.components.BudWordmark
import com.bud.ai.ui.components.CosmicBackground
import com.bud.ai.ui.components.GlassPanel
import com.bud.ai.ui.components.SectionLabel
import com.bud.ai.ui.components.VerticalSpace
import com.bud.ai.ui.theme.BudShape
import com.bud.ai.ui.theme.BudTheme
import com.bud.ai.ui.theme.WordmarkStyle
import com.bud.ai.ui.theme.budPalette
import kotlin.math.roundToInt

@Composable
fun ThemeStudioScreen(container: AppContainer, onBack: () -> Unit) {
    val vm: ThemeStudioViewModel = viewModel(factory = ThemeStudioViewModel.factory(container))
    val draft by vm.draft.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var previewState by rememberSaveable { mutableStateOf(OrbState.IDLE) }
    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    val palette = BudTheme.palette

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importWallpaper(uri)
    }
    val pickImage = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val d = draft ?: return
    val hasChanges = saved != null && d != saved

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            BudTopBar(
                title = "Theme Studio",
                subtitle = if (hasChanges) "Previewing unsaved changes" else "Customise BUD's look",
                onBack = onBack,
            )
            // Live preview of the draft theme.
            ThemePreview(d, previewState, Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OrbState.entries.forEach { s ->
                    FilterChip(
                        selected = previewState == s,
                        onClick = { previewState = s },
                        label = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = palette.textSecondary,
                            selectedContainerColor = palette.accent.copy(alpha = 0.22f),
                            selectedLabelColor = palette.textPrimary,
                        ),
                    )
                }
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { StudioSection("Theme") { ThemeModePicker(d) { m -> vm.update { it.copy(themeMode = m) } } } }
                item {
                    StudioSection("Wallpaper") {
                        WallpaperPicker(
                            draft = d,
                            importing = importing,
                            onSelect = { w ->
                                if (w == WallpaperOption.CUSTOM && d.customWallpaperPath == null) pickImage()
                                else vm.update { it.copy(wallpaper = w) }
                            },
                            onImport = pickImage,
                        )
                    }
                }
                item { StudioSection("Accent colour") { AccentPicker(d.accent) { a -> vm.update { it.copy(accent = a) } } } }
                item { StudioSection("Text size") { FontScaleControl(d.fontScale) { s -> vm.update { it.copy(fontScale = s) } } } }
                item { StudioSection("Orb appearance") { OrbStylePicker(d) { s -> vm.update { it.copy(orbStyle = s) } } } }
                item {
                    StudioSection("Motion & stars") {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                d.animationsEnabled, role = Role.Switch,
                                onValueChange = { v -> vm.update { it.copy(animationsEnabled = v) } },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Animations", style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                                Text("Orb motion, twinkling stars and transitions", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
                            }
                            Switch(checked = d.animationsEnabled, onCheckedChange = null)
                        }
                        VerticalSpace(8.dp)
                        val starsAvailable = d.wallpaper != WallpaperOption.SOLID
                        Row {
                            Text("Star intensity", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (starsAvailable) palette.textPrimary else palette.textMuted)
                            Text("${(d.starIntensity * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
                        }
                        Slider(
                            value = d.starIntensity,
                            onValueChange = { v -> vm.update { it.copy(starIntensity = v) } },
                            enabled = starsAvailable,
                        )
                        if (!starsAvailable) {
                            Text("The Solid wallpaper has no stars.", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = { confirmRestore = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Restore default settings")
                    }
                }
            }

            // Apply / discard.
            Row(
                Modifier.fillMaxWidth().background(palette.surface).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = vm::discard, enabled = hasChanges, modifier = Modifier.weight(1f)) { Text("Discard") }
                Button(onClick = { vm.apply() }, enabled = hasChanges, modifier = Modifier.weight(1f)) { Text("Apply") }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 96.dp))
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("Restore defaults?") },
            text = { Text("Returns BUD to the Cosmic Blue theme and removes any imported wallpaper.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.restoreDefaults()
                    confirmRestore = false
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text("Cancel") } },
        )
    }
}

/** Renders a miniature BUD screen using the draft theme. */
@Composable
private fun ThemePreview(draft: ThemePreferences, orbState: OrbState, modifier: Modifier = Modifier) {
    BudTheme(draft) {
        val p = BudTheme.palette
        Box(
            modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(BudShape.Panel)
                .border(1.dp, p.outline, BudShape.Panel)
                .semantics { contentDescription = "Live theme preview" },
        ) {
            CosmicBackground(Modifier.matchParentSize(), imageMaxDimension = 960)
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BudLogo(size = 22.dp)
                    Spacer(Modifier.width(8.dp))
                    BudWordmark(style = WordmarkStyle.copy(fontSize = WordmarkStyle.fontSize * 0.75f))
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = p.textSecondary, modifier = Modifier.size(18.dp))
                }
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(0.9f), contentAlignment = Alignment.Center) {
                        AiOrb(orbState, Modifier.size(130.dp), progress = if (orbState == OrbState.EXECUTING) 0.65f else null)
                    }
                    Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) {
                        Text(
                            "Battery status",
                            Modifier.clip(BudShape.UserBubble).background(p.userBubble).padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.onAccent,
                        )
                        Text(
                            "Your battery is at 82%.",
                            Modifier
                                .clip(BudShape.BudBubble)
                                .background(p.budBubble)
                                .border(1.dp, p.outline, BudShape.BudBubble)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = p.textPrimary,
                        )
                    }
                }
                Text(
                    "Text size ${(draft.fontScale * 100).roundToInt()}% · ${draft.themeMode.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun StudioSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SectionLabel(title)
        GlassPanel(Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
private fun selectableBorder(selected: Boolean) =
    if (selected) BudTheme.palette.accentText to 2.dp else BudTheme.palette.outline to 1.dp

@Composable
private fun ThemeModePicker(draft: ThemePreferences, onSelect: (ThemeMode) -> Unit) {
    val palette = BudTheme.palette
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemeMode.entries.forEach { mode ->
            val selected = draft.themeMode == mode
            val swatch = remember(mode, draft.accent) { budPalette(mode, draft.accent) }
            val (borderColor, borderWidth) = selectableBorder(selected)
            Column(
                Modifier
                    .weight(1f)
                    .clip(BudShape.Card)
                    .border(borderWidth, borderColor, BudShape.Card)
                    .clickable(role = Role.RadioButton) { onSelect(mode) }
                    .semantics { this.selected = selected }
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(swatch.background),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(swatch.accent))
                }
                VerticalSpace(8.dp)
                Text(mode.label, style = MaterialTheme.typography.labelLarge, color = palette.textPrimary, maxLines = 1)
            }
        }
    }
    VerticalSpace(8.dp)
    Text(draft.themeMode.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
}

@Composable
private fun WallpaperPicker(
    draft: ThemePreferences,
    importing: Boolean,
    onSelect: (WallpaperOption) -> Unit,
    onImport: () -> Unit,
) {
    val palette = BudTheme.palette
    val thumbPalette = remember(draft.themeMode, draft.accent) { budPalette(draft.themeMode, draft.accent) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WallpaperOption.entries.forEach { option ->
            val selected = draft.wallpaper == option
            val (borderColor, borderWidth) = selectableBorder(selected)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
                        .clickable(role = Role.RadioButton) { onSelect(option) }
                        .semantics { this.selected = selected },
                    contentAlignment = Alignment.Center,
                ) {
                    val hasImage = option != WallpaperOption.CUSTOM || draft.customWallpaperPath != null
                    if (hasImage) {
                        CosmicBackground(
                            Modifier.matchParentSize(),
                            prefs = draft.copy(wallpaper = option),
                            palette = thumbPalette,
                            animate = false,
                            imageMaxDimension = 320,
                        )
                    } else {
                        Box(Modifier.matchParentSize().background(thumbPalette.background))
                    }
                    when {
                        option == WallpaperOption.CUSTOM && importing ->
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        option == WallpaperOption.CUSTOM && draft.customWallpaperPath == null ->
                            Icon(Icons.Rounded.Add, contentDescription = "Import wallpaper", tint = thumbPalette.textPrimary)
                        selected ->
                            Icon(
                                Icons.Rounded.Check, contentDescription = null, tint = Color.White,
                                modifier = Modifier.size(24.dp).clip(CircleShape).background(palette.accent).padding(3.dp),
                            )
                    }
                }
                VerticalSpace(6.dp)
                Text(option.label, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
    if (draft.customWallpaperPath != null) {
        TextButton(onClick = onImport, enabled = !importing) { Text("Import a different image") }
    } else {
        VerticalSpace(8.dp)
        Text("Tap Custom image to import a photo from your gallery.", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
    }
}

@Composable
private fun AccentPicker(selected: AccentOption, onSelect: (AccentOption) -> Unit) {
    val palette = BudTheme.palette
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AccentOption.entries.forEach { accent ->
            val isSelected = accent == selected
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .border(if (isSelected) 2.dp else 0.dp, if (isSelected) palette.textPrimary else Color.Transparent, CircleShape)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(Color(accent.argb))
                    .clickable(role = Role.RadioButton) { onSelect(accent) }
                    .semantics {
                        contentDescription = accent.label
                        this.selected = isSelected
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
    VerticalSpace(8.dp)
    Text(selected.label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
}

@Composable
private fun FontScaleControl(scale: Float, onChange: (Float) -> Unit) {
    val palette = BudTheme.palette
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("A", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        Slider(
            value = scale,
            onValueChange = { onChange((it * 20).roundToInt() / 20f) },
            valueRange = ThemePreferences.MIN_FONT_SCALE..ThemePreferences.MAX_FONT_SCALE,
            steps = 8,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        Text("A", style = MaterialTheme.typography.titleLarge, color = palette.textSecondary)
    }
    Text("${(scale * 100).roundToInt()}% of your system text size", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
}

@Composable
private fun OrbStylePicker(draft: ThemePreferences, onSelect: (OrbStyle) -> Unit) {
    val palette = BudTheme.palette
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OrbStyle.entries.forEach { style ->
            val selected = draft.orbStyle == style
            val (borderColor, borderWidth) = selectableBorder(selected)
            Column(
                Modifier
                    .weight(1f)
                    .clip(BudShape.Card)
                    .border(borderWidth, borderColor, BudShape.Card)
                    .clickable(role = Role.RadioButton) { onSelect(style) }
                    .semantics { this.selected = selected }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AiOrb(OrbState.IDLE, Modifier.size(64.dp), style = style, animationsEnabled = false)
                Text(style.label, style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
            }
        }
    }
    VerticalSpace(8.dp)
    Text(draft.orbStyle.description, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
}
