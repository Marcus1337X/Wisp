package app.wisp.browser

import android.Manifest
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Exercises browser permission prompts and a real, loopback WebRTC data channel. */
fun Acceptance.mediaTest() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val permissions = listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
        )
        permissions.forEach { permission ->
            instrumentation.uiAutomation.grantRuntimePermission("app.wisp.browser", permission)
        }

        val acceptance = this
        try {
            acceptance.start()
            acceptance.navigate("/permissions")

            acceptance.click("请求定位")
            acceptance.click("拒绝")
            acceptance.waitText("定位：拒绝")
            val location = acceptance.report("/permissions")
            assertTrue("M07 定位应收到拒绝，实际为 $location", location.getString("result").startsWith("拒绝"))

            acceptance.click("请求相机")
            acceptance.click("拒绝")
            acceptance.waitText("相机：拒绝")
            val deniedCamera = acceptance.report("/permissions")
            assertTrue("M07 相机应收到拒绝，实际为 $deniedCamera", deniedCamera.getString("result").startsWith("拒绝"))
            assertEquals("M07 拒绝后不得有活动媒体轨道，实际为 $deniedCamera", 0, deniedCamera.getInt("activeTracks"))

            acceptance.click("请求麦克风")
            acceptance.click("拒绝")
            acceptance.waitText("麦克风：拒绝")
            val deniedMicrophone = acceptance.report("/permissions")
            assertTrue("M07 麦克风应收到拒绝，实际为 $deniedMicrophone", deniedMicrophone.getString("result").startsWith("拒绝"))
            assertEquals("M07 拒绝后不得有活动媒体轨道，实际为 $deniedMicrophone", 0, deniedMicrophone.getInt("activeTracks"))

            acceptance.click("请求相机")
            acceptance.click("允许")
            acceptance.waitText("相机：已启动 live")
            val camera = acceptance.report("/permissions")
            assertTrue("M07 相机轨道应真实运行，实际为 $camera", camera.getString("result").contains("已启动 live"))
            assertEquals("M07 应只有一条活动视频轨道，实际为 $camera", 1, camera.getInt("activeTracks"))

            acceptance.click("停止媒体")
            acceptance.waitText("媒体：已停止 ended")
            val stopped = acceptance.report("/permissions")
            assertTrue("M07 媒体轨道应结束，实际为 $stopped", stopped.getString("result").contains("ended"))

            acceptance.destroy()
            acceptance.start()
            acceptance.navigate("/permissions")
            acceptance.click("请求相机")
            // With the same origin and Android permission already granted, reaching
            // this site decision proves the old browser environment's grant was cleared.
            acceptance.click("允许")
            acceptance.waitText("相机：已启动 live")
            val cameraAgain = acceptance.report("/permissions")
            assertTrue("M07 新环境授权后应能启用相机，实际为 $cameraAgain", cameraAgain.getString("result").contains("已启动 live"))

            acceptance.destroy()
            acceptance.start()
            acceptance.navigate("/rtc")
            acceptance.click("运行本地连接")
            acceptance.waitText("RTC_OK")
            val rtc = acceptance.report("/rtc")
            val result = rtc.getString("result")
            assertTrue("M07 WebRTC DataChannel 应收到匹配回执，实际为 $rtc", result.startsWith("RTC_OK ACK:"))
            assertTrue("M07 WebRTC 回执应包含本次随机消息，实际为 $rtc", result.removePrefix("RTC_OK ACK:").isNotBlank())
        } finally {
            acceptance.destroy()
        }
}
