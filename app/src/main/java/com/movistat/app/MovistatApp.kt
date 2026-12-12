package com.movistat.app

import android.app.Application
import androidx.room.Room

class MovistatApp : Application() {
    val db: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "movistat.db").build()
    }
}
