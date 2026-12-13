package com.traillog.core.data.di

import com.traillog.core.data.network.NominatimService
import com.traillog.core.data.network.OpenMeteoService
import com.traillog.core.data.network.trailLogHttpClient
import com.traillog.core.data.repository.ActivityRepositoryImpl
import com.traillog.core.data.repository.PlaceRepositoryImpl
import com.traillog.core.data.repository.WeatherRepositoryImpl
import com.traillog.core.domain.repository.ActivityRepository
import com.traillog.core.domain.repository.PlaceRepository
import com.traillog.core.domain.repository.WeatherRepository
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val dataModule = module {
    single { trailLogHttpClient() }
    singleOf(::OpenMeteoService)
    singleOf(::NominatimService)
    single<ActivityRepository> { ActivityRepositoryImpl(get()) }
    single<WeatherRepository> { WeatherRepositoryImpl(get(), get()) }
    // ActivityRepository is bound above, so WeatherRepositoryImpl receives it via get().
    single<PlaceRepository> { PlaceRepositoryImpl(get()) }
}
