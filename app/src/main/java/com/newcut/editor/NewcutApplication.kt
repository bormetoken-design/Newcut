package com.newcut.editor

import android.app.Application

class NewcutApplication : Application() {
    lateinit var container: NewcutAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = NewcutAppContainer(this)
    }
}
