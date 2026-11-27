package com.orbitfiles.app.data.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.orbitfiles.app.OrbitFilesApplication

class FileServerStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? OrbitFilesApplication
        app?.container?.fileServerController?.stopServer()
        runCatching {
            context.stopService(Intent(context, FileServerService::class.java))
        }
    }
}
