package com.apex.browser.engine

import android.util.Log
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession

/** Reads and edits the permissions sites have been granted (Firefox-style). */
class SitePermissionManager(private val runtime: GeckoRuntime) {

    private val controller get() = runtime.storageController

    fun list(onResult: (List<GeckoSession.PermissionDelegate.ContentPermission>) -> Unit) {
        runCatching {
            controller.getAllPermissions().accept({ permissions ->
                onResult(permissions ?: emptyList())
            }, { error ->
                Log.w(TAG, "Unable to load site permissions", error)
                onResult(emptyList())
            })
        }.onFailure {
            Log.w(TAG, "Unable to load site permissions", it)
            onResult(emptyList())
        }
    }

    fun setPermission(
        permission: GeckoSession.PermissionDelegate.ContentPermission,
        value: Int
    ) {
        runCatching {
            controller.setPermission(permission, value).accept({}, { error ->
                Log.w(TAG, "Unable to update permission", error)
            })
        }.onFailure { Log.w(TAG, "Unable to update permission", it) }
    }

    companion object {
        private const val TAG = "SitePermissionManager"
    }
}
