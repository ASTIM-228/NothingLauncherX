package com.nothinglauncherx

import android.app.Activity
import android.app.AlertDialog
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
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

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
    private var desktopItems = mutableListOf<String>()
    private var dockPackages = mutableListOf<String>()

    private val folders = linkedMapOf<String, MutableList<String>>()
    private val folderNames = mutableMapOf<String, String>()

    private var gridColumns = 4
    private var iconSize = 46

    // ANDROID WIDGETS

    private val appWidgetManager by lazy {
        AppWidgetManager.getInstance(this)
    }

    private val appWidgetHost by lazy {
        AppWidgetHost(this, 1024)
    }

    private val widgetIds = mutableListOf<Int>()

    private val widgetViews = mutableMapOf<Int, AppWidgetHostView>()

    private var pendingWidgetId = -1

    private val REQUEST_BIND_WIDGET = 5001
    private val REQUEST_CONFIGURE_WIDGET = 5002

    private var widgetHostListening = false

    private val clockUpdater = object : Runnable {
        override fun run() {
            if (::clockText.isInitialized) {
                clockText.text = SimpleDateFormat(
                    "HH:mm", Locale.getDefault()
                ).format(Date())
            }

            if (::dateText.isInitialized) {
                dateText.text = SimpleDateFormat(
                    "EEEE, d MMMM", Locale.getDefault()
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
                widgetHostListening = false
            }
        } catch (_: Exception) {
            widgetHostListening = false
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockUpdater)
        super.onDestroy()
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
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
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
        gridColumns = prefs.getInt("grid_columns", 4)
            .coerceIn(4, 5)

        iconSize = prefs.getInt("icon_size", 46)
            .coerceIn(40, 56)

        folders.clear()
        folderNames.clear()
        widgetIds.clear()

        // Загружаем сохранённые ID виджетов.
        prefs.getString("widget_ids", "")
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.forEach { value ->
                val id = value.toIntOrNull() ?: return@forEach

                if (appWidgetManager.getAppWidgetInfo(id) != null) {
                    widgetIds.add(id)
                }
            }

        val savedFolders = prefs.getString("folders_data", null)

        if (savedFolders != null) {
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

                        if (findApp(pkg) != null && !contents.contains(pkg)) {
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

        val savedItems = prefs.getString("desktop_items", null)

        desktopItems = if (savedItems != null) {
            try {
                val array = JSONArray(savedItems)
                val result = mutableListOf<String>()

                for (i in 0 until array.length()) {
                    val item = array.optString(i)

                    if (item.startsWith("app|")) {
                        val pkg = item.removePrefix("app|")
                        if (findApp(pkg) != null) result.add(item)

                    } else if (item.startsWith("folder|")) {
                        val id = item.removePrefix("folder|")
                        if (folders.containsKey(id)) result.add(item)

                    } else if (item.startsWith("widget|")) {
                        val id = item.removePrefix("widget|").toIntOrNull()

                        if (id != null && widgetIds.contains(id)) {
                            result.add(item)
                        }
                    }
                }

                result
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

    private fun defaultDesktopItems(): MutableList<String> {
        return apps.take(12).map {
            "app|${it.activityInfo.packageName}"
        }.toMutableList()
    }

    private fun desktopPackages(): List<String> {
        val result = mutableListOf<String>()

        desktopItems.forEach { item ->
            if (item.startsWith("app|")) {
                result.add(item.removePrefix("app|"))

            } else if (item.startsWith("folder|")) {
                folders[item.removePrefix("folder|")]?.let {
                    result.addAll(it)
                }
            }
        }

        return result.distinct()
    }

    private fun saveLayout() {
        val items = JSONArray()
        desktopItems.forEach { items.put(it) }

        val folderData = JSONObject()

        folders.forEach { (id, packages) ->
            val array = JSONArray()
            packages.forEach { array.put(it) }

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
            .putString("folders_data", folderData.toString())
            .putString("desktop_apps", desktopPackages().joinToString("\n"))
            .putString("dock_apps", dockPackages.joinToString("\n"))
            .putString("widget_ids", widgetIds.joinToString(","))
            .putInt("grid_columns", gridColumns)
            .putInt("icon_size", iconSize)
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
                "EEEE, d MMMM", Locale.getDefault()
            ).format(Date()).uppercase(),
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

        titleRow.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        val settingsButton = makeText("SETTINGS", 10f, gray, true)
        settingsButton.setOnClickListener { showSettingsDialog() }
        titleRow.addView(settingsButton)

        val widgetsButton = makeText("  WIDGETS +", 10f, red, true)
        widgetsButton.setOnClickListener { showWidgetPicker() }
        titleRow.addView(widgetsButton)

        val editButton = makeText("  EDIT +", 10f, red, true)
        editButton.setOnClickListener { showSelectionDialog(false) }
        titleRow.addView(editButton)

        root.addView(titleRow)
        root.addView(spacer(12))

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

        val dockHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        dockHeader.addView(makeText("DOCK", 10f, gray, true))

        dockHeader.addView(
            View(this),
            LinearLayout.LayoutParams(0, 1, 1f)
        )

        val editDock = makeText("EDIT +", 10f, red, true)
        editDock.setOnClickListener { showSelectionDialog(true) }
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

    // ОТРИСОВКА РАБОЧЕГО СТОЛА С ПОДДЕРЖКОЙ ВИДЖЕТОВ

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
                    val params = LinearLayout.LayoutParams(
                        0,
                        dp(112),
                        1f
                    )

                    if (index < group.size) {
                        row.addView(
                            createDesktopItem(group[index]),
                            params
                        )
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

                if (id == null || !widgetIds.contains(id)) {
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
                    val hostView = widgetViews[id] ?: appWidgetHost.createView(
                        this,
                        id,
                        info
                    ).also {
                        widgetViews[id] = it
                    }

                    hostView.setAppWidget(id, info)

                    // Если представление уже находится в другом контейнере,
                    // отсоединяем его перед повторной отрисовкой.
                    (hostView.parent as? android.view.ViewGroup)
                        ?.removeView(hostView)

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
                                appWidgetHost.deleteAppWidgetId(id)

                                saveLayout()
                                renderDesktop()
                            }
                            .setNegativeButton("ОТМЕНА", null)
                            .show()

                        true
                    }

                    val height = dp(info.minHeight.coerceAtLeast(100))

                    desktop.addView(
                        hostView,
                        LinearLayout.LayoutParams(-1, height).apply {
                            bottomMargin = dp(12)
                        }
                    )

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

    private fun createDesktopItem(item: String): View {
        return when {
            item.startsWith("app|") -> {
                val pkg = item.removePrefix("app|")
                val app = findApp(pkg)

                if (app != null) {
                    appTile(app, true)
                } else {
                    View(this)
                }
            }

            item.startsWith("folder|") -> {
                val id = item.removePrefix("folder|")
                folderTile(id)
            }

            else -> View(this)
        }
    }

    private fun renderDock(dock: LinearLayout) {
        dock.removeAllViews()

        val selected = dockPackages.mapNotNull { findApp(it) }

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

    private fun appIcon(app: ResolveInfo, size: Int): View {
        return ImageView(this).apply {
            setImageDrawable(app.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = app.loadLabel(packageManager).toString()
            setOnClickListener { launchApp(app) }
        }
    }

    private fun appTile(app: ResolveInfo, draggable: Boolean): View {
        val packageName = app.activityInfo.packageName

        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(4), dp(3), dp(4))
            tag = "app|$packageName"
            setOnClickListener { launchApp(app) }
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
        )

        name.gravity = Gravity.CENTER
        name.maxLines = 1
        name.ellipsize = android.text.TextUtils.TruncateAt.END

        tile.addView(name, LinearLayout.LayoutParams(-1, dp(25)))

        if (draggable) {
            tile.setOnLongClickListener {
                val clip = ClipData.newPlainText("app", packageName)
                val shadow = View.DragShadowBuilder(tile)

                tile.startDragAndDrop(
                    clip,
                    shadow,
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
            setOnClickListener { showFolder(id) }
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
        )

        name.gravity = Gravity.CENTER
        name.maxLines = 1
        name.ellipsize = android.text.TextUtils.TruncateAt.END

        tile.addView(name, LinearLayout.LayoutParams(-1, dp(25)))

        return tile
    }

    private fun handleDrop(targetTag: String?, draggedPackage: String) {
        if (findApp(draggedPackage) == null) return

        val target = targetTag ?: ""

        if (target.startsWith("app|")) {
            val targetPackage = target.removePrefix("app|")

            if (targetPackage == draggedPackage) return
            if (!desktopItems.contains("app|$targetPackage")) return
            if (!desktopItems.contains("app|$draggedPackage")) return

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

            if (contents.contains(draggedPackage)) return
            if (!desktopItems.contains("app|$draggedPackage")) return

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

                val draggedPackage = event.localState as? String

                if (draggedPackage != null) {
                    handleDrop(view.tag as? String, draggedPackage)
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
        // ВЫБОР И ДОБАВЛЕНИЕ ANDROID-ВИДЖЕТОВ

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

        AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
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
                startActivityForResult(
                    intent,
                    REQUEST_BIND_WIDGET
                )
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

        if (!widgetIds.contains(id)) {
            widgetIds.add(id)
        }

        if (!desktopItems.contains("widget|$id")) {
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

        if (requestCode == REQUEST_BIND_WIDGET) {
            if (resultCode == RESULT_OK && pendingWidgetId != -1) {
                configureWidget(pendingWidgetId)
            } else {
                discardPendingWidget()
            }
        }

        if (requestCode == REQUEST_CONFIGURE_WIDGET) {
            if (resultCode == RESULT_OK && pendingWidgetId != -1) {
                finishWidgetSetup(pendingWidgetId)
            } else {
                discardPendingWidget()
            }
        }
    }

    // ПАПКИ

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

                val remove = makeText("−", 22f, red, true)
                remove.gravity = Gravity.CENTER

                remove.setOnClickListener {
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

                row.addView(
                    remove,
                    LinearLayout.LayoutParams(dp(36), dp(42))
                )

                row.setOnClickListener { launchApp(app) }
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
            !contents.contains(it.activityInfo.packageName)
        }

        val names = candidates.map {
            it.loadLabel(packageManager).toString()
        }.toTypedArray()

        AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
            .setTitle("Добавить в папку")
            .setItems(names) { _, which ->
                val pkg = candidates[which].activityInfo.packageName

                val existingItem = "app|$pkg"

                if (desktopItems.remove(existingItem)) {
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

    // НАСТРОЙКИ

    private fun showSettingsDialog() {
        val options = arrayOf(
            "Сетка рабочего стола",
            "Размер иконок"
        )

        AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
            .setTitle("НАСТРОЙКИ")
            .setItems(options) { _, which ->
                if (which == 0) {
                    showGridDialog()
                } else {
                    showIconSizeDialog()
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

        AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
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

        val selected = sizes.indexOf(iconSize).let {
            if (it < 0) 1 else it
        }

        AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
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

    // ВЫБОР ПРИЛОЖЕНИЙ

    private fun showSelectionDialog(isDock: Boolean) {
        val candidates = if (isDock) {
            desktopPackages()
                .mapNotNull { findApp(it) }
                .distinctBy {
                    it.activityInfo.packageName
                }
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

        val checked = BooleanArray(candidates.size) { index ->
            current.contains(candidates[index].activityInfo.packageName)
        }

        val chosen = current.toMutableList()

        val title = if (isDock) {
            "Выбор приложений Dock"
        } else {
            "Рабочий стол"
        }

        AlertDialog.Builder(
            this,
            AlertDialog.THEME_DEVICE_DEFAULT_DARK
        )
            .setTitle(title)
            .setMultiChoiceItems(
                names,
                checked
            ) { _, which, isChecked ->
                val pkg = candidates[which].activityInfo.packageName

                if (isChecked) {
                    if (!chosen.contains(pkg)) {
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
                            !selectedSet.contains(it)
                        }

                        if (contents.size < 2) {
                            val remaining = contents.firstOrNull()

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
                            !selectedSet.contains(
                                item.removePrefix("app|")
                            )
                    }

                    chosen.forEach { pkg ->
                        if (!desktopPackages().contains(pkg)) {
                            desktopItems.add("app|$pkg")
                        }
                    }

                    dockPackages = dockPackages.filter {
                        selectedSet.contains(it)
                    }.toMutableList()

                    saveLayout()
                    showHome()
                }
            }
            .setNegativeButton("ОТМЕНА", null)
            .show()
    }

    // СПИСОК ПРИЛОЖЕНИЙ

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
                it.loadLabel(packageManager).toString()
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
    }

    private fun launchApp(app: ResolveInfo) {
        val intent = packageManager.getLaunchIntentForPackage(
            app.activityInfo.packageName
        )

        if (intent != null) {
            startActivity(intent)
        }
    }

    // ЖЕСТЫ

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
