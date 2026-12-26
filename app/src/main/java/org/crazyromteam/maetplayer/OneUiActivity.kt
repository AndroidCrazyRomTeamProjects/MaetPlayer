package org.crazyromteam.maetplayer

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/** Only enabled on API 28+, keeping the OneUI dependency out of the legacy UI path. */
@androidx.annotation.RequiresApi(28)
abstract class OneUiActivity : AppCompatActivity() {
    internal abstract fun createController(): UiController
    private lateinit var controller: UiController

    override fun onCreate(savedInstanceState: Bundle?) {
        OneUiAppearance.apply(this)
        super.onCreate(savedInstanceState)
        controller = createController()
        controller.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!controller.onBackPressed()) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }
    override fun onSaveInstanceState(outState: Bundle) {
        controller.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }
    override fun onPause() { controller.onPause(); super.onPause() }
    override fun onDestroy() { controller.onDestroy(); super.onDestroy() }
    @Deprecated("Platform document picker compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        controller.onActivityResult(requestCode, resultCode, data)
    }
}
