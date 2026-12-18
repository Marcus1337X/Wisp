package app.wisp.browser

import android.app.Service
import android.content.Intent
import android.os.*
import android.system.ErrnoException
import android.system.OsConstants
import org.json.JSONObject

internal const val PREPARE = 1
internal const val READY = 2
internal const val SAVE = 3
internal const val SAVED = 4
internal const val CLOSE = 5
internal const val CLEANUP_FAILED = 6
internal const val SAVE_FAILED = 7

// Session state can exceed the Binder transaction limit. Transfer an anonymous
// read-only memory handle, never a file, URL, or session in an Activity intent.
class BrowserService : Service() {
    private var client: Messenger? = null

    private fun reply(action: Int, saved: SharedMemory? = null) {
        try {
            client?.send(Message.obtain().apply {
                what = action
                if (saved != null) data = Bundle().apply { putParcelable("saved", saved) }
            })
        } catch (_: DeadObjectException) {
            stopBrowser()
        }
    }

    private fun save() {
        val state = Browser.state?.takeIf {
            it.isNotEmpty() && it.currentIndex in it.indices && it[it.currentIndex].uri == Browser.url
        }
        val bytes = JSONObject().put("url", Browser.url)
            .put("history", JSONObject(Browser.history))
            .put("state", state?.toString()).toString().toByteArray()
        try {
            SharedMemory.create("wisp", bytes.size).use { memory ->
                val buffer = memory.mapReadWrite()
                try { buffer.put(bytes) } finally { SharedMemory.unmap(buffer) }
                if (memory.setProtect(OsConstants.PROT_READ)) reply(SAVED, memory) else reply(SAVE_FAILED)
            }
        } catch (_: ErrnoException) { reply(SAVE_FAILED) }
    }

    private fun prepare(data: Bundle) {
        data.getParcelable<SharedMemory>("saved")?.use { memory ->
            val bytes = ByteArray(memory.size)
            val buffer = memory.mapReadOnly()
            try { buffer.get(bytes) } finally { SharedMemory.unmap(buffer) }
            val snapshot = JSONObject(String(bytes, Charsets.UTF_8))
            val history = snapshot.getJSONObject("history")
            for (key in history.keys()) Browser.history[key] = history.getString(key)
            Browser.url = snapshot.getString("url")
            Browser.restore = snapshot.optString("state")
        }
        Browser.pendingInput = data.getString("input")
        reply(READY)
    }

    override fun onBind(intent: Intent): IBinder = Messenger(Handler(mainLooper) { msg ->
        when (msg.what) {
            PREPARE -> {
                client = msg.replyTo
                Browser.cleanupFailed = { reply(CLEANUP_FAILED) }
                prepare(msg.data)
            }
            SAVE -> if (Browser.locked) reply(SAVE_FAILED) else save()
            CLOSE -> if (Browser.error) Browser.clear() else Browser.destroy()
            else -> Hooks.receive(msg)
        }
        true
    }).binder

    private fun stopBrowser() {
        if (Browser.sessionOpen) Browser.destroy() else android.os.Process.killProcess(android.os.Process.myPid())
    }

    override fun onUnbind(intent: Intent): Boolean {
        stopBrowser()
        return false
    }
}
