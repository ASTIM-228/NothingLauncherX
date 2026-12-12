
package com.nothinglauncherx

import android.content.pm.PackageManager
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val black = Color.rgb(8, 8, 8)
    private val white = Color.WHITE
    private val gray = Color.rgb(145, 145, 145)
    private val red = Color.rgb(230, 45, 45)
    private val panel = Color.rgb(27, 27, 27)

    private val prefs by lazy {
        getSharedPreferences("nothing_launcher", Context.MODE_PRIVATE)
    }

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var root: LinearLayout
    private lateinit var desktop: LinearLayout
    private lateinit var clockText: TextView
    private lateinit var dateText: TextView

    private var drawerOpen = false
    private var downX = 0f
    private var downY = 0f

    private var apps = mutableListOf<ResolveInfo>()
    private var desktopPackages = mutableListOf<String>()
    private var dockPackages = mutableListOf<String>()

    private val clockUpdater = object : Runnable {
        override fun run() {
            if (::clockText.isInitialized) {
                clockText.text = SimpleDateFormat(
                    "HH:mm",
                    Locale.getDefault()
                ).format(Date())
            }

            if (::dateText.isInitialized) {
                dateText.text = SimpleDateFormat(
                    "EEEE, d MMMM",
                    Locale.getDefault()
                ).format(Date()).uppercase()
            }

            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = black
        window.navigationBarColor = black
        window.decorView.systemUiVisibility = 0

        loadApps()
        loadSavedLayout()
        showHome()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(clockUpdater)
        clockUpdater.run()
        loadApps()
        if (!drawerOpen && ::desktop.isInitialized) {
            renderDesktop()
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(clockUpdater)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun makeText(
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
            layoutParams = LinearLayout.LayoutParams(1, dp(height))
        }
    }

    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)

        apps = packageManager.queryIntentActivities(
            intent,
            PackageManager.MATCH_ALL
        )
            .filter { it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy {
                it.loadLabel(packageManager).toString().lowercase()
            }
            .toMutableList()
    }

    private fun loadSavedLayout() {
        val savedDesktop = prefs.getString("desktop_apps", null)
        val savedDock = prefs.getString("dock_apps", null)

        desktopPackages = if (savedDesktop == null) {
            apps.take(12).map {
                it.activityInfo.packageName
            }.toMutableList()
        } else {
            savedDesktop.split("\n")
                .filter { packageName ->
                    apps.any { it.activityInfo.packageName == packageName }
                }
                .toMutableList()
        }

        dockPackages = if (savedDock == null) {
            desktopPackages.take(4).toMutableList()
        } else {
            savedDock.split("\n")
                .filter { packageName ->
                    apps.any { it.activityInfo.packageName == packageName }
                }
                .toMutableList()
        }

        saveLayout()
    }

    private fun saveLayout() {
        prefs.edit()
            .putString("desktop_apps", desktopPackages.joinToString("\n"))
            .putString("dock_apps", dockPackages.joinToString("\n"))
            .apply()
    }

    private fun findApp(packageName: String): ResolveInfo? {
        return apps.firstOrNull {
            it.activityInfo.packageName == packageName
        }
    }

    private fun showHome() {
        drawerOpen = false

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(12))
            setBackgroundColor(black)
        }

        setContentView(root)

        // Верхняя панель
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(makeText("NOTHING", 14f, white, true))
        header.addView(makeText("  ●", 12f, red, true))

        header.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        header.addView(makeText("LAUNCHER X", 10f, gray, true))
        root.addView(header)

        root.addView(spacer(34))

        // Часы
        clockText = makeText(
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
            68f,
            white,
            true
        )
        clockText.letterSpacing = -0.06f
        root.addView(clockText)

        dateText = makeText(
            SimpleDateFormat(
                "EEEE, d MMMM",
                Locale.getDefault()
            ).format(Date()).uppercase(),
            11f,
            gray,
            true
        )
        root.addView(dateText)

        root.addView(spacer(30))

        // Заголовок рабочего стола
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleRow.addView(makeText("FAVOURITES", 11f, white, true))

        titleRow.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        val editButton = makeText("EDIT  +", 10f, red, true)
        editButton.setOnClickListener {
            showSelectionDialog(false)
        }
        titleRow.addView(editButton)
        root.addView(titleRow)

        root.addView(spacer(12))

        // Рабочий стол
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        desktop = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "desktop-container"
        }

        desktop.setOnDragListener(desktopDragListener)
        scroll.addView(desktop)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        renderDesktop()

        // Кнопка меню приложений
        val drawerButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 18)
            setPadding(dp(12), dp(15), dp(12), dp(15))
            setOnClickListener { showDrawer() }
        }

        drawerButton.addView(makeText("ALL APPS", 12f, white, true))
        drawerButton.addView(makeText("   ↑", 17f, red, true))

        root.addView(
            drawerButton,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(10)
            }
        )

        root.addView(spacer(10))

        // Dock
        val dockHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        dockHeader.addView(makeText("DOCK", 10f, gray, true))
        dockHeader.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        val editDock = makeText("EDIT  +", 10f, red, true)
        editDock.setOnClickListener {
            showSelectionDialog(true)
        }
        dockHeader.addView(editDock)
        root.addView(dockHeader)

        root.addView(spacer(6))

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 22)
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }

        dock.tag = "launcher_dock"
        root.addView(dock)
        renderDock(dock)
    }

    private fun renderDesktop() {
        desktop.removeAllViews()

        val selected = desktopPackages.mapNotNull { findApp(it) }

        selected.chunked(4).forEach { group ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            repeat(4) { index ->
                if (index < group.size) {
                    row.addView(
                        appTile(group[index], true),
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

        if (selected.isEmpty()) {
            val empty = makeText(
                "Нажми EDIT +, чтобы добавить приложения",
                12f,
                gray
            )
            desktop.addView(empty)
        }
    }

    private fun renderDock(dock: LinearLayout) {
        dock.removeAllViews()

        val selected = dockPackages.mapNotNull { findApp(it) }

        if (selected.isEmpty()) {
            val empty = makeText("Добавь приложения через EDIT +", 11f, gray)
            dock.addView(empty)
            return
        }

        selected.forEach { app ->
            dock.addView(
                appIcon(app, 42),
                LinearLayout.LayoutParams(0, dp(46), 1f)
            )
        }
    }

    private fun appIcon(app: ResolveInfo, size: Int): View {
        val icon = ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = app.loadLabel(packageManager).toString()
            setOnClickListener { launchApp(app) }
        }

        return icon
    }

    private fun appTile(app: ResolveInfo, draggable: Boolean): View {
        val packageName = app.activityInfo.packageName

        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(4), dp(3), dp(4))
            tag = packageName
            setOnClickListener { launchApp(app) }
        }

        val icon = ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        tile.addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)))

        val name = makeText(
            app.loadLabel(packageManager).toString(),
            10f,
            white
        )
        name.gravity = Gravity.CENTER
        name.maxLines = 1
        name.ellipsize = android.text.TextUtils.TruncateAt.END

        tile.addView(name, LinearLayout.LayoutParams(-1, dp(25)))

        if (draggable) {
            tile.setOnLongClickListener {
                val clip = ClipData.newPlainText("app", packageName)
                val shadow = View.DragShadowBuilder(tile)
                tile.startDragAndDrop(clip, shadow, packageName, 0)
                true
            }

            tile.setOnDragListener(desktopDragListener)
        }

        return tile
    }

    private val desktopDragListener = View.OnDragListener { view, event ->
        when (event.action) {
            android.view.DragEvent.ACTION_DRAG_STARTED -> true

            android.view.DragEvent.ACTION_DRAG_ENTERED -> {
                view.alpha = 0.65f
                true
            }

            android.view.DragEvent.ACTION_DRAG_EXITED -> {
                view.alpha = 1f
                true
            }

            android.view.DragEvent.ACTION_DROP -> {
                view.alpha = 1f

                val draggedPackage = event.localState as? String
                val targetPackage = view.tag as? String

                if (draggedPackage != null &&
                    draggedPackage != targetPackage &&
                    desktopPackages.contains(draggedPackage)
                ) {
                    desktopPackages.remove(draggedPackage)

                    val targetIndex = if (targetPackage != null) {
                        desktopPackages.indexOf(targetPackage)
                    } else {
                        -1
                    }

                    if (targetIndex >= 0) {
                        desktopPackages.add(targetIndex, draggedPackage)
                    } else {
                        desktopPackages.add(draggedPackage)
                    }

                    saveLayout()
                    renderDesktop()
                }

                true
            }

            android.view.DragEvent.ACTION_DRAG_ENDED -> {
                view.alpha = 1f
                true
            }

            else -> true
        }
    }

    private fun showSelectionDialog(isDock: Boolean) {
        val candidates = if (isDock) {
            desktopPackages.mapNotNull { findApp(it) }
        } else {
            apps.toList()
        }

        val current = if (isDock) dockPackages else desktopPackages

        val names = candidates.map {
            it.loadLabel(packageManager).toString()
        }.toTypedArray()

        val checked = BooleanArray(candidates.size) { index ->
            current.contains(candidates[index].activityInfo.packageName)
        }

        val chosen = current.toMutableList()

        val title = if (isDock) "Выбор приложений Dock" else "Рабочий стол"

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(title)
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                val packageName =
                    candidates[which].activityInfo.packageName

                if (isChecked) {
                    if (!chosen.contains(packageName)) {
                        chosen.add(packageName)
                    }
                } else {
                    chosen.remove(packageName)
                }
            }
            .setPositiveButton("СОХРАНИТЬ") { _, _ ->
                if (isDock) {
                    if (chosen.size > 5) {
                        Toast.makeText(
                            this,
                            "В Dock можно добавить максимум 5 приложений",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        dockPackages = chosen
                        saveLayout()
                        showHome()
                    }
                } else {
                    desktopPackages = chosen
                    dockPackages = dockPackages.filter {
                        desktopPackages.contains(it)
                    }.toMutableList()

                    saveLayout()
                    showHome()
                }
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    private fun showDrawer() {
        drawerOpen = true

        val drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(12))
            setBackgroundColor(black)
        }

        setContentView(drawer)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(makeText("APPLICATIONS", 22f, white, true))

        header.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        val close = makeText("✕", 20f, red, true)
        close.setOnClickListener { showHome() }
        header.addView(close)
        drawer.addView(header)

        drawer.addView(spacer(20))

        val search = EditText(this).apply {
            hint = "Search apps..."
            setHintTextColor(gray)
            setTextColor(white)
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(16), 0, dp(16), 0)
            background = rounded(panel, 16)
        }

        drawer.addView(
            search,
            LinearLayout.LayoutParams(-1, dp(50))
        )

        drawer.addView(spacer(14))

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
                            appTile(group[index], false),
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
                grid.addView(makeText("No apps found", 13f, gray))
            }
        }

        renderGrid("")

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                renderGrid(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun launchApp(app: ResolveInfo) {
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
                    downY - event.y > dp(110) &&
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
