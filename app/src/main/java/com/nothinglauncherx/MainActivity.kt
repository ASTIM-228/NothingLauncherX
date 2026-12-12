package com.nothinglauncherx

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.*

class MainActivity : Activity() {
    private val bg = Color.rgb(8, 8, 8)
    private val panel = Color.rgb(22, 22, 22)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 155, 155)
    private val red = Color.rgb(229, 57, 53)
    private lateinit var root: LinearLayout
    private lateinit var appList: LinearLayout
    private lateinit var search: EditText
    private var allApps: List<android.content.pm.ResolveInfo> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildHome()
        loadApps()
    }

    private fun rounded(color: Int, radius: Float = 24f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

    private fun buildHome() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(18))
            setBackgroundColor(bg)
        }
        setContentView(root)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(label("NOTHING", 13f, white, true))
        val dot = label("  ●", 11f, red, true)
        top.addView(dot)
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val settings = label("•••", 22f, white, true).apply {
            setPadding(dp(12), dp(4), dp(4), dp(4))
            setOnClickListener { showSettings() }
        }
        top.addView(settings)
        root.addView(top)

        root.addView(space(34))
        val time = label(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date()), 68f, white, true)
        time.letterSpacing = -0.04f
        root.addView(time)

        val date = label(
            java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.util.Date()).uppercase(),
            12f, muted, true
        )
        date.letterSpacing = 0.12f
        root.addView(date)

        root.addView(space(28))
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(panel, 22f)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val mark = label("✳", 26f, red, true)
        quick.addView(mark)
        val quickText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        quickText.addView(label("NOTHING LAUNCHER X", 11f, white, true))
        quickText.addView(label("Твой экран. Твои правила.", 12f, muted))
        quick.addView(quickText)
        root.addView(quick, LinearLayout.LayoutParams(-1, -2))

        root.addView(space(26))
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(label("ПРИЛОЖЕНИЯ", 12f, white, true))
        titleRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        titleRow.addView(label("ОТКРЫТЬ ВСЕ  ↓", 10f, red, true).apply {
            setOnClickListener { showAppDrawer() }
        })
        root.addView(titleRow)

        root.addView(space(12))
        search = EditText(this).apply {
            hint = "Поиск приложений"
            setHintTextColor(muted)
            setTextColor(white)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(16), 0, dp(16), 0)
            background = rounded(panel, 18f)
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(48)))
        search.setOnEditorActionListener { _, _, _ ->
            showAppDrawer(search.text.toString())
            true
        }

        root.addView(space(12))
        appList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(appList, LinearLayout.LayoutParams(-1, 0, 1f))

        val footer = label("N L X     •     EXPERIMENTAL BUILD 0.1", 9f, muted, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(footer)
    }

    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        allApps = packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        renderSuggestedApps()
    }

    private fun renderSuggestedApps() {
        appList.removeAllViews()
        val chosen = allApps.take(4)
        chosen.forEach { info ->
            val row = appRow(info)
            appList.addView(row)
        }
        if (chosen.isEmpty()) {
            appList.addView(label("Приложения не найдены", 13f, muted))
        }
    }

    private fun appRow(info: android.content.pm.ResolveInfo): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = rounded(bg, 16f)
            setOnClickListener { launch(info) }
        }
        val icon = ImageView(this).apply {
            setImageDrawable(info.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(38), dp(38)))
        val name = label(info.loadLabel(packageManager).toString(), 14f, white, true)
        name.setPadding(dp(14), 0, 0, 0)
        row.addView(name, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(label("↗", 17f, muted))
        return row
    }

    private fun showAppDrawer(query: String = "") {
        val filtered = allApps.filter {
            it.loadLabel(packageManager).toString().contains(query, ignoreCase = true)
        }
        val names = filtered.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Все приложения")
            .setItems(names) { _, which -> launch(filtered[which]) }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun launch(info: android.content.pm.ResolveInfo) {
        val launchIntent = packageManager.getLaunchIntentForPackage(info.activityInfo.packageName)
        if (launchIntent != null) startActivity(launchIntent)
    }

    private fun showSettings() {
        val options = arrayOf("Выбрать обои", "Настройки Android", "О приложении")
        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Nothing Launcher X")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        try {
                            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER))
                        } catch (_: Exception) {
                            startActivity(Intent(Intent.ACTION_SET_WALLPAPER))
                        }
                    }
                    1 -> startActivity(Intent(Settings.ACTION_SETTINGS))
                    2 -> AlertDialog.Builder(this)
                        .setTitle("Nothing Launcher X v0.1")
                        .setMessage("Экспериментальный лаунчер в стиле Nothing OS. Это ранняя версия проекта.")
                        .setPositiveButton("ОК", null).show()
                }
            }.show()
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
