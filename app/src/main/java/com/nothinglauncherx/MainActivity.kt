
package com.nothinglauncherx

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val bg = Color.rgb(8, 8, 8)
    private val panel = Color.rgb(25, 25, 25)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 155, 155)
    private val red = Color.rgb(229, 57, 53)

    private lateinit var root: LinearLayout
    private lateinit var desktop: LinearLayout
    private var allApps: List<android.content.pm.ResolveInfo> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0

        buildHome()
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        if (::desktop.isInitialized) loadApps()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius.toInt()).toFloat()
        }

    private fun text(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL
        if (bold) {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
    }

    private fun buildHome() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(12))
            setBackgroundColor(bg)
        }

        setContentView(root)

        // Верхняя панель
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(text("NOTHING", 14f, white, true))
        header.addView(text("  ●", 12f, red, true))

        header.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        header.addView(text("NLX  02", 11f, muted, true))
        root.addView(header)

        // Часы
        root.addView(space(42))

        val clock = text(
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
            68f, white, true
        )
        clock.letterSpacing = -0.05f
        root.addView(clock)

        val date = text(
            SimpleDateFormat(
                "EEEE, d MMMM",
                Locale.getDefault()
            ).format(Date()).uppercase(),
            12f, muted, true
        )
        date.letterSpacing = 0.1f
        root.addView(date)

        root.addView(space(38))

        // Заголовок рабочего стола
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        section.addView(text("МОЙ РАБОЧИЙ СТОЛ", 12f, white, true))
        section.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )
        section.addView(text("●", 9f, red, true))
        root.addView(section)

        root.addView(space(16))

        // Область иконок
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        desktop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(desktop)

        root.addView(
            scroll,
            LinearLayout.LayoutParams( -1, 0, 1f)
        )

        // Кнопка меню приложений
        val drawerButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 22f)
            setPadding(dp(12), dp(15), dp(12), dp(15))
            setOnClickListener { showAppDrawer() }
        }

        drawerButton.addView(text("ВСЕ ПРИЛОЖЕНИЯ", 12f, white, true))
        drawerButton.addView(text("   ↑", 16f, red, true))

        root.addView(
            drawerButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
            }
        )

        // Нижняя панель Dock
        root.addView(space(12))

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 24f)
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }

        dock.tag = "dock"
        root.addView(
            dock,
            LinearLayout.LayoutParams(-1, -2)
        )

        root.addView(space(6))
    }

    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)

        allApps = packageManager.queryIntentActivities(
            intent,
            PackageManager.MATCH_ALL
        )
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy {
                it.loadLabel(packageManager).toString().lowercase()
            }

        renderDesktop()
    }

    private fun renderDesktop() {
        desktop.removeAllViews()

        // Первые 8 приложений размещаем на рабочем столе
        val desktopApps = allApps.drop(4).take(8)

        desktopApps.chunked(4).forEach { rowApps ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }

            repeat(4) { index ->
                if (index < rowApps.size) {
                    row.addView(
                        appTile(rowApps[index]),
                        LinearLayout.LayoutParams(0, dp(112), 1f)
                    )
                } else {
                    row.addView(
                        View(this),
                        LinearLayout.LayoutParams(0, dp(112), 1f)
                    )
                }
            }

            desktop.addView(row)
        }

        if (desktopApps.isEmpty()) {
            desktop.addView(
                text("Здесь пока нет приложений", 13f, muted)
            )
        }

        renderDock()
    }

    private fun appTile(
        info: android.content.pm.ResolveInfo
    ): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(6), dp(3), dp(6))
            setOnClickListener { launch(info) }
        }

        val icon = ImageView(this).apply {
            setImageDrawable(info.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        tile.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))

        val name = text(
            info.loadLabel(packageManager).toString(),
            10f, white
        )
        name.gravity = Gravity.CENTER
        name.maxLines = 1
        name.ellipsize = android.text.TextUtils.TruncateAt.END

        tile.addView(
            name,
            LinearLayout.LayoutParams(-1, dp(28))
        )

        return tile
    }

    private fun renderDock() {
        val dock = root.findViewWithTag<LinearLayout>("dock")
            ?: return

        dock.removeAllViews()

        // Четыре приложения в нижней панели
        allApps.take(4).forEach { info ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setOnClickListener { launch(info) }
            }

            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }

            item.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)))

            dock.addView(
                item,
                LinearLayout.LayoutParams(0, dp(46), 1f)
            )
        }
    }

    private fun showAppDrawer() {
        val names = allApps.map {
            it.loadLabel(packageManager).toString()
        }.toTypedArray()

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Все приложения")
            .setItems(names) { _, which ->
                launch(allApps[which])
            }
            .setNegativeButton("Закрыть", null)
            .show()
    }

    private fun launch(info: android.content.pm.ResolveInfo) {
        val launchIntent = packageManager.getLaunchIntentForPackage(
            info.activityInfo.packageName
        )

        if (launchIntent != null) {
            startActivity(launchIntent)
        }
    }

    private fun space(height: Int): View =
        View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                1, dp(height)
            )
        }
}
