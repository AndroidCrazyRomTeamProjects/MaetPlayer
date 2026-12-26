package org.crazyromteam.maetplayer

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** These hosts use Theme.DeviceDefault and never create AppCompat/SESL UI objects. */
abstract class DeviceActivity : Activity() {
    internal abstract fun createController(): UiController
    private lateinit var controller: UiController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = createController()
        controller.onCreate(savedInstanceState)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        controller.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }
    override fun onPause() { controller.onPause(); super.onPause() }
    override fun onDestroy() { controller.onDestroy(); super.onDestroy() }
    @Deprecated("Platform back handling for Android 5–8")
    @android.annotation.SuppressLint("GestureBackNavigation") // This host is disabled on API 28+.
    override fun onBackPressed() { if (!controller.onBackPressed()) super.onBackPressed() }
    @Deprecated("Platform document picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        controller.onActivityResult(requestCode, resultCode, data)
    }
}

class DevicePlayerActivity : DeviceActivity() {
    internal override fun createController(): UiController {
        setContentView(R.layout.activity_device_player)
        return PlayerController(this, DevicePlayerChrome(this))
    }
}

class DeviceEditorActivity : DeviceActivity() {
    internal override fun createController(): UiController {
        setContentView(R.layout.activity_device_editor)
        return EditorController(this, DeviceEditorChrome(this))
    }
}
