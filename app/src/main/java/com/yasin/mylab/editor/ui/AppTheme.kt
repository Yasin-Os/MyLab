package com.yasin.mylab.editor.ui

import android.content.Context
import android.graphics.Color

data class StudioTheme(
    val id: String,
    val name: String,
    val isLight: Boolean,
    val bgDark: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val accentPrimary: Int,
    val accentSecondary: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val divider: Int,
    val selectedCardBg: Int
)

object AppThemes {
    val all: List<StudioTheme> = listOf(
        StudioTheme(
            id = "emerald_gold",
            name = "Emerald Gold",
            isLight = false,
            bgDark = Color.parseColor("#0B110F"),
            surface = Color.parseColor("#131C19"),
            surfaceElevated = Color.parseColor("#1D2A25"),
            accentPrimary = Color.parseColor("#10B981"),
            accentSecondary = Color.parseColor("#F59E0B"),
            textPrimary = Color.parseColor("#F3F4F6"),
            textSecondary = Color.parseColor("#9CA3AF"),
            divider = Color.parseColor("#243630"),
            selectedCardBg = Color.parseColor("#16382C")
        ),
        StudioTheme(
            id = "midnight_cyan",
            name = "Midnight Cyan",
            isLight = false,
            bgDark = Color.parseColor("#0B1120"),
            surface = Color.parseColor("#111A2E"),
            surfaceElevated = Color.parseColor("#1B2842"),
            accentPrimary = Color.parseColor("#06B6D4"),
            accentSecondary = Color.parseColor("#38BDF8"),
            textPrimary = Color.parseColor("#F1F5F9"),
            textSecondary = Color.parseColor("#94A3B8"),
            divider = Color.parseColor("#233454"),
            selectedCardBg = Color.parseColor("#13324A")
        ),
        StudioTheme(
            id = "royal_amethyst",
            name = "Royal Amethyst",
            isLight = false,
            bgDark = Color.parseColor("#110D1B"),
            surface = Color.parseColor("#1A1429"),
            surfaceElevated = Color.parseColor("#261E3B"),
            accentPrimary = Color.parseColor("#A855F7"),
            accentSecondary = Color.parseColor("#F472B6"),
            textPrimary = Color.parseColor("#FAF5FF"),
            textSecondary = Color.parseColor("#B6A6CC"),
            divider = Color.parseColor("#342850"),
            selectedCardBg = Color.parseColor("#2F1D4A")
        ),
        StudioTheme(
            id = "amoled_black",
            name = "AMOLED Black",
            isLight = false,
            bgDark = Color.parseColor("#000000"),
            surface = Color.parseColor("#0C0C0E"),
            surfaceElevated = Color.parseColor("#18181B"),
            accentPrimary = Color.parseColor("#22C55E"),
            accentSecondary = Color.parseColor("#FBBF24"),
            textPrimary = Color.parseColor("#FAFAFA"),
            textSecondary = Color.parseColor("#A1A1AA"),
            divider = Color.parseColor("#27272A"),
            selectedCardBg = Color.parseColor("#142D1E")
        ),
        StudioTheme(
            id = "studio_light",
            name = "Studio Light",
            isLight = true,
            bgDark = Color.parseColor("#E5E9EC"),
            surface = Color.parseColor("#FFFFFF"),
            surfaceElevated = Color.parseColor("#F1F5F9"),
            accentPrimary = Color.parseColor("#059669"),
            accentSecondary = Color.parseColor("#D97706"),
            textPrimary = Color.parseColor("#0F172A"),
            textSecondary = Color.parseColor("#475569"),
            divider = Color.parseColor("#CBD5E1"),
            selectedCardBg = Color.parseColor("#D1FAE5")
        )
    )

    fun byId(id: String?): StudioTheme = all.firstOrNull { it.id == id } ?: all.first()
}

object EditorPrefs {
    private const val PREF_NAME = "mylab_editor_prefs"
    private const val KEY_THEME = "theme_id"
    private const val KEY_SMART_GUIDES = "smart_guides"
    private const val KEY_SHOW_GRID = "show_grid"
    private const val KEY_GRID_DIVISIONS = "grid_divisions"
    private const val KEY_AUTOSAVE = "autosave_enabled"
    private const val KEY_GLOBAL_NOTES = "global_notes"

    private fun prefs(c: Context) = c.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getThemeId(c: Context): String = prefs(c).getString(KEY_THEME, "emerald_gold") ?: "emerald_gold"
    fun setThemeId(c: Context, id: String) = prefs(c).edit().putString(KEY_THEME, id).apply()

    fun isSmartGuidesEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_SMART_GUIDES, true)
    fun setSmartGuidesEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_SMART_GUIDES, v).apply()

    fun isShowGrid(c: Context): Boolean = prefs(c).getBoolean(KEY_SHOW_GRID, false)
    fun setShowGrid(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_SHOW_GRID, v).apply()

    fun getGridDivisions(c: Context): Int = prefs(c).getInt(KEY_GRID_DIVISIONS, 3).coerceIn(2, 12)
    fun setGridDivisions(c: Context, v: Int) = prefs(c).edit().putInt(KEY_GRID_DIVISIONS, v.coerceIn(2, 12)).apply()

    fun isAutoSaveEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTOSAVE, true)
    fun setAutoSaveEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean(KEY_AUTOSAVE, v).apply()

    fun getGlobalNotes(c: Context): String = prefs(c).getString(KEY_GLOBAL_NOTES, "") ?: ""
    fun setGlobalNotes(c: Context, notes: String) = prefs(c).edit().putString(KEY_GLOBAL_NOTES, notes).apply()
}
