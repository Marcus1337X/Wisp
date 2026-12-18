package app.wisp.browser

import android.app.AlertDialog
import android.content.pm.PackageManager
import android.net.Uri
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.*
import org.mozilla.geckoview.GeckoResult

class Permissions(private val activity: BrowserActivity) : PermissionDelegate {
    private var pending: Callback? = null
    private fun ask(uri: String, type: String, respond: (Boolean) -> Unit) {
        val site = Uri.parse(uri)
        AlertDialog.Builder(activity).setTitle("允许使用$type？")
            .setMessage("${site.scheme}://${site.authority}")
            .setNegativeButton("拒绝") { _, _ -> respond(false) }
            .setPositiveButton("允许") { _, _ -> respond(true) }
            .setOnCancelListener { respond(false) }.show()
    }
    override fun onAndroidPermissionsRequest(session: GeckoSession, permissions: Array<out String>?, callback: Callback) {
        if (permissions.isNullOrEmpty() || pending != null) return callback.reject()
        if (permissions.all { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) return callback.grant()
        pending = callback
        ask(Browser.url, permissions.joinToString { it.substringAfterLast('.') }) {
            if (it) activity.requestPermissions(permissions, 1) else result(intArrayOf())
        }
    }
    fun result(grants: IntArray) {
        val cb = pending ?: return
        pending = null
        if (grants.isNotEmpty() && grants.all { it == PackageManager.PERMISSION_GRANTED }) cb.grant() else cb.reject()
    }
    override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int> {
        val type = when (perm.permission) {
            PermissionDelegate.PERMISSION_GEOLOCATION -> "定位"
            PermissionDelegate.PERMISSION_STORAGE_ACCESS -> "跨站存储"
            PermissionDelegate.PERMISSION_LOCAL_NETWORK_ACCESS -> "局域网"
            PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS -> "本机网络"
            else -> return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
        }
        val result = GeckoResult<Int>()
        ask(perm.uri, type) { result.complete(if (it) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY) }
        return result
    }
    override fun onMediaPermissionRequest(session: GeckoSession, uri: String, video: Array<out MediaSource>?,
                                          audio: Array<out MediaSource>?, callback: MediaCallback) {
        val sources = listOfNotNull(video?.let { "相机" }, audio?.let { "麦克风" })
        ask(uri, sources.joinToString("和")) {
            if (it) callback.grant(video?.firstOrNull(), audio?.firstOrNull()) else callback.reject()
        }
    }
}
