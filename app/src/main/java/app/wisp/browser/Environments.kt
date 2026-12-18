package app.wisp.browser

import android.app.Activity
import android.content.*
import android.os.*
import android.widget.Toast
import java.util.Locale
import java.util.UUID
import kotlin.concurrent.thread

class Environment(val number: Int, val region: Region, val choice: Choice, val options: Bundle) {
    val label = String.format(Locale.ROOT, "%02d", number)
    var saved: SharedMemory? = null
}

// The main process owns only in-memory entries. A switch waits for the previous
// Gecko runtime to finish clearing and exit before opening the next one.
object Environments {
    val entries = mutableListOf<Environment>()
    var selected: Environment? = null
        private set
    private var nextNumber = 1
    private var active: Environment? = null
    private var switchingTo: Environment? = null
    var busyText: String? = null
        private set
    val busy get() = busyText != null
    var home: MainActivity? = null
    var manager: EnvironmentActivity? = null
    var remote: Messenger? = null
        private set
    private var showBrowser = false
    private var input: String? = null
    private lateinit var app: Context

    private fun status(message: String?) {
        busyText = message
        home?.render()
        manager?.render()
    }

    fun create(owner: Activity, enter: Boolean) {
        if (busy) return
        app = owner.applicationContext
        val options = Hooks.options()
        val endpoint = options.getString("endpoint") ?: REGION_ENDPOINT
        status("正在创建…")
        thread {
            val region = lookupRegion(endpoint)
            val profiles = app.profiles()
            Handler(Looper.getMainLooper()).post {
                val problem = when {
                    region == null -> "出口 IP 查询失败，请重试"
                    region.country !in oneClickLanguages -> UNSUPPORTED_REGION
                    profiles.isEmpty() -> "显示配置不可用"
                    else -> null
                }
                if (problem != null) {
                    status(null)
                    (manager ?: home)?.let { it.sheet("无法新建环境", problem, "关闭") {} }
                    return@post
                }
                requireNotNull(region)
                val choice = Hooks.choose(options, profiles)
                val profile = requireNotNull(choice.profile)
                options.putString("country", region.country)
                options.putString("zone", region.zone)
                options.putStringArray("languages", locales(region.country))
                options.putString("contextId", Hooks.contextId(options) ?: UUID.randomUUID().toString())
                options.putString("profileId", profile.id)
                options.putInt("width", profile.width)
                options.putInt("height", profile.height)
                options.putInt("dpi", profile.dpi)
                options.putFloat("scale", choice.scale)
                options.putBoolean("dark", choice.dark)
                val env = Environment(nextNumber++, region, choice, options)
                entries.add(env)
                if (selected == null) selected = env
                status(null)
                if (enter) activate(env)
            }
        }
    }

    fun activate(env: Environment, query: String? = null) {
        if (busy || env !in entries) return
        input = query
        status("正在打开…")
        when {
            active === env -> prepare(env)
            active == null -> bind(env)
            else -> {
                switchingTo = env
                send(SAVE)
            }
        }
    }

    fun delete(env: Environment) {
        if (busy || env !in entries) return
        if (env === active) {
            status("正在清理…")
            send(CLOSE)
        } else {
            remove(env)
            status(null)
        }
    }

    private fun remove(env: Environment) {
        env.saved?.close()
        env.saved = null
        entries.remove(env)
        if (selected === env) selected = null
    }

    private fun bind(env: Environment) {
        active = env
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                remote = Messenger(binder)
                prepare(env)
            }

            override fun onServiceDisconnected(name: ComponentName) {
                app.unbindService(this)
                remote = null
                active = null
                showBrowser = false
                val next = switchingTo
                switchingTo = null
                val failed = app.marker.exists()
                if (next == null || env.saved == null || failed) remove(env)
                if (next != null && !failed) {
                    bind(next)
                } else {
                    input = null
                    status(null)
                    if (failed) Toast.makeText(app, "浏览进程已退出，下次打开时清理", Toast.LENGTH_LONG).show()
                }
            }
        }
        if (!app.bindService(Intent(app, BrowserService::class.java), connection, Context.BIND_AUTO_CREATE)) {
            active = null
            input = null
            status(null)
            Toast.makeText(app, "浏览进程启动失败", Toast.LENGTH_SHORT).show()
        }
    }

    private fun prepare(env: Environment) {
        send(PREPARE, Bundle().apply {
            putString("input", input)
            putParcelable("saved", env.saved)
        })
    }

    private fun send(action: Int, payload: Bundle = Bundle()) {
        val target = remote ?: return
        try {
            target.send(Message.obtain().apply {
                what = action
                data = payload
                replyTo = replies
            })
        } catch (_: DeadObjectException) {
            // onServiceDisconnected handles the process exit.
        }
    }

    private val replies = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val env = active ?: return@Handler true
        when (msg.what) {
            READY -> {
                selected = env
                env.saved?.close()
                env.saved = null
                showBrowser = true
                present()
            }
            SAVED -> {
                env.saved = requireNotNull(msg.data.getParcelable<SharedMemory>("saved"))
                send(CLOSE)
            }
            CLEANUP_FAILED -> {
                switchingTo = null
                input = null
                env.saved?.close()
                env.saved = null
                status(null)
                (manager ?: home)?.sheet("清理失败", "当前环境已锁定。", "重试", "关闭") {
                    if (it) delete(env)
                }
            }
            SAVE_FAILED -> {
                input = null
                switchingTo = null
                status(null)
                Toast.makeText(app, "无法保存当前网页，未切换环境", Toast.LENGTH_LONG).show()
            }
        }
        true
    })

    fun present() {
        val owner = home ?: return
        val env = active ?: return
        if (!showBrowser || !owner.resumed) return
        showBrowser = false
        val defaults = app.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        for (option in Option.entries) env.options.putBoolean(option.name, defaults.getBoolean(option.name, false))
        owner.openBrowser(env, input != null)
        input = null
        status(null)
    }
}
