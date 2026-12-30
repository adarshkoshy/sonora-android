package org.sonora.android

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.sonora.android.mornye.MornyeRuntimeOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController by mutableStateOf<MediaController?>(null)
    private var audioPermissionGranted by mutableStateOf(false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            audioPermissionGranted = granted
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleMornyeAuthCallback(intent)
        audioPermissionGranted = hasAudioPermission()
        requestAudioPermissionIfNeeded()

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            runCatching { mediaController = controllerFuture?.get() }
        }, ContextCompat.getMainExecutor(this))

        setContent {
            SonoraApp(
                controller = mediaController,
                hasPermission = audioPermissionGranted
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleMornyeAuthCallback(intent)
    }

    /**
     * Mornye OAuth and signed-session redirects carry short-lived credentials.
     * Never log the URI or query values; Mornye validates the one-time state natively.
     */
    private fun handleMornyeAuthCallback(intent: Intent?) {
        val callback = MornyeAuthCallbackParser.parse(intent) ?: return
        lifecycleScope.launch {
            var owner: MornyeRuntimeOwner? = null
            try {
                val activeOwner = MornyeRuntimeOwner.create(this@MainActivity)
                owner = activeOwner
                val extensionId = when (callback) {
                    is MornyeAuthCallback.SessionGrant ->
                        activeOwner.resolveExtensionCallbackState(callback.state)
                    is MornyeAuthCallback.OAuthCode ->
                        activeOwner.consumeExtensionCallbackState(callback.state)
                }
                require(extensionId.matches(Regex("[A-Za-z0-9_.-]{1,128}"))) {
                    "Invalid extension callback owner"
                }
                when (callback) {
                    is MornyeAuthCallback.SessionGrant -> {
                        activeOwner.completeExtensionSessionGrant(extensionId, callback.grant)
                        // The download request remains in the durable queue while
                        // the browser challenge is open. Resume it only after Mornye
                        // has accepted the one-time grant.
                        org.sonora.android.mornye.MornyeDownloadCommands.resume(this@MainActivity)
                    }
                    is MornyeAuthCallback.OAuthCode -> {
                        activeOwner.setExtensionAuthCode(extensionId, callback.code)
                        activeOwner.invokeExtensionAction(extensionId, "completeSpotifyLogin")
                    }
                }
                Toast.makeText(
                    this@MainActivity,
                    "Extension verification received",
                    Toast.LENGTH_LONG,
                ).show()
            } catch (_: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Could not complete extension verification. Retry from the extension.",
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                runCatching { owner?.close() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Also pick up permission changes made from the system app settings screen.
        audioPermissionGranted = hasAudioPermission()
    }

    private fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestAudioPermissionIfNeeded() {
        if (!hasAudioPermission()) {
            val permission = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            permissionLauncher.launch(permission)
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        mediaController = null
        super.onDestroy()
    }
}
