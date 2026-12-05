package com.olesya.intervalrun.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority

private const val TAG = "LocationPrompt"

/**
 * Возвращает действие «включить геолокацию»: системный диалог Play Services (SettingsClient +
 * ResolvableApiException); если его нет — экран системных настроек местоположения.
 * [onEnabled] вызывается, когда геолокация включена через диалог (или уже была включена).
 */
@Composable
fun rememberLocationEnabler(onEnabled: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnEnabled by rememberUpdatedState(onEnabled)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) currentOnEnabled()
    }
    return remember(context, launcher) {
        {
            val request = LocationSettingsRequest.Builder()
                .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1_000L).build())
                .setAlwaysShow(true)
                .build()
            LocationServices.getSettingsClient(context).checkLocationSettings(request)
                .addOnSuccessListener { currentOnEnabled() }
                .addOnFailureListener { e ->
                    val launched = e is ResolvableApiException && try {
                        launcher.launch(IntentSenderRequest.Builder(e.resolution).build())
                        true
                    } catch (ex: Exception) {
                        Log.w(TAG, "cannot show location dialog", ex)
                        false
                    }
                    if (!launched) openLocationSettings(context)
                }
            Unit
        }
    }
}

fun openLocationSettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "no location settings screen", e)
    }
}
