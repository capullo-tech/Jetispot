package tech.capullo.lib_librespot_android

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RadioRepository @Inject constructor(
    private val radioAdvertisingDataSource: RadioAdvertisingDataSource,
) {
    fun getInetAddresses(): List<String> = radioAdvertisingDataSource.getInetAddresses()

    fun getDeviceName(): String = radioAdvertisingDataSource.getDeviceName()
}