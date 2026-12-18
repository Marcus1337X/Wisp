package app.wisp.browser

import android.Manifest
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
        activity.sheet("允许使用$type？", "${site.scheme}://${site.authority}", "允许", "拒绝", decide = respond)
    }
    override fun onAndroidPermissionsRequest(session: GeckoSession, permissions: Array<out String>?, callback: Callback) {
        if (permissions.isNullOrEmpty() || pending != null) return callback.reject()
        val blocked = Browser.preferences
        if ((Option.CAMERA in blocked && Manifest.permission.CAMERA in permissions) ||
            (Option.MIC in blocked && Manifest.permission.RECORD_AUDIO in permissions) ||
            (Option.LOCATION in blocked && permissions.any { it == Manifest.permission.ACCESS_COARSE_LOCATION ||
                it == Manifest.permission.ACCESS_FINE_LOCATION })) return callback.reject()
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
        if (perm.permission == PermissionDelegate.PERMISSION_GEOLOCATION && Option.LOCATION in Browser.preferences)
            return GeckoResult.fromValue(ContentPermission.VALUE_DENY)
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
        if ((video != null && Option.CAMERA in Browser.preferences) ||
            (audio != null && Option.MIC in Browser.preferences)) return callback.reject()
        val sources = listOfNotNull(video?.let { "相机" }, audio?.let { "麦克风" })
        ask(uri, sources.joinToString("和")) {
            if (it) callback.grant(video?.firstOrNull(), audio?.firstOrNull()) else callback.reject()
        }
    }
}
