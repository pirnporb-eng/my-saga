package dev.caraalink.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope

/** Keeps a running download alive when the phone is turned sideways, which rebuilds the screen. */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    val updater = Updater(app, viewModelScope)
}
