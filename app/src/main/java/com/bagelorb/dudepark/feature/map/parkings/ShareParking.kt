package com.bagelorb.dudepark.feature.map.parkings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.pins.Place

/** Sends where [parking] is to somebody else, through an app of the user's choice. */
@Composable
internal fun ShareButton(parking: Parking) {
    val context = LocalContext.current
    IconButton(onClick = { context.startActivity(Intent.createChooser(shareIntentOf(context, parking), null)) }) {
        Icon(Icons.Filled.Share, stringResource(R.string.parking_share))
    }
}

/** What is parked, a link to where, and the note if there is one, each on a line of its own. */
internal fun shareIntentOf(context: Context, parking: Parking): Intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, listOfNotNull(context.nameText(parking), mapLinkOf(parking.place), parking.note).joinToString("\n"))
}

/** A web link, as chat apps make no link of the `geo:` of [mapsUriOf]; it opens a maps app, or else the browser. */
private fun mapLinkOf(place: Place): String = "https://www.google.com/maps/search/?api=1&query=${Uri.encode(coordinatesOf(place))}"
