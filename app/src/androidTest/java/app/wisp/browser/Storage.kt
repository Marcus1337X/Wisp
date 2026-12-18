package app.wisp.browser

import java.util.UUID
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue

private fun JSONObject.value(name: String): Any? = opt(name).let {
    if (it == JSONObject.NULL) null else it
}

private fun assertStorageValue(data: JSONObject, key: String, expected: String?) {
    val actual = data.value(key)
    assertEquals("$key expected=$expected actual=$actual report=$data", expected, actual)
}

private fun assertStorageFailureIsReal(data: JSONObject, key: String) {
    val failure = data.optJSONObject("failures")?.optString(key)
    assertTrue("$key rejection must include its real reason, report=$data", !failure.isNullOrBlank())
}

fun storageRoute(path: String): String? = when (path.substringBefore('?')) {
    "/storage-worker.js" -> InstrumentationRegistry.getInstrumentation().context.assets
        .open("storage-worker.js")
        .bufferedReader().use { it.readText() }
    else -> null
}

private fun assertOptionalStorage(data: JSONObject, key: String, expected: Any?) {
    val actual = data.value(key)
    when {
        actual == expected -> Unit
        actual == "unsupported" -> Unit
        actual == null -> assertStorageFailureIsReal(data, key)
        else -> throw AssertionError("$key expected=$expected, unsupported, or a recorded rejection, actual=$actual report=$data")
    }
}

private fun Acceptance.openStorage(mode: String, token: String) {
    navigate("/storage?mode=$mode&token=$token")
    waitText("STORAGE_${mode.uppercase()}_OK")
}

private fun JSONObject.assertPrivateWrite(token: String) {
    assertStorageValue(this, "cookie", token)
    assertStorageValue(this, "localStorage", token)
    assertOptionalStorage(this, "sessionStorage", token)
    assertOptionalStorage(this, "indexedDB", token)
    assertOptionalStorage(this, "cacheStorage", token)
    assertOptionalStorage(this, "serviceWorker", true)
}

private fun JSONObject.assertEmptyStorage() {
    assertStorageValue(this, "cookie", null)
    assertStorageValue(this, "localStorage", null)
    assertOptionalStorage(this, "sessionStorage", null)
    assertOptionalStorage(this, "indexedDB", null)
    assertOptionalStorage(this, "cacheStorage", null)
    assertFalse("cached data remained: $this", optBoolean("cacheExists"))
    val worker = value("serviceWorker")
    assertTrue("serviceWorker expected false or unsupported, actual=$worker report=$this", worker == false || worker == "unsupported")
}

private fun JSONObject.isDenied(key: String): Boolean =
    !optJSONObject("failures")?.optString(key).isNullOrBlank()

fun Acceptance.storageTest() {
    val contextA = UUID.randomUUID().toString()
    val tokenA = "wisp-a-${UUID.randomUUID()}"
    val contextB = UUID.randomUUID().toString()
    val tokenB = "wisp-b-${UUID.randomUUID()}"

    start("context" to contextA)
    openStorage("write", tokenA)
    val aWrite = report("/storage")
    aWrite.assertPrivateWrite(tokenA)
    val privateSessionStorageDenied = aWrite.isDenied("sessionStorage")
    val privateIndexedDbDenied = aWrite.isDenied("indexedDB")
    openStorage("read", tokenA)
    val aRead = report("/storage")
    aRead.assertPrivateRead(tokenA, privateSessionStorageDenied, privateIndexedDbDenied)
    assertEquals("Cookie header for A request, report=$aRead", tokenA, aRead.optString("requestCookie").substringAfter("wisp-storage-probe=", "").substringBefore(';'))
    refresh()
    waitText("STORAGE_READ_OK")
    report("/storage").assertPrivateRead(tokenA, privateSessionStorageDenied, privateIndexedDbDenied)
    destroy()

    // Reopening the same context after successful cleanup checks deletion independently of isolation.
    start("context" to contextA)
    openStorage("read", tokenA)
    report("/storage").assertEmptyStorage()
    destroy()

    // A different context starts empty while using the same origin and server.
    assertNotEquals("M03 contexts must be independent", contextA, contextB)
    start("context" to contextB)
    openStorage("read", tokenB)
    report("/storage").assertEmptyStorage()
    openStorage("write", tokenB)
    val bWrite = report("/storage")
    bWrite.assertPrivateWrite(tokenB)
    if (privateSessionStorageDenied || privateIndexedDbDenied) {
        destroy()
        val normalToken = "wisp-normal-${UUID.randomUUID()}"
        start("context" to UUID.randomUUID().toString(), "normal" to true)
        openStorage("write", normalToken)
        val normal = report("/storage")
        assertStorageValue(normal, "cookie", normalToken)
        assertStorageValue(normal, "localStorage", normalToken)
        if (privateSessionStorageDenied) assertStorageValue(normal, "sessionStorage", normalToken)
        if (privateIndexedDbDenied) assertStorageValue(normal, "indexedDB", normalToken)
    }
    destroy()
}

private fun JSONObject.assertPrivateRead(token: String, sessionDenied: Boolean, indexedDbDenied: Boolean) {
    assertStorageValue(this, "cookie", token)
    assertStorageValue(this, "localStorage", token)
    if (sessionDenied) assertStorageFailureIsReal(this, "sessionStorage")
    else assertStorageValue(this, "sessionStorage", token)
    if (indexedDbDenied) assertStorageFailureIsReal(this, "indexedDB")
    else assertStorageValue(this, "indexedDB", token)
}

fun Acceptance.recoveryTest() {
    val context = UUID.randomUUID().toString()
    val token = "wisp-recovery-${UUID.randomUUID()}"

    start("context" to context)
    openStorage("write", token)
    report("/storage").assertPrivateWrite(token)
    command("crash")
    assertTrue("M08 crash must leave cleanup pending", dirty())

    home()
    start("context" to context)
    val recovery = info()
    assertTrue("M08 next environment must report cleanup recovery, info=$recovery", recovery.optBoolean("recovered"))
    assertTrue("M08 new environment should have pending cleanup on exit", dirty())
    openStorage("read", token)
    report("/storage").assertEmptyStorage()
    destroy()

    val failedContext = UUID.randomUUID().toString()
    start("context" to failedContext, "failClear" to true)
    openStorage("write", token)
    report("/storage").assertPrivateWrite(token)
    command("destroy")
    waitText("清理失败")
    val locked = info()
    assertTrue("M08 failed cleanup must lock navigation, info=$locked", locked.optBoolean("locked"))
    assertFalse("M08 failed cleanup must close the session, info=$locked", locked.optBoolean("open"))
    command("retry")
    home()
    assertFalse("M08 successful retry must clear the pending marker", dirty())
}
