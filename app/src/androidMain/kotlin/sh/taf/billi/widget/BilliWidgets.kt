package sh.taf.billi.widget

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import kotlin.reflect.KClass

/**
 * Every Billi widget, and the ways to redraw them.
 *
 * Glance widgets don't observe Room flows (`provideGlance` reads a snapshot
 * once), so anything that changes what they show has to poke them. Safe to
 * call when no widget is placed: `updateAll` is then a no-op.
 */
object BilliWidgets {
    internal class Entry(val create: () -> BilliWidget, val receiver: KClass<out GlanceAppWidgetReceiver>)

    internal val all = listOf(
        Entry(::BalanceWidget, BalanceWidgetReceiver::class),
        Entry(::SpendingWidget, SpendingWidgetReceiver::class),
        Entry(::BudgetsWidget, BudgetsWidgetReceiver::class),
        Entry(::CategoriesWidget, CategoriesWidgetReceiver::class),
        Entry(::DebtsWidget, DebtsWidgetReceiver::class),
        Entry(::RecentWidget, RecentWidgetReceiver::class),
        Entry(::CardsWidget, CardsWidgetReceiver::class),
        Entry(::QuickActionsWidget, QuickActionsWidgetReceiver::class)
    )

    suspend fun refresh(context: Context) {
        all.forEach { runCatching { it.create().updateAll(context) } }
    }

    /** Redraws the one widget [glanceId], whichever kind it is. */
    internal suspend fun update(context: Context, glanceId: GlanceId) {
        GlanceAppWidgetManager(context).owner(glanceId)?.create()?.update(context, glanceId)
    }

    /**
     * Gives the launcher's widget picker a live preview of each widget, drawn
     * from demo data, on Android 15 and later. The system limits how often an
     * app may set previews, so ones it refuses are left for [PreviewWorker] to
     * retry; [published] remembers which are done for this app version.
     */
    internal suspend fun publishPreviews(context: Context, published: MutableSet<String>): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return true
        val manager = GlanceAppWidgetManager(context)
        for (entry in all) {
            val name = entry.receiver.java.name
            if (name in published) continue
            val result = runCatching { manager.setWidgetPreviews(entry.receiver) }
                .onFailure { Log.w("BilliWidgets", "Preview for $name failed", it) }
                .getOrNull()
            when (result) {
                GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS -> published += name
                GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_RATE_LIMITED -> return false
                else -> published += name // An error won't fix itself by retrying.
            }
        }
        return true
    }
}
