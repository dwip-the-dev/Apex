package com.apex.browser.engine

import android.util.Log
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController

/** Manages bundled and user-installed WebExtensions (Firefox-style add-ons). */
class ExtensionManager(private val runtime: GeckoRuntime) {

    private val controller: WebExtensionController get() = runtime.webExtensionController

    fun list(onResult: (List<WebExtension>) -> Unit) {
        runCatching {
            controller.list().accept({ extensions ->
                onResult(extensions ?: emptyList())
            }, { error ->
                Log.w(TAG, "Unable to list extensions", error)
                onResult(emptyList())
            })
        }.onFailure {
            Log.w(TAG, "Unable to list extensions", it)
            onResult(emptyList())
        }
    }

    fun install(uri: String, onComplete: (Boolean) -> Unit) {
        runCatching {
            controller.install(uri).accept({
                onComplete(true)
            }, { error ->
                Log.w(TAG, "Unable to install extension", error)
                onComplete(false)
            })
        }.onFailure {
            Log.w(TAG, "Unable to install extension", it)
            onComplete(false)
        }
    }

    fun setEnabled(
        extension: WebExtension,
        enabled: Boolean,
        onComplete: () -> Unit = {}
    ) {
        // enable/disable are asynchronous: refresh only after the operation
        // lands, otherwise an immediate list() returns the old state.
        runCatching {
            val action = if (enabled) {
                controller.enable(extension, WebExtensionController.EnableSource.APP)
            } else {
                controller.disable(extension, WebExtensionController.EnableSource.APP)
            }
            action.accept({
                onComplete()
            }, { error ->
                Log.w(TAG, "Unable to toggle extension", error)
                onComplete()
            })
        }.onFailure {
            Log.w(TAG, "Unable to toggle extension", it)
            onComplete()
        }
    }

    fun uninstall(extension: WebExtension, onComplete: () -> Unit) {
        runCatching {
            controller.uninstall(extension).accept({ onComplete() }, { error ->
                Log.w(TAG, "Unable to uninstall extension", error)
                onComplete()
            })
        }.onFailure {
            Log.w(TAG, "Unable to uninstall extension", it)
            onComplete()
        }
    }

    companion object {
        private const val TAG = "ExtensionManager"
    }
}
