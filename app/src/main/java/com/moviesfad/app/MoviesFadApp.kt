package com.moviesfad.app

import android.app.Application
import androidx.room.Room

class MoviesFadApp : Application() {
    val db: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "moviesfad.db").build()
    }
}
