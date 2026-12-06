package de.sags_mit_honig.shared.e2e

import platform.UIKit.UIDevice

internal actual val e2ePlatform: String = "ios"

// Seit iOS 16 liefert UIDevice.name ohne Sonderrecht nur den Gerätetyp („iPhone“).
internal actual fun e2eDeviceName(): String = UIDevice.currentDevice.name
