package sh.taf.billi.debug

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import sh.taf.billi.widget.BilliWidgets
import sh.taf.billi.widget.HiddenKey

/**
 * Debug builds only: every Billi widget at the sizes it has layouts for, on a
 * wallpaper-like background, for screenshots without placing each one on a
 * launcher. Needs `adb shell appwidget grantbind --package sh.taf.billi`.
 *
 * `adb shell am start -n sh.taf.billi/.debug.WidgetGalleryActivity --es only Balance`
 * shows one widget; `--ez dark true` uses a dark wallpaper.
 */
class WidgetGalleryActivity : Activity() {
    private lateinit var host: AppWidgetHost
    private val ids = mutableListOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = AppWidgetHost(this, HOST_ID)
        // A force-stopped gallery never reaches onDestroy, so drop widgets left from earlier runs.
        host.deleteHost()
        val manager = AppWidgetManager.getInstance(this)
        val only = intent.getStringExtra("only")
        val dark = intent.getBooleanExtra("dark", false)
        val density = resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).toInt()

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(48), px(16), px(48))
        }
        val providers = manager.getInstalledProvidersForPackage(packageName, null)
            .filter { only == null || it.provider.className.contains(only, ignoreCase = true) }
        for (info in providers) {
            column.addView(label(info.loadLabel(packageManager), dark))
            for ((name, size) in SIZES) {
                // Sizes the launcher wouldn't allow for this widget.
                val minW = (info.minResizeWidth / density).toInt()
                val minH = (info.minResizeHeight / density).toInt()
                if (size.first < minW || size.second < minH) continue
                val id = host.allocateAppWidgetId()
                if (!manager.bindAppWidgetIdIfAllowed(id, info.provider)) {
                    column.addView(label("Can't bind: run appwidget grantbind", dark))
                    host.deleteAppWidgetId(id)
                    break
                }
                ids += id
                column.addView(label(name, dark, small = true))
                val view = host.createView(this, id, info)
                val (w, h) = size
                val options = Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
                    putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(w.toFloat(), h.toFloat())))
                }
                manager.updateAppWidgetOptions(id, options)
                column.addView(view, LinearLayout.LayoutParams(px(w), px(h)).apply { bottomMargin = px(12) })
            }
            update(info, ids)
        }
        if (intent.getBooleanExtra("reveal", false)) reveal(ids.toList())
        setContentView(ScrollView(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                if (dark) intArrayOf(0xFF1B2330.toInt(), 0xFF2E1F2A.toInt()) else intArrayOf(0xFFB9D3E8.toInt(), 0xFFE9C9B5.toInt())
            )
            addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
    }

    /** Shows amounts on the hosted widgets, which start masked by default. */
    private fun reveal(appWidgetIds: List<Int>) {
        MainScope().launch {
            val glance = GlanceAppWidgetManager(this@WidgetGalleryActivity)
            for (appWidgetId in appWidgetIds) {
                val id = runCatching { glance.getGlanceIdBy(appWidgetId) }.getOrNull() ?: continue
                updateAppWidgetState(this@WidgetGalleryActivity, PreferencesGlanceStateDefinition, id) {
                    it.toMutablePreferences().apply { this[HiddenKey] = false }
                }
                BilliWidgets.update(this@WidgetGalleryActivity, id)
            }
        }
    }

    private fun update(info: AppWidgetProviderInfo, ids: List<Int>) {
        sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
            component = info.provider
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids.toIntArray())
        })
    }

    private fun label(text: CharSequence, dark: Boolean, small: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = if (small) 12f else 18f
        setTextColor(if (dark) Color.WHITE else Color.BLACK)
        setPadding(0, if (small) 4 else 24, 0, 8)
    }

    override fun onStart() {
        super.onStart()
        host.startListening()
    }

    override fun onStop() {
        super.onStop()
        host.stopListening()
    }

    override fun onDestroy() {
        ids.forEach(host::deleteAppWidgetId)
        super.onDestroy()
    }

    private companion object {
        const val HOST_ID = 4242
        val SIZES = listOf(
            "1x1" to (72 to 72),
            "2x1" to (150 to 72),
            "4x1" to (320 to 72),
            "2x2" to (150 to 150),
            "4x2" to (320 to 150),
            "4x3" to (320 to 236)
        )
    }
}
