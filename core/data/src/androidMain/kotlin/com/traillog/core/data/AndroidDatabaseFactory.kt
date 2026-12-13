package com.traillog.core.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.traillog.core.data.db.TrailLog

/** Android actual factory for the shared SQLDelight database. */
object AndroidDatabaseFactory {

    fun create(context: Context): TrailLog = TrailLog(
        AndroidSqliteDriver(
            schema = TrailLog.Schema,
            context = context,
            name = "traillog.db"
        )
    )
}
