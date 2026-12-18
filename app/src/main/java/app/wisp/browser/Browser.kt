package app.wisp.browser

import android.os.*
import org.mozilla.geckoview.*
import java.io.File
import java.util.UUID

const val COOKIES = ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS

object Browser {
    lateinit var runtime: GeckoRuntime
    lateinit var session: GeckoSession
    lateinit var choice: Choice
    lateinit var id: String
    var activity: BrowserActivity? = null
    var recovered = false
    var locked = true
    var error = false
    var open = false
    var pendingInput: String? = null
    var url = ""
    var title = ""
    var back = false
    var forward = false
    var blocked = 0
    val history = linkedMapOf<String, String>()
    var preferences = emptySet<Option>()
        private set
    private var recovery = false
    private val handler = Handler(Looper.getMainLooper())
    private var attempt = 0
    private val timeout = Runnable { failed() }

    fun attach(a: BrowserActivity) {
        activity = a
        if (::runtime.isInitialized) {
            a.render()
            return
        }
        val options = a.intent.extras!!
        preferences = Option.entries.filter { options.getBoolean(it.name) }.toSet()
        val profiles = a.profiles()
        choice = Hooks.choose(options, profiles)
        id = Hooks.contextId(options) ?: UUID.randomUUID().toString()
        recovery = a.marker.exists()
        if (!recovery) check(a.marker.createNewFile())
        val protection = ContentBlocking.Settings.Builder()
            .antiTracking(ContentBlocking.AntiTracking.STRICT)
            .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
            .enhancedTrackingProtectionCategory(ContentBlocking.EtpCategory.STRICT)
            .cookieBehaviorPrivateMode(preferences.cookies())
            .queryParameterStrippingPrivateBrowsingEnabled(true)
        Hooks.protection(options, protection)
        // Gecko 162 defaults to full-page zoom (1). Use text-only zoom (2) so
        // fontSizeFactor changes layout without changing screen size or DPR.
        val config = File(a.noBackupFilesDir, "text-zoom.yaml")
        config.writeText("prefs:\n  browser.display.os-zoom-behavior: 2\n")
        // GeckoView appends LocaleList.getDefault() to Accept-Language. Limit
        // that list to this environment in the dedicated browser process.
        val requested = options.getStringArray("languages")!!
        LocaleList.setDefault(LocaleList.forLanguageTags(requested.joinToString(",")))
        val settings = GeckoRuntimeSettings.Builder()
            .configFilePath(config.absolutePath)
            .allowInsecureConnections(preferences.https())
            .forceUserScalableEnabled(Option.ZOOM in preferences)
            .contentBlocking(protection.build())
            .locales(requested)
            .loginAutofillEnabled(false).remoteDebuggingEnabled(false).consoleOutput(false)
        // GeckoThread forwards these extras to content processes before JS starts.
        options.getString("zone")?.let { zone ->
            settings.extras(Bundle().apply { putString("env0", "TZ=$zone") })
        }
        choice.profile?.let {
            settings.screenSizeOverride(it.width, it.height).displayDensityOverride(it.density)
                .displayDpiOverride(it.dpi)
        }
        // GeckoView 162's settings copy constructor omits the scheme and font factor.
        val configured = settings.build()
            .setAutomaticFontSizeAdjustment(false)
            .setFontSizeFactor(choice.scale)
            .setPreferredColorScheme(if (choice.dark) GeckoRuntimeSettings.COLOR_SCHEME_DARK
                                      else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT)
        runtime = GeckoRuntime.create(a.applicationContext, configured)
        runtime.delegate = GeckoRuntime.Delegate {
            activity?.finish()
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        session = GeckoSession(GeckoSessionSettings.Builder().contextId(id)
            .usePrivateMode(Hooks.isPrivate(options)).useTrackingProtection(true)
            .build())
        session.settings.applyOptions(preferences)
        session.contentBlockingDelegate = object : ContentBlocking.Delegate {
            override fun onContentBlocked(s: GeckoSession, event: ContentBlocking.BlockEvent) { blocked++ }
        }
        if (recovery) clear() else begin()
    }

    fun configure(selected: Set<Option>) {
        if (locked) return
        val changed = Option.entries.filter { (it in preferences) != (it in selected) }
        preferences = selected
        activity?.updateScreenProtection()
        if (Option.HTTPS in changed) runtime.settings.setAllowInsecureConnections(selected.https())
        if (Option.BLOCK_COOKIES in changed) runtime.settings.contentBlocking.cookieBehaviorPrivateMode = selected.cookies()
        if (Option.ZOOM in changed) runtime.settings.setForceUserScalableEnabled(Option.ZOOM in selected)
        session.settings.applyOptions(selected)
        if (url.isNotEmpty() && changed.any { it in listOf(Option.HTTPS, Option.BLOCK_COOKIES,
                Option.ZOOM, Option.NO_JS, Option.DESKTOP) }) session.reload()
    }

    private fun begin() {
        session.open(runtime)
        open = true
        locked = false
        activity?.render()
    }

    fun destroy() {
        if (locked) return
        locked = true
        history.clear()
        session.stop()
        activity?.view?.releaseSession()
        session.close()
        open = false
        runtime.storageController.clearDataForSessionContext(id)
        clear()
    }

    private fun failed() {
        attempt++
        handler.removeCallbacks(timeout)
        error = true
        activity?.render()
    }

    fun clear() {
        error = false
        activity?.render()
        val current = ++attempt
        handler.postDelayed(timeout, 25000)
        if (Hooks.fail()) return failed()
        runtime.storageController.clearData(StorageController.ClearFlags.ALL).accept({
            if (current == attempt) {
                handler.removeCallbacks(timeout)
                if (recovery) {
                    recovery = false
                    recovered = true
                    begin()
                } else if (activity?.marker?.delete() == true) runtime.shutdown()
                else failed()
            }
        }, { if (current == attempt) failed() })
    }
}
