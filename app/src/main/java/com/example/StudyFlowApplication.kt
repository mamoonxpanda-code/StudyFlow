package com.example

import android.app.Application
import com.example.worker.NotificationHelper
import com.example.worker.StudyFlowWorkScheduler

class StudyFlowApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        StudyFlowWorkScheduler.scheduleAll(this)
    }
}
