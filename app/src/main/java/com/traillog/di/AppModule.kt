package com.traillog.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.traillog.core.data.AndroidDataStoreFactory
import com.traillog.core.data.AndroidDatabaseFactory
import com.traillog.core.data.repository.SettingsRepositoryImpl
import com.traillog.core.domain.repository.HealthPort
import com.traillog.core.domain.repository.LocationProvider
import com.traillog.core.domain.repository.SettingsRepository
import com.traillog.core.domain.repository.SyncScheduler
import com.traillog.health.HealthGateway
import com.traillog.recording.RecordingManager
import com.traillog.recording.TrailLocationProvider
import com.traillog.ui.capture.CaptureViewModel
import com.traillog.ui.detail.DetailViewModel
import com.traillog.ui.history.HistoryViewModel
import com.traillog.ui.record.RecordViewModel
import com.traillog.ui.settings.SettingsViewModel
import com.traillog.work.SyncSchedulerImpl
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    single { AndroidDatabaseFactory.create(androidContext()) }
    single<DataStore<Preferences>> { AndroidDataStoreFactory.create(androidContext()) }
    single<SettingsRepository> { SettingsRepositoryImpl(get()) }
    single<LocationProvider> { TrailLocationProvider(androidContext()) }
    single<SyncScheduler> { SyncSchedulerImpl(androidContext()) }
    single<HealthGateway> { HealthGateway(androidContext()) }
    single<HealthPort> { get<HealthGateway>() }
    single {
        RecordingManager(
            appContext = androidContext(),
            locationProvider = get(),
            activityRepository = get(),
            settingsRepository = get(),
            syncScheduler = get()
        )
    }

    viewModel { HistoryViewModel(get(), get(), get(), get(), androidContext()) }
    viewModel { RecordViewModel(get(), get(), get()) }
    viewModel { CaptureViewModel(get()) }
    viewModel { DetailViewModel(get(), get(), get(), get(), get(), get(), androidContext()) }
    viewModel { SettingsViewModel(get(), get(), androidContext()) }
}
