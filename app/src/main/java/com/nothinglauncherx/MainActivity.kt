
package com.nothinglauncherx

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.widget.*

class MainActivity : Activity() {

    private val black = Color.rgb(8, 8, 8)
    private val white = Color.WHITE
    private val gray = Color.rgb(145, 145, 145)
    private val red = Color.rgb(230, 45, 45)
    private val panel = Color.rgb(28, 28, 28)

    private lateinit var root: LinearLayout
    private lateinit var desktop: LinearLayout
    private var drawerOpen = false
    private var downX = 0f
    private var downY = 0f

    private var apps =
        mutableListOf<android.content.pm.ResolveInfo>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = black
        window.navigationBarColor = black

        loadApps()
        showHome()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun background(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL

            if (bold) {
                typeface = Typeface.create(
                    "sans-serif",
                    Typeface.BOLD
                )
            }
        }
    }

    private fun spacer(height: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                1,
                dp(height)
            )
        }
    }

    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)

        apps = packageManager.queryIntentActivities(
            intent,
            PackageManager.MATCH_ALL
        )
            .filter {
                it.activityInfo.packageName != packageName
            }
            .sortedBy {
                it.loadLabel(packageManager)
                    .toString()
                    .lowercase()
            }
            .toMutableList()
    }

    private fun showHome() {
        drawerOpen = false

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(12))
            setBackgroundColor(black)
        }

        setContentView(root)

        // Верхняя строка
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(label("NOTHING", 14f, white, true))
        header.addView(label("  ●", 12f, red, true))

        header.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        header.addView(label("LAUNCHER X", 10f, gray, true))
        root.addView(header)

        root.addView(spacer(38))

        // Большие часы
        val clock = label("09:41", 68f, white, true)
        clock.letterSpacing = -0.06f
        root.addView(clock)

        val date = label(
            java.text.SimpleDateFormat(
                "EEEE, d MMMM",
                java.util.Locale.getDefault()
            ).format(java.util.Date()).uppercase(),
            11f,
            gray,
            true
        )
        root.addView(date)

        root.addView(spacer(34))

        // Заголовок приложений
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleRow.addView(
            label("FAVOURITES", 11f, white, true)
        )

        titleRow.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        titleRow.addView(label("●", 10f, red, true))
        root.addView(titleRow)

        root.addView(spacer(14))

        // Сетка рабочего стола
        val scroll = ScrollView(this).apply {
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

        renderDesktop()

        // Кнопка открытия меню
        val drawerButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = background(panel, 18)
            setPadding(dp(12), dp(15), dp(12), dp(15))

            setOnClickListener {
                showDrawer()
            }
        }

        drawerButton.addView(
            label("ALL APPS", 12f, white, true)
        )
        drawerButton.addView(
            label("   ↑", 17f, red, true)
        )

        root.addView(
            drawerButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
            }
        )

        root.addView(spacer(12))

        // Dock
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = background(panel, 22)
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }

        apps.take(4).forEach { app ->
            dock.addView(
                appIcon(app, 42),
                LinearLayout.LayoutParams(0, dp(48), 1f)
            )
        }

        root.addView(dock)
    }

    private fun renderDesktop() {
        desktop.removeAllViews()

        val favourites = apps.take(12)

        favourites.chunked(4).forEach { group ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            repeat(4) { index ->
                if (index < group.size) {
                    row.addView(
                        appTile(group[index]),
                        LinearLayout.LayoutParams(0, dp(108), 1f)
                    )
                } else {
                    row.addView(
                        View(this),
                        LinearLayout.LayoutParams(0, dp(108), 1f)
                    )
                }
            }

            desktop.addView(row)
        }
    }

    private fun appIcon(
        app: android.content.pm.ResolveInfo,
        size: Int
    ): View {
        val icon = ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        icon.setOnClickListener {
            launchApp(app)
        }

        return icon
    }

    private fun appTile(
        app: android.content.pm.ResolveInfo
    ): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(4), dp(3), dp(4))
            setOnClickListener {
                launchApp(app)
            }
        }

        val icon = ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        tile.addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)))

        val name = label(
            app.loadLabel(packageManager).toString(),
            10f,
            white
        )

        name.gravity = Gravity.CENTER
        name.maxLines = 1
        name.ellipsize =
            android.text.TextUtils.TruncateAt.END

        tile.addView(
            name,
            LinearLayout.LayoutParams(-1, dp(25))
        )

        return tile
    }

    private fun showDrawer() {
        drawerOpen = true

        val drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(12))
            setBackgroundColor(black)
        }

        setContentView(drawer)

        // Заголовок меню
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(
            label("APPLICATIONS", 22f, white, true)
        )

        header.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        header.addView(
            label("●", 12f, red, true)
        )

        drawer.addView(header)
        drawer.addView(spacer(22))

        // Поиск
        val search = EditText(this).apply {
            hint = "Search apps..."
            setHintTextColor(gray)
            setTextColor(white)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(16), 0, dp(16), 0)
            background = background(panel, 16)
        }

        drawer.addView(
            search,
            LinearLayout.LayoutParams(-1, dp(50))
        )

        drawer.addView(spacer(16))

        // Сетка приложений
        val scroll = ScrollView(this)

        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        scroll.addView(grid)

        drawer.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        fun renderGrid(query: String) {
            grid.removeAllViews()

            val filtered = apps.filter {
                it.loadLabel(packageManager)
                    .toString()
                    .contains(query, ignoreCase = true)
            }

            filtered.chunked(4).forEach { group ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }

                repeat(4) { index ->
                    if (index < group.size) {
                        row.addView(
                            appTile(group[index]),
                            LinearLayout.LayoutParams(0, dp(108), 1f)
                        )
                    } else {
                        row.addView(
                            View(this),
                            LinearLayout.LayoutParams(0, dp(108), 1f)
                        )
                    }
                }

                grid.addView(row)
            }

            if (filtered.isEmpty()) {
                grid.addView(
                    label("No applications found", 13f, gray)
                )
            }
        }

        renderGrid("")

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                renderGrid(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        search.requestFocus()
    }

    private fun launchApp(
        app: android.content.pm.ResolveInfo
    ) {
        val intent = packageManager.getLaunchIntentForPackage(
            app.activityInfo.packageName
        )

        if (intent != null) {
            startActivity(intent)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY

                if (!drawerOpen &&
                    downY - event.y > dp(100) &&
                    kotlin.math.abs(dx) < dp(100)
                ) {
                    showDrawer()
                    return true
                }
            }
        }

        return super.dispatchTouchEvent(event)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (drawerOpen) {
            showHome()
        } else {
            super.onBackPressed()
        }
    }
}
