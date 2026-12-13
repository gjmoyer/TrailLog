package com.traillog.widget

import android.content.Context
import com.traillog.MainActivity
import com.traillog.core.domain.format.Formatters
import com.traillog.core.domain.settings.DistanceUnits
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.widgetDataStore by preferencesDataStore(name = "traillog_widget")

data class WidgetActivity(
    val id: Long?,
    val title: String?,
    val typeLabel: String?,
    val distanceText: String?
)

/** Persists the last finished activity for the widget. */
object WidgetStateStore {

    private val KEY_TITLE = stringPreferencesKey("last_title")
    private val KEY_TYPE = stringPreferencesKey("last_type")
    private val KEY_DISTANCE = stringPreferencesKey("last_distance")
    private val KEY_DISTANCE_METERS = doublePreferencesKey("last_distance_meters")
    private val KEY_ID = longPreferencesKey("last_activity_id")

    suspend fun recordLastActivity(
        context: Context,
        activityId: Long,
        title: String,
        typeLabel: String,
        distanceText: String,
        distanceMeters: Double
    ) {
        context.widgetDataStore.edit { preferences ->
            preferences[KEY_ID] = activityId
            preferences[KEY_TITLE] = title
            preferences[KEY_TYPE] = typeLabel
            preferences[KEY_DISTANCE] = distanceText
            preferences[KEY_DISTANCE_METERS] = distanceMeters
        }
    }

    /** Rewrites the snapshot title when the shown activity is renamed. */
    suspend fun updateTitleIfMatches(context: Context, activityId: Long, title: String) {
        if (lastActivity(context).first().id != activityId) return
        context.widgetDataStore.edit { it[KEY_TITLE] = title }
    }

    /** Re-formats the stored distance after a units change. */
    suspend fun refreshDistanceText(context: Context, units: DistanceUnits) {
        val preferences = context.widgetDataStore.data.first()
        val meters = preferences[KEY_DISTANCE_METERS] ?: return
        context.widgetDataStore.edit {
            it[KEY_DISTANCE] = Formatters.formatDistance(meters, units)
        }
    }

    /** Clears the snapshot when the deleted activity is the one shown. */
    suspend fun clearIfMatches(context: Context, activityId: Long) {
        val last = lastActivity(context).first()
        if (last.id == activityId) {
            context.widgetDataStore.edit { preferences ->
                preferences.remove(KEY_ID)
                preferences.remove(KEY_TITLE)
                preferences.remove(KEY_TYPE)
                preferences.remove(KEY_DISTANCE)
                preferences.remove(KEY_DISTANCE_METERS)
            }
            runCatching { TrailLogWidget().updateAll(context) }
        }
    }

    suspend fun refresh(context: Context) {
        runCatching { TrailLogWidget().updateAll(context) }
    }

    fun lastActivity(context: Context): Flow<WidgetActivity> =
        context.widgetDataStore.data.map { preferences ->
            WidgetActivity(
                id = preferences[KEY_ID],
                title = preferences[KEY_TITLE],
                typeLabel = preferences[KEY_TYPE],
                distanceText = preferences[KEY_DISTANCE]
            )
        }
}

class TrailLogWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val last = runCatching { WidgetStateStore.lastActivity(context).first() }
            .getOrDefault(WidgetActivity(null, null, null, null))
        provideContent {
            GlanceTheme {
                WidgetContent(last)
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun WidgetContent(last: WidgetActivity) {
        val deepLink = if (last.id != null) {
            "traillog://activity/${last.id}"
        } else {
            "traillog://record"
        }
        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.primaryContainer)
                .clickable(
                    actionStartActivity<MainActivity>(
                        parameters = actionParametersOf(DEEP_LINK_KEY to deepLink)
                    )
                )
                .padding(16.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Column {
                Text(
                    text = "TRAILLOG",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 11.sp
                    )
                )
                Text(
                    text = last.title ?: "No activities yet",
                    style = TextStyle(
                        color = GlanceTheme.colors.onPrimaryContainer,
                        fontSize = 16.sp
                    ),
                    maxLines = 1
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = (last.typeLabel?.let { "$it · " }.orEmpty()) +
                            (last.distanceText ?: "Tap to record your first activity"),
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 13.sp
                        ),
                        maxLines = 1
                    )
                }
                Text(
                    text = if (last.id != null) "View activity" else "Start recording",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 12.sp
                    ),
                    modifier = GlanceModifier.padding(top = 6.dp)
                )
            }
        }
    }
}

val DEEP_LINK_KEY = ActionParameters.Key<String>("deep_link")

class TrailLogWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TrailLogWidget()
}
