@file:OptIn(ExperimentalForeignApi::class)

package de.sags_mit_honig.shared.location

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLAuthorizationStatusRestricted
import platform.CoreLocation.kCLLocationAccuracyKilometer
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.coroutines.resume

@Composable
actual fun rememberLocationProvider(): LocationProvider = remember { IosLocationProvider() }

private class IosLocationProvider : LocationProvider {
    private val manager = CLLocationManager().apply { desiredAccuracy = kCLLocationAccuracyKilometer }
    private var delegate: NSObject? = null  // CLLocationManager hält den Delegate nur schwach

    override suspend fun currentLocation(): Pair<Double, Double>? = suspendCancellableCoroutine { cont ->
        fun finish(result: Pair<Double, Double>?) {
            if (cont.isActive) cont.resume(result)
        }
        val d = object : NSObject(), CLLocationManagerDelegateProtocol {
            override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
                val location = didUpdateLocations.lastOrNull() as? CLLocation
                finish(location?.coordinate?.useContents { latitude to longitude })
            }

            override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) = finish(null)

            override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
                when (manager.authorizationStatus) {
                    kCLAuthorizationStatusAuthorizedWhenInUse,
                    kCLAuthorizationStatusAuthorizedAlways -> manager.requestLocation()
                    kCLAuthorizationStatusDenied,
                    kCLAuthorizationStatusRestricted -> finish(null)
                    else -> {}  // noch nicht entschieden: Abfrage läuft
                }
            }
        }
        delegate = d
        manager.delegate = d
        // Bei bereits erteilter Berechtigung löst das Setzen des Delegates
        // locationManagerDidChangeAuthorization aus, sonst hier nachfragen.
        if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) {
            manager.requestWhenInUseAuthorization()
        }
    }
}
