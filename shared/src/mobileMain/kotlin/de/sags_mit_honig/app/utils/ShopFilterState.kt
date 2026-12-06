package de.sags_mit_honig.app.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** App-weiter Umkreisfilter für Shop und Warenkorb (gilt bis zum App-Ende). */
object ShopFilterState {
    var locationFilter by mutableStateOf<LocationFilter?>(null)
}
