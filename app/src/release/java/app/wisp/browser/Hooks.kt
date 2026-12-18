package app.wisp.browser

import android.os.*
import org.mozilla.geckoview.ContentBlocking

object Hooks {
    fun options() = Bundle()
    fun receive(message: Message) {}
    fun choose(options: Bundle, profiles: List<Profile>) = app.wisp.browser.choose(profiles)
    fun contextId(options: Bundle): String? = null
    fun isPrivate(options: Bundle) = true
    fun protection(options: Bundle, builder: ContentBlocking.Settings.Builder) {}
    fun fail() = false
}
