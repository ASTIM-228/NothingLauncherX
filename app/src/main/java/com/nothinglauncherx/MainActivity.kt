
package com.nothinglauncherx

import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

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
    private lateinit var pageIndicator: LinearLayout

    private var drawerOpen = false
    private var downX = 0f
    private var downY = 0f
    private var gestureHandled = false

    private var apps = mutableListOf<ResolveInfo>()
    private var desktopItems = mutableListOf<String>()
    private var dockPackages = mutableListOf<String>()

    // Каждая страница хранит собственные приложения, папки и виджеты.
    private val homePages = mutableListOf<MutableList<String>>()
    private var currentPage = 0
    private val maxHomePages = 8

    private val folders = linkedMapOf<String, MutableList<String>>()
    private val folderNames = mutableMapOf<String, String>()

    private var gridColumns = 4
    private var iconSize = 46

    // ANDROID APP WIDGETS
    private val appWidgetManager by lazy { AppWidgetManager.getInstance(this) }
    private val appWidgetHost by lazy { AppWidgetHost(this, 1024) }
    private val widgetIds = mutableListOf<Int>()
    private val widgetViews = mutableMapOf<Int, AppWidgetHostView>()
    private var pendingWidgetId = -1

    private val REQUEST_BIND_WIDGET = 5001
    private val REQUEST_CONFIGURE_WIDGET = 5002
    private val REQUEST_WALLPAPER = 5003

    private var widgetHostListening = false

    // WALLPAPER
    private var selectedWallpaperUri: Uri? = null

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

    override fun onStart() {
        super.onStart()

        try {
            appWidgetHost.startListening()
            widgetHostListening = true
        } catch (_: Exception) {
            widgetHostListening = false
        }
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

    override fun onStop() {
        super.onStop()

        try {
            if (widgetHostListening) {
                appWidgetHost.stopListening()
            }
        } catch (_: Exception) {
        }

        widgetHostListening = false
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockUpdater)
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER_VERTICAL

        if (bold) {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
    }

    private fun spacer(height: Int): View =
        View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(height))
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

    private fun findApp(packageName: String): ResolveInfo? =
        apps.firstOrNull {
            it.activityInfo.packageName == packageName
        }

    private fun defaultDesktopItems(): MutableList<String> =
        apps.take(12)
            .map { "app|${it.activityInfo.packageName}" }
            .toMutableList()

    private fun sanitizePage(input: List<String>): MutableList<String> {
        val result = mutableListOf<String>()

        input.forEach { item ->
            when {
                item.startsWith("app|") -> {
                    val pkg = item.removePrefix("app|")

                    if (findApp(pkg) != null && item !in result) {
                        result.add(item)
                    }
                }

                item.startsWith("folder|") -> {
                    val id = item.removePrefix("folder|")

                    if (folders.containsKey(id) && item !in result) {
                        result.add(item)
                    }
                }

                item.startsWith("widget|") -> {
                    val id = item.removePrefix("widget|").toIntOrNull()

                    if (id != null && widgetIds.contains(id) && item !in result) {
                        result.add(item)
                    }
                }
            }
        }

        return result
    }

    private fun loadSavedLayout() {
        gridColumns = prefs.getInt("grid_columns", 4).coerceIn(4, 5)
        iconSize = prefs.getInt("icon_size", 46).coerceIn(40, 56)

        folders.clear()
        folderNames.clear()
        widgetIds.clear()
        homePages.clear()
        widgetViews.clear()

        prefs.getString("widget_ids", "")
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.forEach { value ->
                val id = value.toIntOrNull() ?: return@forEach

                if (appWidgetManager.getAppWidgetInfo(id) != null) {
                    widgetIds.add(id)
                }
            }

        prefs.getString("folders_data", null)?.let { savedFolders ->
            try {
                val json = JSONObject(savedFolders)
                val keys = json.keys()

                while (keys.hasNext()) {
                    val id = keys.next()
                    val data = json.getJSONObject(id)
                    val array = data.getJSONArray("apps")
                    val contents = mutableListOf<String>()

                    for (i in 0 until array.length()) {
                        val pkg = array.optString(i)

                        if (findApp(pkg) != null && pkg !in contents) {
                            contents.add(pkg)
                        }
                    }

                    if (contents.isNotEmpty()) {
                        folders[id] = contents
                        folderNames[id] = data.optString("name", "Папка")
                    }
                }
            } catch (_: Exception) {
                folders.clear()
                folderNames.clear()
            }
        }

        val legacyItems = prefs.getString("desktop_items", null)

        val oldDesktop = if (legacyItems != null) {
            try {
                val array = JSONArray(legacyItems)
                val list = mutableListOf<String>()

                for (i in 0 until array.length()) {
                    list.add(array.optString(i))
                }

                sanitizePage(list)
            } catch (_: Exception) {
                defaultDesktopItems()
            }
        } else {
            val old = prefs.getString("desktop_apps", null)

            if (old == null) {
                defaultDesktopItems()
            } else {
                old.split("\n")
                    .filter { findApp(it) != null }
                    .map { "app|$it" }
                    .toMutableList()
            }
        }

        // Загружаем страницы рабочего стола.
        val savedPages = prefs.getString("home_pages", null)

        if (!savedPages.isNullOrBlank()) {
            try {
                val array = JSONArray(savedPages)

                for (i in 0 until array.length()) {
                    val pageArray = array.optJSONArray(i) ?: continue
                    val raw = mutableListOf<String>()

                    for (j in 0 until pageArray.length()) {
                        raw.add(pageArray.optString(j))
                    }

                    homePages.add(sanitizePage(raw))
                }
            } catch (_: Exception) {
                homePages.clear()
            }
        }

        if (homePages.isEmpty()) {
            homePages.add(oldDesktop)
        }

        while (homePages.size > maxHomePages) {
            homePages.removeAt(homePages.lastIndex)
        }

        if (homePages.isEmpty()) {
            homePages.add(mutableListOf())
        }

        currentPage = prefs.getInt("current_page", 0)
            .coerceIn(0, homePages.lastIndex)

        desktopItems = homePages[currentPage].toMutableList()

        val savedDock = prefs.getString("dock_apps", null)

        dockPackages = if (savedDock == null) {
            desktopPackages().take(4).toMutableList()
        } else {
            savedDock.split("\n")
                .filter { findApp(it) != null }
                .distinct()
                .toMutableList()
        }

        saveLayout()
    }

    private fun desktopPackages(): List<String> {
        val result = mutableListOf<String>()

        desktopItems.forEach { item ->
            when {
                item.startsWith("app|") -> {
                    result.add(item.removePrefix("app|"))
                }

                item.startsWith("folder|") -> {
                    folders[item.removePrefix("folder|")]
                        ?.let { result.addAll(it) }
                }
            }
        }

        return result.distinct()
    }

    private fun saveLayout() {
        if (homePages.isEmpty()) {
            homePages.add(desktopItems.toMutableList())
        }

        while (homePages.size <= currentPage) {
            homePages.add(mutableListOf())
        }

        homePages[currentPage] = desktopItems.toMutableList()

        val pagesJson = JSONArray()

        homePages.forEach { page ->
            val pageArray = JSONArray()

            page.forEach {
                pageArray.put(it)
            }

            pagesJson.put(pageArray)
        }

        val items = JSONArray()

        desktopItems.forEach {
            items.put(it)
        }

        val folderData = JSONObject()

        folders.forEach { (id, packages) ->
            val array = JSONArray()

            packages.forEach {
                array.put(it)
            }

            folderData.put(
                id,
                JSONObject().apply {
                    put("name", folderNames[id] ?: "Папка")
                    put("apps", array)
                }
            )
        }

        prefs.edit()
            .putString("desktop_items", items.toString())
            .putString("home_pages", pagesJson.toString())
            .putInt("current_page", currentPage)
            .putString("folders_data", folderData.toString())
            .putString("desktop_apps", desktopPackages().joinToString("\n"))
            .putString("dock_apps", dockPackages.joinToString("\n"))
            .putString("widget_ids", widgetIds.joinToString(","))
            .putInt("grid_columns", gridColumns)
            .putInt("icon_size", iconSize)
            .apply()
    }

    // HOME UI
    private fun showHome() {
        drawerOpen = false

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(28), dp(22), dp(12))
            setBackgroundColor(black)
        }

        setContentView(root)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        header.addView(makeText("NOTHING", 14f, white, true))
        header.addView(makeText("  ●", 12f, red, true))
        header.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        header.addView(makeText("LAUNCHER X", 10f, gray, true))

        root.addView(header)
        root.addView(spacer(34))

        clockText = makeText(
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()),
            68f,
            white,
            true
        ).apply {
            letterSpacing = -0.06f
        }

        root.addView(clockText)

        dateText = makeText(
            SimpleDateFormat("EEEE, d MMMM", Locale.getDefault())
                .format(Date()).uppercase(),
            11f,
            gray,
            true
        )

        root.addView(dateText)
        root.addView(spacer(30))

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleRow.addView(makeText("FAVOURITES", 11f, white, true))
        titleRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val wallpaperButton = makeText("WALLPAPER", 10f, red, true)
        wallpaperButton.setPadding(dp(8), 0, dp(8), 0)
        wallpaperButton.setOnClickListener {
            chooseWallpaper()
        }
        titleRow.addView(wallpaperButton)

        val settingsButton = makeText("SETTINGS", 10f, gray, true)
        settingsButton.setPadding(dp(8), 0, dp(8), 0)
        settingsButton.setOnClickListener {
            showSettingsDialog()
        }
        titleRow.addView(settingsButton)

        val widgetsButton = makeText("  WIDGETS +", 10f, red, true)
        widgetsButton.setOnClickListener {
            showWidgetPicker()
        }
        titleRow.addView(widgetsButton)

        val editButton = makeText("  EDIT +", 10f, red, true)
        editButton.setOnClickListener {
            showSelectionDialog(false)
        }
        titleRow.addView(editButton)

        root.addView(titleRow)
        root.addView(spacer(12))

        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = false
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

        pageIndicator = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        root.addView(
            pageIndicator,
            LinearLayout.LayoutParams(-1, dp(38)).apply {
                topMargin = dp(4)
            }
        )

        renderDesktop()
        refreshPageIndicator()

        val drawerButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 18)
            setPadding(dp(12), dp(15), dp(12), dp(15))
            setOnClickListener {
                showDrawer()
            }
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

        val dockHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        dockHeader.addView(makeText("DOCK", 10f, gray, true))
        dockHeader.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        val editDock = makeText("EDIT +", 10f, red, true)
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
            tag = "launcher_dock"
        }

        root.addView(dock)
        renderDock(dock)
    }

    private fun refreshPageIndicator() {
        if (!::pageIndicator.isInitialized) return

        pageIndicator.removeAllViews()

        val remove = makeText(
            "−",
            22f,
            if (homePages.size > 1) red else gray,
            true
        ).apply {
            gravity = Gravity.CENTER
            setOnClickListener {
                removeHomePage()
            }
        }

        pageIndicator.addView(
            remove,
            LinearLayout.LayoutParams(dp(40), dp(36))
        )

        val dots = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        homePages.indices.forEach { index ->
            val dot = makeText(
                if (index == currentPage) "●" else "○",
                13f,
                if (index == currentPage) white else gray,
                true
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(7), 0, dp(7), 0)
                setOnClickListener {
                    switchHomePage(index)
                }
            }

            dots.addView(dot)
        }

        pageIndicator.addView(
            dots,
            LinearLayout.LayoutParams(0, dp(36), 1f)
        )

        val add = makeText(
            "+",
            22f,
            if (homePages.size < maxHomePages) red else gray,
            true
        ).apply {
            gravity = Gravity.CENTER
            setOnClickListener {
                addHomePage()
            }
        }

        pageIndicator.addView(
            add,
            LinearLayout.LayoutParams(dp(40), dp(36))
        )
    }

    private fun switchHomePage(index: Int) {
        if (index !in homePages.indices || index == currentPage) return

        homePages[currentPage] = desktopItems.toMutableList()
        currentPage = index
        desktopItems = homePages[currentPage].toMutableList()

        saveLayout()
        renderDesktop()
        refreshPageIndicator()
    }

    private fun addHomePage() {
        if (homePages.size >= maxHomePages) {
            Toast.makeText(
                this,
                "Максимум $maxHomePages рабочих столов",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        homePages[currentPage] = desktopItems.toMutableList()
        homePages.add(mutableListOf())

        currentPage = homePages.lastIndex
        desktopItems = mutableListOf()

        saveLayout()
        renderDesktop()
        refreshPageIndicator()
    }

    private fun removeHomePage() {
        if (homePages.size <= 1) {
            Toast.makeText(
                this,
                "Нельзя удалить последний рабочий стол",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("УДАЛИТЬ РАБОЧИЙ СТОЛ?")
            .setMessage(
                "Приложения, папки и виджеты на этой странице будут удалены с неё."
            )
            .setPositiveButton("УДАЛИТЬ") { _, _ ->

                homePages[currentPage]
                    .filter { it.startsWith("widget|") }
                    .forEach { item ->
                        val id = item.removePrefix("widget|").toIntOrNull()
                            ?: return@forEach

                        widgetIds.remove(id)
                        widgetViews.remove(id)

                        try {
                            appWidgetHost.deleteAppWidgetId(id)
                        } catch (_: Exception) {
                        }
                    }

                val removedFolderIds = homePages[currentPage]
                    .filter { it.startsWith("folder|") }
                    .map { it.removePrefix("folder|") }

                homePages.removeAt(currentPage)

                removedFolderIds.forEach { id ->
                    if (homePages.none { page ->
                            page.contains("folder|$id")
                        }
                    ) {
                        folders.remove(id)
                        folderNames.remove(id)
                    }
                }

                currentPage = currentPage.coerceAtMost(homePages.lastIndex)
                desktopItems = homePages[currentPage].toMutableList()

                saveLayout()
                renderDesktop()
                refreshPageIndicator()
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    // DESKTOP AND WIDGET RENDERING
    private fun renderDesktop() {
        if (!::desktop.isInitialized) return

        desktop.removeAllViews()

        val appGroup = mutableListOf<String>()

        fun flushApps() {
            if (appGroup.isEmpty()) return

            appGroup.chunked(gridColumns).forEach { group ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }

                repeat(gridColumns) { index ->
                    val params = LinearLayout.LayoutParams(0, dp(112), 1f)

                    if (index < group.size) {
                        row.addView(createDesktopItem(group[index]), params)
                    } else {
                        row.addView(View(this), params)
                    }
                }

                desktop.addView(row)
            }

            appGroup.clear()
        }

        desktopItems.toList().forEach { item ->
            if (item.startsWith("widget|")) {
                flushApps()

                val id = item.removePrefix("widget|").toIntOrNull()

                if (id == null || id !in widgetIds) {
                    desktopItems.remove(item)
                    return@forEach
                }

                val info = appWidgetManager.getAppWidgetInfo(id)

                if (info == null) {
                    desktopItems.remove(item)
                    widgetIds.remove(id)
                    widgetViews.remove(id)
                    return@forEach
                }

                try {
                    val hostView = widgetViews[id]
                        ?: appWidgetHost.createView(this, id, info)
                            .also {
                                widgetViews[id] = it
                            }

                    hostView.setAppWidget(id, info)

                    (hostView.parent as? ViewGroup)?.removeView(hostView)

                    hostView.visibility = View.VISIBLE
                    hostView.alpha = 1f
                    hostView.setPadding(0, 0, 0, 0)
                    hostView.setBackgroundColor(Color.TRANSPARENT)

                    hostView.setOnLongClickListener {
                        AlertDialog.Builder(
                            this,
                            AlertDialog.THEME_DEVICE_DEFAULT_DARK
                        )
                            .setTitle("ВИДЖЕТ")
                            .setMessage("Удалить этот виджет с рабочего стола?")
                            .setPositiveButton("УДАЛИТЬ") { _, _ ->
                                desktopItems.remove("widget|$id")
                                widgetIds.remove(id)
                                widgetViews.remove(id)

                                try {
                                    appWidgetHost.deleteAppWidgetId(id)
                                } catch (_: Exception) {
                                }

                                saveLayout()
                                renderDesktop()
                            }
                            .setNegativeButton("ОТМЕНА", null)
                            .show()

                        true
                    }

                    // Исправление слишком маленькой высоты некоторых виджетов.
                    val minHeight = info.minHeight.coerceAtLeast(150)
                    val minWidth = info.minWidth.coerceAtLeast(180)

                    val hostParams = LinearLayout.LayoutParams(
                        -1,
                        dp(minHeight)
                    ).apply {
                        bottomMargin = dp(12)
                    }

                    desktop.addView(hostView, hostParams)

                    hostView.post {
                        if (hostView.parent == null) return@post

                        val density = resources.displayMetrics.density

                        val widthDp = (hostView.width / density)
                            .toInt()
                            .coerceAtLeast(minWidth)

                        val heightDp = (hostView.height / density)
                            .toInt()
                            .coerceAtLeast(minHeight)

                        val options = Bundle().apply {
                            putInt(
                                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                                widthDp
                            )
                            putInt(
                                AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
                                widthDp
                            )
                            putInt(
                                AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                                heightDp
                            )
                            putInt(
                                AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
                                heightDp
                            )
                        }

                        try {
                            appWidgetManager.updateAppWidgetOptions(id, options)

                            hostView.updateAppWidgetSize(
                                options,
                                widthDp,
                                heightDp,
                                widthDp,
                                heightDp
                            )

                            hostView.requestLayout()
                            hostView.invalidate()
                        } catch (_: Exception) {
                        }
                    }

                } catch (_: Exception) {
                    desktopItems.remove(item)
                    widgetIds.remove(id)
                    widgetViews.remove(id)
                }

            } else {
                appGroup.add(item)
            }
        }

        flushApps()

        if (desktopItems.isEmpty()) {
            desktop.addView(
                makeText("Нажми EDIT + или WIDGETS +", 12f, gray)
            )
        }

        saveLayout()
    }

    private fun createDesktopItem(item: String): View =
        when {
            item.startsWith("app|") -> {
                val app = findApp(item.removePrefix("app|"))

                if (app != null) {
                    appTile(app, true)
                } else {
                    View(this)
                }
            }

            item.startsWith("folder|") -> {
                folderTile(item.removePrefix("folder|"))
            }

            else -> View(this)
        }

    private fun renderDock(dock: LinearLayout) {
        dock.removeAllViews()

        val selected = dockPackages.mapNotNull {
            findApp(it)
        }

        if (selected.isEmpty()) {
            dock.addView(
                makeText("Добавь приложения через EDIT +", 11f, gray)
            )
            return
        }

        selected.forEach { app ->
            dock.addView(
                appIcon(app, 42),
                LinearLayout.LayoutParams(0, dp(46), 1f)
            )
        }
    }

    private fun appIcon(app: ResolveInfo, size: Int): View =
        ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = app.loadLabel(packageManager).toString()
            setOnClickListener {
                launchApp(app)
            }
        }

    private fun appTile(app: ResolveInfo, draggable: Boolean): View {
        val packageName = app.activityInfo.packageName

        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(4), dp(3), dp(4))
            tag = "app|$packageName"

            setOnClickListener {
                launchApp(app)
            }
        }

        val icon = ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        tile.addView(
            icon,
            LinearLayout.LayoutParams(dp(iconSize), dp(iconSize))
        )

        val name = makeText(
            app.loadLabel(packageManager).toString(),
            10f,
            white
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        tile.addView(
            name,
            LinearLayout.LayoutParams(-1, dp(25))
        )

        if (draggable) {
            tile.setOnLongClickListener {
                val clip = ClipData.newPlainText("app", packageName)

                tile.startDragAndDrop(
                    clip,
                    View.DragShadowBuilder(tile),
                    packageName,
                    0
                )

                true
            }

            tile.setOnDragListener(desktopDragListener)
        }

        return tile
    }

    private fun folderTile(id: String): View {
        val contents = folders[id] ?: mutableListOf()

        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(4), dp(3), dp(4))
            tag = "folder|$id"

            setOnClickListener {
                showFolder(id)
            }

            setOnDragListener(desktopDragListener)
        }

        val preview = GridLayout(this).apply {
            columnCount = 2
            rowCount = 2
            background = rounded(panel, 12)
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }

        contents.take(4).forEach { pkg ->
            val app = findApp(pkg) ?: return@forEach

            val image = ImageView(this).apply {
                setImageDrawable(app.loadIcon(packageManager))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }

            preview.addView(
                image,
                GridLayout.LayoutParams().apply {
                    width = dp(23)
                    height = dp(23)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
            )
        }

        tile.addView(
            preview,
            LinearLayout.LayoutParams(dp(64), dp(64))
        )

        val name = makeText(
            folderNames[id] ?: "Папка",
            10f,
            white
        ).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

        tile.addView(
            name,
            LinearLayout.LayoutParams(-1, dp(25))
        )

        return tile
    }

    private fun handleDrop(targetTag: String?, draggedPackage: String) {
        if (findApp(draggedPackage) == null) return

        val target = targetTag ?: ""

        if (target.startsWith("app|")) {
            val targetPackage = target.removePrefix("app|")

            if (targetPackage == draggedPackage) return

            if (
                "app|$targetPackage" !in desktopItems ||
                "app|$draggedPackage" !in desktopItems
            ) {
                return
            }

            val targetIndex = desktopItems.indexOf("app|$targetPackage")
            val id = UUID.randomUUID().toString()

            desktopItems.remove("app|$draggedPackage")
            desktopItems.remove("app|$targetPackage")

            folders[id] = mutableListOf(targetPackage, draggedPackage)
            folderNames[id] = "Папка"

            desktopItems.add(
                targetIndex.coerceAtMost(desktopItems.size),
                "folder|$id"
            )

            Toast.makeText(
                this,
                "Папка создана",
                Toast.LENGTH_SHORT
            ).show()

        } else if (target.startsWith("folder|")) {
            val id = target.removePrefix("folder|")
            val contents = folders[id] ?: return

            if (
                draggedPackage in contents ||
                "app|$draggedPackage" !in desktopItems
            ) {
                return
            }

            contents.add(draggedPackage)
            desktopItems.remove("app|$draggedPackage")

            Toast.makeText(
                this,
                "Приложение добавлено в папку",
                Toast.LENGTH_SHORT
            ).show()

        } else {
            val item = "app|$draggedPackage"

            if (desktopItems.remove(item)) {
                desktopItems.add(item)
            }
        }

        saveLayout()
        renderDesktop()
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

                (event.localState as? String)?.let {
                    handleDrop(view.tag as? String, it)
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

    // WIDGET PICKER / BINDING
    private fun showWidgetPicker() {
        val providers = appWidgetManager.installedProviders

        if (providers.isEmpty()) {
            Toast.makeText(
                this,
                "На устройстве нет доступных виджетов",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val names = providers.map {
            "${it.loadLabel(packageManager)} — ${it.provider.packageName}"
        }.toTypedArray()

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("ВЫБЕРИ ВИДЖЕТ")
            .setItems(names) { _, which ->
                requestWidget(providers[which])
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    private fun requestWidget(info: AppWidgetProviderInfo) {
        val id = appWidgetHost.allocateAppWidgetId()
        pendingWidgetId = id

        val bound = try {
            appWidgetManager.bindAppWidgetIdIfAllowed(
                id,
                info.provider
            )
        } catch (_: Exception) {
            false
        }

        if (bound) {
            configureWidget(id)
        } else {
            val intent = Intent(
                AppWidgetManager.ACTION_APPWIDGET_BIND
            ).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,
                    info.provider
                )
            }

            try {
                startActivityForResult(intent, REQUEST_BIND_WIDGET)
            } catch (_: Exception) {
                discardPendingWidget()

                Toast.makeText(
                    this,
                    "Не удалось запросить разрешение на виджет",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun configureWidget(id: Int) {
        val info = appWidgetManager.getAppWidgetInfo(id)

        if (info == null) {
            discardPendingWidget()
            return
        }

        val configure = info.configure

        if (configure != null) {
            val intent = Intent(
                AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
            ).apply {
                component = configure
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            }

            try {
                startActivityForResult(
                    intent,
                    REQUEST_CONFIGURE_WIDGET
                )
            } catch (_: Exception) {
                finishWidgetSetup(id)
            }
        } else {
            finishWidgetSetup(id)
        }
    }

    private fun finishWidgetSetup(id: Int) {
        if (appWidgetManager.getAppWidgetInfo(id) == null) {
            discardPendingWidget()
            return
        }

        if (id !in widgetIds) {
            widgetIds.add(id)
        }

        if ("widget|$id" !in desktopItems) {
            desktopItems.add("widget|$id")
        }

        pendingWidgetId = -1

        saveLayout()
        showHome()

        Toast.makeText(
            this,
            "Виджет добавлен!",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun discardPendingWidget() {
        if (pendingWidgetId != -1) {
            try {
                appWidgetHost.deleteAppWidgetId(pendingWidgetId)
            } catch (_: Exception) {
            }
        }

        pendingWidgetId = -1
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        // Результат выбора обоев.
        if (requestCode == REQUEST_WALLPAPER) {
            if (resultCode == RESULT_OK && data?.data != null) {
                val uri = data.data!!

                try {
                    val permissionFlags =
                        data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION

                    if (permissionFlags != 0) {
                        contentResolver.takePersistableUriPermission(
                            uri,
                            permissionFlags
                        )
                    }
                } catch (_: Exception) {
                    // Некоторые файловые менеджеры не поддерживают
                    // постоянное разрешение на чтение.
                }

                showWallpaperPreview(uri)
            }

            return
        }

        // Результат привязки виджета.
        if (requestCode == REQUEST_BIND_WIDGET) {
            if (resultCode == RESULT_OK && pendingWidgetId != -1) {
                configureWidget(pendingWidgetId)
            } else {
                discardPendingWidget()
            }
        }

        // Результат настройки виджета.
        if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            val id = pendingWidgetId

            if (
                id != -1 &&
                appWidgetManager.getAppWidgetInfo(id) != null &&
                (
                    resultCode == RESULT_OK ||
                    appWidgetManager.getAppWidgetInfo(id) != null
                )
            ) {
                finishWidgetSetup(id)
            } else {
                discardPendingWidget()
            }
        }
    }

    // FOLDERS
    private fun showFolder(id: String) {
        val contents = folders[id] ?: return

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }

        val nameInput = EditText(this).apply {
            setText(folderNames[id] ?: "Папка")
            setTextColor(white)
            setHintTextColor(gray)
            setSingleLine(true)
            background = rounded(panel, 12)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        container.addView(
            nameInput,
            LinearLayout.LayoutParams(-1, dp(48))
        )

        container.addView(spacer(12))

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun refreshList() {
            list.removeAllViews()

            contents.toList().forEach { pkg ->
                val app = findApp(pkg) ?: return@forEach

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(5), 0, dp(5))
                }

                val image = ImageView(this).apply {
                    setImageDrawable(app.loadIcon(packageManager))
                }

                row.addView(
                    image,
                    LinearLayout.LayoutParams(dp(36), dp(36))
                )

                val label = makeText(
                    app.loadLabel(packageManager).toString(),
                    13f,
                    white
                )

                row.addView(
                    label,
                    LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                        leftMargin = dp(12)
                    }
                )

                val remove = makeText("−", 22f, red, true).apply {
                    gravity = Gravity.CENTER

                    setOnClickListener {
                        contents.remove(pkg)

                        if (contents.size < 2) {
                            val remaining = contents.firstOrNull()

                            desktopItems.remove("folder|$id")
                            folders.remove(id)
                            folderNames.remove(id)

                            if (remaining != null) {
                                desktopItems.add("app|$remaining")
                            }
                        }

                        saveLayout()
                        renderDesktop()
                        refreshList()
                    }
                }

                row.addView(
                    remove,
                    LinearLayout.LayoutParams(dp(36), dp(42))
                )

                row.setOnClickListener {
                    launchApp(app)
                }

                list.addView(row)
            }
        }

        refreshList()
        container.addView(list)

        val dialog = AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
            .setTitle("ПАПКА")
            .setView(container)
            .setPositiveButton("СОХРАНИТЬ", null)
            .setNeutralButton("ДОБАВИТЬ", null)
            .setNegativeButton("ЗАКРЫТЬ", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener {
                    val newName = nameInput.text.toString().trim()

                    folderNames[id] =
                        if (newName.isEmpty()) "Папка" else newName

                    saveLayout()
                    renderDesktop()
                    dialog.dismiss()
                }

            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                .setOnClickListener {
                    showAddToFolderDialog(id)
                    dialog.dismiss()
                }
        }

        dialog.show()
    }

    private fun showAddToFolderDialog(id: String) {
        val contents = folders[id] ?: return

        val candidates = apps.filter {
            it.activityInfo.packageName !in contents
        }

        val names = candidates.map {
            it.loadLabel(packageManager).toString()
        }.toTypedArray()

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("Добавить в папку")
            .setItems(names) { _, which ->
                val pkg = candidates[which].activityInfo.packageName

                if (desktopItems.remove("app|$pkg")) {
                    contents.add(pkg)
                    saveLayout()
                    renderDesktop()
                } else {
                    Toast.makeText(
                        this,
                        "Сначала добавь приложение на рабочий стол",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    // WALLPAPER PERSONALIZATION

    private fun chooseWallpaper() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"

            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }

        try {
            startActivityForResult(intent, REQUEST_WALLPAPER)
        } catch (_: Exception) {
            Toast.makeText(
                this,
                "Не удалось открыть галерею",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun showWallpaperPreview(uri: Uri) {
        selectedWallpaperUri = uri

        val preview = ImageView(this).apply {
            setImageURI(uri)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(panel, 16)
            contentDescription = "Предпросмотр обоев"
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))

            addView(
                preview,
                LinearLayout.LayoutParams(-1, dp(360))
            )
        }

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("ПРЕДПРОСМОТР ОБОЕВ")
            .setView(container)
            .setPositiveButton("ПРИМЕНИТЬ") { _, _ ->
                showWallpaperApplyOptions(uri)
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    private fun showWallpaperApplyOptions(uri: Uri) {
        val options = arrayOf(
            "Только главный экран",
            "Только экран блокировки",
            "Главный экран и экран блокировки"
        )

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("КУДА УСТАНОВИТЬ ОБОИ?")
            .setItems(options) { _, which ->

                val flags = when (which) {
                    0 -> WallpaperManager.FLAG_SYSTEM

                    1 -> WallpaperManager.FLAG_LOCK

                    else -> {
                        WallpaperManager.FLAG_SYSTEM or
                            WallpaperManager.FLAG_LOCK
                    }
                }

                applyWallpaper(uri, flags)
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    private fun applyWallpaper(uri: Uri, flags: Int) {
        try {
            val wallpaperManager = WallpaperManager.getInstance(this)

            val stream = contentResolver.openInputStream(uri)
                ?: throw Exception("Не удалось открыть изображение")

            stream.use {
                wallpaperManager.setStream(
                    it,
                    null,
                    true,
                    flags
                )
            }

            prefs.edit()
                .putString("last_wallpaper_uri", uri.toString())
                .apply()

            val message = when (flags) {
                WallpaperManager.FLAG_SYSTEM ->
                    "Обои главного экрана установлены!"

                WallpaperManager.FLAG_LOCK ->
                    "Обои экрана блокировки установлены!"

                else ->
                    "Обои обоих экранов установлены!"
            }

            Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Ошибка установки обоев: ${e.message ?: "неизвестная ошибка"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // SETTINGS
    private fun showSettingsDialog() {
        val options = arrayOf(
            "Сетка рабочего стола",
            "Размер иконок",
            "Обои"
        )

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("НАСТРОЙКИ")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showGridDialog()
                    1 -> showIconSizeDialog()
                    2 -> chooseWallpaper()
                }
            }
            .setNegativeButton("ЗАКРЫТЬ", null)
            .show()
    }

    private fun showGridDialog() {
        val options = arrayOf(
            "4 столбца",
            "5 столбцов"
        )

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("СЕТКА")
            .setSingleChoiceItems(
                options,
                gridColumns - 4
            ) { dialog, which ->

                gridColumns = if (which == 0) 4 else 5

                saveLayout()
                renderDesktop()

                dialog.dismiss()
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    private fun showIconSizeDialog() {
        val sizes = intArrayOf(40, 46, 52, 56)
        val options = sizes.map { "$it dp" }.toTypedArray()

        val selected = sizes.indexOf(iconSize)
            .let { if (it < 0) 1 else it }

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle("РАЗМЕР ИКОНОК")
            .setSingleChoiceItems(
                options,
                selected
            ) { dialog, which ->

                iconSize = sizes[which]

                saveLayout()
                renderDesktop()

                dialog.dismiss()
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    // APP SELECTION
    private fun showSelectionDialog(isDock: Boolean) {
        val candidates = if (isDock) {
            desktopPackages()
                .mapNotNull { findApp(it) }
                .distinctBy { it.activityInfo.packageName }
        } else {
            apps.toList()
        }

        val current = if (isDock) {
            dockPackages
        } else {
            desktopPackages().toMutableList()
        }

        val names = candidates.map {
            it.loadLabel(packageManager).toString()
        }.toTypedArray()

        val checked = BooleanArray(candidates.size) {
            current.contains(candidates[it].activityInfo.packageName)
        }

        val chosen = current.toMutableList()

        val title = if (isDock) {
            "Выбор приложений Dock"
        } else {
            "Рабочий стол"
        }

        AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
            .setTitle(title)
            .setMultiChoiceItems(
                names,
                checked
            ) { _, which, isChecked ->

                val pkg = candidates[which].activityInfo.packageName

                if (isChecked) {
                    if (pkg !in chosen) {
                        chosen.add(pkg)
                    }
                } else {
                    chosen.remove(pkg)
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
                    val selectedSet = chosen.toSet()

                    folders.keys.toList().forEach { id ->
                        val contents = folders[id] ?: return@forEach

                        contents.removeAll {
                            it !in selectedSet
                        }

                        if (contents.size < 2) {
                            val remaining = contents.firstOrNull()

                            homePages.forEach {
                                it.remove("folder|$id")
                            }

                            desktopItems.remove("folder|$id")
                            folders.remove(id)
                            folderNames.remove(id)

                            if (remaining != null) {
                                desktopItems.add("app|$remaining")
                            }
                        }
                    }

                    desktopItems.removeAll { item ->
                        item.startsWith("app|") &&
                            item.removePrefix("app|") !in selectedSet
                    }

                    chosen.forEach { pkg ->
                        if (pkg !in desktopPackages()) {
                            desktopItems.add("app|$pkg")
                        }
                    }

                    dockPackages = dockPackages
                        .filter { it in selectedSet }
                        .toMutableList()

                    saveLayout()
                    showHome()
                }
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    // APP DRAWER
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

        header.addView(
            makeText("APPLICATIONS", 22f, white, true)
        )

        header.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        val close = makeText("✕", 20f, red, true)

        close.setOnClickListener {
            showHome()
        }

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
                grid.addView(
                    makeText("No apps found", 13f, gray)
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
            ) {
            }

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                renderGrid(s?.toString() ?: "")
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })
    }

    private fun launchApp(app: ResolveInfo) {
        packageManager
            .getLaunchIntentForPackage(app.activityInfo.packageName)
            ?.let {
                startActivity(it)
            }
    }

    // GESTURES
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                gestureHandled = false
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val dy = event.y - downY

                if (
                    !drawerOpen &&
                    !gestureHandled &&
                    abs(dx) > dp(75) &&
                    abs(dx) > abs(dy) * 1.25f
                ) {
                    if (dx < 0 && currentPage < homePages.lastIndex) {
                        switchHomePage(currentPage + 1)
                        gestureHandled = true
                        return true

                    } else if (dx > 0 && currentPage > 0) {
                        switchHomePage(currentPage - 1)
                        gestureHandled = true
                        return true
                    }
                }

                if (
                    !drawerOpen &&
                    !gestureHandled &&
                    downY - event.y > dp(110) &&
                    abs(dx) < dp(100)
                ) {
                    showDrawer()
                    gestureHandled = true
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
