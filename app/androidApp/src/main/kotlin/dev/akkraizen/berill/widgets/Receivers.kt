package dev.akkraizen.berill.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

abstract class BerillWidgetReceiver : GlanceAppWidgetReceiver() {
  override val glanceAppWidget: GlanceAppWidget = BerillGlanceWidget()

  /** The periodic system update redraws stored content at once; rebuilding it from data goes to a worker. */
  override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
    super.onUpdate(context, appWidgetManager, appWidgetIds)
    WidgetHost.scheduleRefreshAll(context)
  }
}

class TodayWidgetReceiver : BerillWidgetReceiver()

class QuickNoteWidgetReceiver : BerillWidgetReceiver()

class PinnedNoteWidgetReceiver : BerillWidgetReceiver()

class JournalWidgetReceiver : BerillWidgetReceiver()

class HabitsTodayWidgetReceiver : BerillWidgetReceiver()

class HabitsWeekWidgetReceiver : BerillWidgetReceiver()

class PlannerTodayWidgetReceiver : BerillWidgetReceiver()

class CalendarWidgetReceiver : BerillWidgetReceiver()

class AgendaWidgetReceiver : BerillWidgetReceiver()

class NextWorkoutWidgetReceiver : BerillWidgetReceiver()

class RestTimerWidgetReceiver : BerillWidgetReceiver()

class CaloriesWidgetReceiver : BerillWidgetReceiver()

class WaterWidgetReceiver : BerillWidgetReceiver()

class WeightWidgetReceiver : BerillWidgetReceiver()

class ReadingWidgetReceiver : BerillWidgetReceiver()

class WatchingWidgetReceiver : BerillWidgetReceiver()

class FlashcardWidgetReceiver : BerillWidgetReceiver()

class DeadlinesWidgetReceiver : BerillWidgetReceiver()

class FinanceMonthWidgetReceiver : BerillWidgetReceiver()

class QuickExpenseWidgetReceiver : BerillWidgetReceiver()

class RecipeOfDayWidgetReceiver : BerillWidgetReceiver()

class AnyWidgetReceiver : BerillWidgetReceiver()
