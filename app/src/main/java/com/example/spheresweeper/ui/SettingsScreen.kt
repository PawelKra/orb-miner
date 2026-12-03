package com.example.spheresweeper.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.spheresweeper.R
import com.example.spheresweeper.logic.AppLanguage
import com.example.spheresweeper.logic.AppLanguages
import com.example.spheresweeper.logic.SaveBackup
import com.example.spheresweeper.ui.theme.GameTheme
import com.example.spheresweeper.ui.theme.GameThemes
import com.example.spheresweeper.ui.theme.themeColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The two actions of the results backup: [onExport] and [onImport] each open a system file picker. Made by
 * [rememberBackupActions].
 */
internal class BackupActions(val onExport: () -> Unit, val onImport: () -> Unit)

/**
 * Registers the file pickers of the results backup and shows a short message about each export or
 * import once it ends ([GameViewModel.backupResult]). Called once above every screen (MainActivity), so
 * a launcher keeps its saved key across a rotation and the end of the process while a picker is open,
 * and the picked file still reaches it whichever screen then shows. The file work runs in the view model.
 */
@Composable
internal fun rememberBackupActions(vm: GameViewModel): BackupActions {
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) vm.exportResults(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importResultsFrom(uri)
    }
    val backupResult = vm.backupResult
    LaunchedEffect(backupResult) {
        if (backupResult != null) {
            Toast.makeText(context, backupMessageRes(backupResult), Toast.LENGTH_SHORT).show()
            vm.clearBackupResult()
        }
    }
    return BackupActions(
        onExport = {
            val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            exportLauncher.launch(context.getString(R.string.backup_file_name, date))
        },
        onImport = { importLauncher.launch(arrayOf("text/plain", "*/*")) },
    )
}

/**
 * Settings: flags by long press, vibrations, the app language, the theme and the results backup. A wide
 * landscape page shows the switches, the language and the backup on the left and the themes on the
 * right. [backup] opens the file pickers of [rememberBackupActions].
 */
@Composable
internal fun SettingsScreen(vm: GameViewModel, backup: BackupActions) {
    MenuPage(title = stringResource(R.string.settings_title), onBack = { vm.backToMenu() }) { twoPanes ->
        if (twoPanes) {
            PagePanes(
                left = {
                    SettingSwitches(vm)
                    Spacer(Modifier.height(16.dp))
                    LanguagePicker()
                    Spacer(Modifier.height(16.dp))
                    BackupButtons(backup)
                },
                right = { ThemePicker(selected = vm.theme, onSelect = { vm.updateTheme(it) }) },
            )
        } else {
            PageColumn {
                SettingSwitches(vm)
                Spacer(Modifier.height(16.dp))
                LanguagePicker()
                Spacer(Modifier.height(16.dp))
                ThemePicker(selected = vm.theme, onSelect = { vm.updateTheme(it) })
                Spacer(Modifier.height(16.dp))
                BackupButtons(backup)
            }
        }
    }
}

/** The switches of the gestures and the vibrations. */
@Composable
private fun SettingSwitches(vm: GameViewModel) {
    SettingRow(
        title = stringResource(R.string.setting_long_press),
        description = stringResource(R.string.setting_long_press_desc),
        checked = vm.flagByLongPress,
        onCheckedChange = { vm.updateFlagByLongPress(it) },
    )
    Spacer(Modifier.height(10.dp))
    SettingRow(
        title = stringResource(R.string.setting_haptics),
        description = stringResource(R.string.setting_haptics_desc),
        checked = vm.hapticsEnabled,
        onCheckedChange = { vm.updateHapticsEnabled(it) },
    )
}

/**
 * Export and import of results and settings through a text file the player picks with the system file
 * picker, so they survive uninstalling the app. [backup] opens the pickers; the view model writes or
 * reads the file off the main thread and merges an import into the stored results ([SaveBackup.merge]),
 * and [rememberBackupActions] shows a short message about how it went.
 */
@Composable
private fun BackupButtons(backup: BackupActions) {
    val colors = themeColors
    Text(
        text = stringResource(R.string.backup_title),
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp),
    )
    Text(
        text = stringResource(R.string.backup_desc),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 8.dp),
    )
    GlowTextButton(
        text = stringResource(R.string.backup_export),
        onClick = backup.onExport,
        modifier = Modifier.fillMaxWidth(),
        primary = false,
    )
    Spacer(Modifier.height(10.dp))
    GlowTextButton(
        text = stringResource(R.string.backup_import),
        onClick = backup.onImport,
        modifier = Modifier.fillMaxWidth(),
        primary = false,
    )
}

/**
 * App language choice: "System", which follows the phone, then every language of [AppLanguages.all]
 * named in its own language. The chips form a radio group; a choice recreates the activity in the new
 * language at once ([AppLocale.choose]), and that recreation also reads the choice afresh.
 */
@Composable
private fun LanguagePicker() {
    val colors = themeColors
    val context = LocalContext.current
    val chosen = remember(context) { AppLocale.chosen(context) }
    Text(
        text = stringResource(R.string.setting_language),
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp),
    )
    Text(
        text = stringResource(R.string.setting_language_desc),
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 8.dp),
    )
    val options: List<AppLanguage?> = listOf<AppLanguage?>(null) + AppLanguages.all
    val systemName = stringResource(R.string.language_system)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (row in options.chunked(LANGUAGE_COLUMNS)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (language in row) {
                    ChoiceChip(
                        text = language?.endonym ?: systemName,
                        selected = language == chosen,
                        onClick = { context.findActivity()?.let { AppLocale.choose(it, language) } },
                        modifier = Modifier.weight(1f),
                    )
                }
                // A short last row keeps the chip width of the full rows.
                for (k in row.size until LANGUAGE_COLUMNS) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The activity behind [this] context, or null when there is none. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Message shown for [result]. */
private fun backupMessageRes(result: BackupResult): Int = when (result) {
    BackupResult.EXPORTED -> R.string.backup_export_done
    BackupResult.EXPORT_FAILED -> R.string.backup_export_failed
    BackupResult.IMPORTED -> R.string.backup_import_done
    BackupResult.IMPORT_FAILED -> R.string.backup_import_failed
    BackupResult.IMPORT_INVALID -> R.string.backup_import_invalid
}

/**
 * Theme choice: one tile per registered theme, drawn in that theme's own colours and font, with its
 * name, a "123" sample in its number colours and dots of its ball palette. The tiles form a radio
 * group for accessibility services; a choice applies at once.
 */
@Composable
private fun ThemePicker(selected: GameTheme, onSelect: (GameTheme) -> Unit) {
    Text(
        text = stringResource(R.string.setting_theme),
        style = MaterialTheme.typography.titleMedium,
        color = themeColors.textPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, bottom = 8.dp),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (row in GameThemes.all.chunked(THEME_COLUMNS)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (theme in row) {
                    ThemeTile(
                        theme = theme,
                        selected = theme.id == selected.id,
                        onClick = { onSelect(theme) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // A short last row keeps the tile width of the full rows.
                for (k in row.size until THEME_COLUMNS) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** One theme in its own background, font and colours; the selected tile has a thick accent border. */
@Composable
private fun ThemeTile(theme: GameTheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val ui = theme.ui
    val sphere = theme.sphere
    val font = theme.font
    val name = stringResource(theme.nameRes)
    val description = stringResource(R.string.setting_theme_desc, name)
    val numbers = sphere.numbers
    val southCovered = sphere.covered.first()
    val northCovered = sphere.covered.last()
    val dots = listOf(
        Color(southCovered.r, southCovered.g, southCovered.b),
        Color(northCovered.r, northCovered.g, northCovered.b),
        Color(sphere.flag),
        Color(sphere.far),
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(ui.backgroundTop, ui.backgroundBottom)))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) ui.primary else ui.panelBorder.copy(alpha = 0.8f),
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = name,
                style = TextStyle(
                    color = ui.textPrimary,
                    fontSize = (17f * font.scale).sp,
                    fontFamily = font.family,
                    fontWeight = font.weight ?: FontWeight.SemiBold,
                ),
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            RadioMark(selected = selected, color = ui.primary, ring = ui.textSecondary)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(sphere.revealedSwatch))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                for (n in 1..3) {
                    Text(
                        text = n.toString(),
                        style = TextStyle(
                            color = Color(numbers[minOf(n, numbers.size - 1)]),
                            fontSize = (18f * font.scale).sp,
                            fontFamily = font.family,
                            fontWeight = font.weight ?: FontWeight.Bold,
                            fontFeatureSettings = "tnum, lnum",
                        ),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            for (dot in dots) {
                Spacer(Modifier.width(4.dp))
                Canvas(Modifier.size(12.dp)) {
                    drawCircle(dot)
                    drawCircle(ui.textPrimary.copy(alpha = 0.25f), style = Stroke(width = 1.dp.toPx()))
                }
            }
        }
    }
}

/** Radio indicator of a theme tile: a ring, filled in [color] when [selected]. */
@Composable
private fun RadioMark(selected: Boolean, color: Color, ring: Color) {
    Canvas(Modifier.size(18.dp)) {
        val r = size.minDimension / 2f
        val stroke = 1.8.dp.toPx()
        drawCircle(if (selected) color else ring, radius = r - stroke / 2f, style = Stroke(width = stroke))
        if (selected) drawCircle(color, radius = r * 0.5f)
    }
}

/** Language chips per row in the settings. */
private const val LANGUAGE_COLUMNS = 3

/** Theme tiles per row in the settings. */
private const val THEME_COLUMNS = 2
