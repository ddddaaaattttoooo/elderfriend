package ge.elderfriend.launcher

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout

/**
 * Camera screen. Four giant buttons: take a photo, flashlight on/off, photos,
 * home. The flashlight is our own torch control (no extra permission) and is
 * always switched off when the screen closes, so it cannot drain the battery.
 */
class CameraActivity : ElderActivity() {

    private companion object {
        const val TAG = "ElderfriendCamera"
    }

    private var torchOn = false
    private var torchButton: Button? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val photo = Ui.tile(this, getString(R.string.take_photo), Ui.GREEN, getDrawable(R.drawable.ic_tile_camera),
            ownIcon = true, filled = true, wide = false) { Apps.takePhoto(this) } as LinearLayout
        photo.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 12))
        (photo.getChildAt(1) as android.widget.TextView).apply {  // the main button here: a bigger name than on the home screen
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(16, 34, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            layoutParams.height = Ui.dp(context, 60)
        }
        val gallery = Ui.bigButton(this, getString(R.string.gallery), Ui.CARD, 30f) { Apps.openPhotos(this) }
        val torch = Ui.bigButton(this, getString(R.string.flashlight_off), Ui.CARD, 30f) { toggleTorch() }
        torchButton = torch
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            for ((v, weight) in listOf(photo to 1.4f, gallery to 1f, torch to 1f)) {
                addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, weight).also {
                    if (childCount > 0) it.topMargin = Ui.dp(context, 10)
                })
            }
        }
        setContentView(Ui.page(this, getString(R.string.tile_camera), body, Ui.homeButton(this)))
    }

    override fun onPause() {
        super.onPause()
        android.util.Log.i(TAG, "onPause, torchOn=$torchOn")
        if (torchOn) setTorch(false)
    }

    private fun toggleTorch() {
        val id = torchId()
        if (id == null) {
            Ui.info(this, getString(R.string.no_flash))
            return
        }
        setTorch(!torchOn)
    }

    private fun setTorch(on: Boolean) {
        val id = torchId() ?: return
        val manager = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        try {
            manager.setTorchMode(id, on)
            torchOn = on
            android.util.Log.i(TAG, "setTorch($on) on camera $id -> ok")
            torchButton?.setText(
                if (on) R.string.flashlight_on else R.string.flashlight_off
            )
        } catch (e: Exception) {
            android.util.Log.w(TAG, "setTorch($on) failed", e)
            torchOn = false
            torchButton?.setText(R.string.flashlight_off)
            Ui.info(this, getString(R.string.no_flash))
        }
    }

    /** Prefer the back camera with a flash; any camera with a flash otherwise. */
    private fun torchId(): String? {
        val manager = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        return try {
            val ids = manager.cameraIdList
            val back = ids.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    manager.getCameraCharacteristics(it)
                        .get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            }
            back ?: ids.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) {
            null
        }
    }
}
