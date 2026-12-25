package ru.garagecontroller.app

import android.app.Application
import ru.garagecontroller.app.data.ControllerRepository
import ru.garagecontroller.app.telecom.CallManager

class GarageControllerApp : Application() {

    lateinit var controllerRepository: ControllerRepository
        private set

    override fun onCreate() {
        super.onCreate()
        controllerRepository = ControllerRepository(this)
        CallManager.initialize(this)
    }
}
