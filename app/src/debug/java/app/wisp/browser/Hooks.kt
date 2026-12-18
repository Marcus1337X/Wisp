package app.wisp.browser

import android.os.*
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking

object Hooks {
    var next = Bundle()
    private var inject = false
    fun options() = next.also { next = Bundle() }
    fun choose(options: Bundle, profiles: List<Profile>): Choice {
        val random = app.wisp.browser.choose(profiles)
        val profile = when (val id = options.getString("profile")) {
            null -> random.profile
            // Keep the original GeckoView measurements available only to explicit debug tests.
            "1080x2400_420", "1080x2400_450", "1080x2404_390",
            "1080x2408_450", "1080x2424_420", "1080x2520_450" -> {
                val (width, height, dpi) = id.split("x", "_").map(String::toInt)
                Profile(id, width, height, dpi, dpi / 160f)
            }
            else -> profiles.single { it.id == id }
        }
        return Choice(profile, options.getBoolean("dark", random.dark), options.getFloat("scale", random.scale))
    }
    fun contextId(options: Bundle) = options.getString("context")
    fun isPrivate(options: Bundle): Boolean {
        inject = options.getBoolean("failClear")
        return !options.getBoolean("normal")
    }
    fun protection(options: Bundle, builder: ContentBlocking.Settings.Builder) {
        if (options.containsKey("strip")) builder.queryParameterStrippingStripList("gv_track")
            .queryParameterStrippingPrivateBrowsingEnabled(options.getBoolean("strip"))
    }
    fun fail() = inject.also { inject = false }

    fun receive(message: Message) {
        val a = Browser.activity ?: return
        when (message.data.getString("command")) {
            "crash" -> android.os.Process.killProcess(android.os.Process.myPid())
            "destroy" -> Browser.destroy()
            "retry" -> if (Browser.error) Browser.clear()
            "recreate" -> a.recreate()
            "info" -> with(Browser) {
                val settings = runtime.settings
                val cb = settings.contentBlocking
                val json = JSONObject().put("pid", android.os.Process.myPid()).put("context", id)
                    .put("instance", System.identityHashCode(a)).put("recovered", recovered)
                    .put("locked", locked).put("open", sessionOpen).put("url", url).put("title", title)
                    .put("dpi", settings.displayDpiOverride).put("choice", choice.toString())
                    .put("private", session.settings.usePrivateMode).put("tracking", session.settings.useTrackingProtection)
                    .put("strict", cb.enhancedTrackingProtectionLevel == ContentBlocking.EtpLevel.STRICT &&
                        cb.enhancedTrackingProtectionCategory == ContentBlocking.EtpCategory.STRICT &&
                        cb.antiTrackingCategories == ContentBlocking.AntiTracking.STRICT)
                    .put("isolated", cb.cookieBehaviorPrivateMode == COOKIES).put("blocked", blocked)
                    .put("region", a.regionText())
                message.replyTo.send(Message.obtain().apply { data = Bundle().apply { putString("json", json.toString()) } })
            }
        }
    }
}
