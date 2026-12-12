package com.obot.app.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.app.NotificationManager
import android.provider.Settings
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.obot.app.R
import com.obot.app.agent.AgentConfig
import com.obot.app.agent.InMemorySecretStore
import com.obot.app.agent.LocalAgentStore
import com.obot.app.agent.PeripheralStatusSnapshot
import com.obot.app.agent.StandaloneAgentHost
import com.obot.app.agent.VlmProfile
import com.obot.app.agent.VlmTemplate
import com.obot.app.api.OpenApiServiceHost
import com.obot.app.bridge.ControlTransport
import com.obot.app.service.AccessibilitySnapshot
import com.google.android.material.switchmaterial.SwitchMaterial
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BridgeHomeUiTest {
    private val secrets = InMemorySecretStore()

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("local_agent", Context.MODE_PRIVATE).edit().clear().commit()
        BridgeHomeActivity.secretStoreFactory = { secrets }
        BridgeHomeActivity.accessibilitySnapshotProvider = {
            AccessibilitySnapshot(
                serviceBound = true,
                enabledServices = "com.obot.app/.service.ObotAccessibilityService",
                hasWriteSecureSettings = true,
                notificationsEnabled = true,
            )
        }
        StandaloneAgentHost.resetForTest()
    }

    @After
    fun tearDown() {
        BridgeHomeActivity.clearTestOverrides()
        StandaloneAgentHost.resetForTest()
        OpenApiServiceHost.resetForTest()
    }

    private fun app() = RuntimeEnvironment.getApplication()

    private fun store() = LocalAgentStore(app(), secrets)

    private fun launch(): AppCompatActivity {
        val controller = Robolectric.buildActivity(BridgeHomeActivity::class.java).setup()
        activities += controller.get()
        return controller.get()
    }

    private val activities = mutableListOf<AppCompatActivity>()

    @After
    fun finishActivities() {
        activities.forEach { activity -> runCatching { activity.finish() } }
        activities.clear()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun await(predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < deadline) {
            idle()
            if (predicate()) return
            Thread.sleep(20)
        }
        assertTrue("等待条件超时", predicate())
    }

    private fun allViews(root: View): List<View> {
        val views = mutableListOf<View>()
        fun visit(view: View) {
            views += view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(root)
        return views
    }

    @Test
    fun `bridge home shows settings entry that opens full settings`() {
        val activity = launch()
        idle()
        val settingsEntry = activity.findViewById<Button>(R.id.btnBridgeSettings)
        assertEquals(View.VISIBLE, settingsEntry.visibility)
        settingsEntry.performClick()
        idle()
        val intent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(
            com.obot.app.ui.AgentSettingsActivity::class.java.name,
            intent.component?.className,
        )
    }

    @Test
    fun `accessibility service label matches the app name`() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(
            context.getString(R.string.app_name),
            context.getString(R.string.accessibility_service_label),
        )
    }

    @Test
    fun `bound accessibility renders a completed disabled action that opens nothing`() {
        val activity = launch()
        idle()
        val action = activity.findViewById<Button>(R.id.btnBridgeAccessibilityAction)
        assertEquals("已开启", action.text.toString())
        assertFalse(action.isEnabled)
        action.performClick()
        assertEquals(null, shadowOf(activity as AppCompatActivity).nextStartedActivity)
    }

    @Test
    fun `unregistered accessibility guidance names both system page labels`() {
        BridgeHomeActivity.accessibilitySnapshotProvider = {
            AccessibilitySnapshot(
                serviceBound = false,
                enabledServices = "",
                hasWriteSecureSettings = false,
                notificationsEnabled = true,
            )
        }
        val activity = launch()
        idle()
        val status = activity.findViewById<TextView>(R.id.tvBridgeAccessibilityStatus).text.toString()
        assertTrue(status.contains("辅助功能/无障碍"))
        assertTrue(status.endsWith("欧宝"))
        assertFalse(status.contains("画面采集"))
        assertEquals(
            "去开启",
            activity.findViewById<Button>(R.id.btnBridgeAccessibilityAction).text.toString(),
        )
    }

    @Test
    fun `bridge home shows identity readiness control and hard stop without chat or vlm entry`() {
        // t0179 前置就绪态：蓝牙开启且绑板权限齐备时才展示扫码/选板入口。
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true)
        shadowOf(app()).grantPermissions(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
        val activity = launch()
        assertTrue(activity.findViewById<TextView>(R.id.tvBridgeLanUrl).text.toString().startsWith("http://"))
        val allTexts = allViews(activity.window.decorView)
            .filterIsInstance<TextView>()
            .map { it.text?.toString().orEmpty() }
        assertFalse("极简首屏不得展示随机 device_id", allTexts.any { it.contains("device_id:") })

        assertEquals(
            "已开启并绑定，取屏待命可用",
            activity.findViewById<TextView>(R.id.tvBridgeAccessibilityStatus).text.toString(),
        )
        // 保活两段的精确取值由 `keep alive status renders exact values in both directions` 双向锁定。
        assertEquals(
            "未连接：可扫码绑板或按信号强弱选择 AI Fei 设备",
            activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString(),
        )
        assertTrue(activity.findViewById<Button>(R.id.btnBridgeAccessibilityAction).text.isNotBlank())
        assertTrue(activity.findViewById<Button>(R.id.btnBridgeBatteryAction).text.isNotBlank())
        assertTrue(activity.findViewById<Button>(R.id.btnBridgeNotificationAction).text.isNotBlank())
        assertTrue(activity.findViewById<Button>(R.id.btnBridgeScanBoard).isShown)
        assertEquals(
            View.VISIBLE,
            activity.findViewById<View>(R.id.rowBridgePairingActions).visibility,
        )
        assertEquals(
            "未连接时不得出现固件升级入口",
            View.GONE,
            activity.findViewById<View>(R.id.btnBridgeFirmwareUpgrade).visibility,
        )

        assertFalse(activity.findViewById<SwitchMaterial>(R.id.swBridgeComputerControl).isChecked)
        assertEquals(
            "风险拦截已开启（risk_guard_enabled=true）：密码框、支付与高风险节点会停手交接。",
            activity.findViewById<TextView>(R.id.tvBridgeRiskGuardStatus).text.toString(),
        )
        assertTrue(activity.findViewById<Button>(R.id.btnBridgeHardStop).text.contains("急停"))

        val editTexts = allViews(activity.window.decorView)
            .filterIsInstance<EditText>()
            .map { it.id }
            .toSet()
        assertEquals(setOf(R.id.etBridgeDeviceName), editTexts)
        val texts = allViews(activity.window.decorView)
            .filterIsInstance<TextView>()
            .map { it.text?.toString().orEmpty() }
        assertFalse(texts.any { it.contains("大模型") || it.contains("VLM") || it.contains("唤醒词") })
        assertFalse(texts.any { it == "发送" || it.contains("输入任务") || it.contains("对话流") })
    }

    @Test
    fun `bluetooth preflight state prioritizes switch permission then location services`() {
        val scan = listOf(Manifest.permission.BLUETOOTH_SCAN)
        assertEquals(
            BluetoothPreflightState.BLUETOOTH_OFF,
            bluetoothPreflightState(
                connected = false,
                bluetoothEnabled = false,
                missingPermissions = scan,
                locationServicesEnabled = false,
            ),
        )
        assertEquals(
            BluetoothPreflightState.PERMISSION_MISSING,
            bluetoothPreflightState(
                connected = false,
                bluetoothEnabled = true,
                missingPermissions = scan,
                locationServicesEnabled = false,
            ),
        )
        assertEquals(
            BluetoothPreflightState.LOCATION_SERVICES_OFF,
            bluetoothPreflightState(
                connected = false,
                bluetoothEnabled = true,
                missingPermissions = emptyList(),
                locationServicesEnabled = false,
            ),
        )
        assertEquals(
            BluetoothPreflightState.READY,
            bluetoothPreflightState(
                connected = false,
                bluetoothEnabled = true,
                missingPermissions = emptyList(),
                locationServicesEnabled = true,
            ),
        )
        assertEquals(
            BluetoothPreflightState.READY,
            bluetoothPreflightState(
                connected = true,
                bluetoothEnabled = false,
                missingPermissions = scan,
                locationServicesEnabled = false,
            ),
        )
    }

    @Test
    fun `bridge home with bluetooth off shows settings entry instead of pairing actions`() {
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(false)
        val activity = launch()
        idle()

        val status = activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString()
        assertTrue(status.contains("蓝牙未开启"))
        val action = activity.findViewById<Button>(R.id.btnBridgeBluetoothAction)
        assertEquals(View.VISIBLE, action.visibility)
        assertEquals("去开启蓝牙", action.text.toString())
        assertEquals(
            View.GONE,
            activity.findViewById<View>(R.id.rowBridgePairingActions).visibility,
        )

        action.performClick()
        idle()
        val intent = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, intent?.action)
    }

    @Test
    fun `bridge home without nearby device permission shows authorize entry instead of pairing actions`() {
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true)
        val activity = launch()
        idle()

        val status = activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString()
        assertTrue(status.contains("缺蓝牙权限"))
        val action = activity.findViewById<Button>(R.id.btnBridgeBluetoothAction)
        assertEquals(View.VISIBLE, action.visibility)
        assertEquals("授权附近设备", action.text.toString())
        assertEquals(
            View.GONE,
            activity.findViewById<View>(R.id.rowBridgePairingActions).visibility,
        )

        action.performClick()
        idle()
        val requested = shadowOf(activity).lastRequestedPermission?.requestedPermissions?.toList().orEmpty()
        assertTrue(requested.contains(Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(requested.contains(Manifest.permission.BLUETOOTH_CONNECT))
    }

    @Test
    fun `bridge home with location services off shows location settings entry instead of pairing actions`() {
        shadowOf(BluetoothAdapter.getDefaultAdapter()).setEnabled(true)
        shadowOf(app()).grantPermissions(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
        BridgeHomeActivity.locationServicesEnabledProvider = { false }
        val activity = launch()
        idle()

        val status = activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString()
        assertTrue(status.contains("系统定位服务未开启"))
        val action = activity.findViewById<Button>(R.id.btnBridgeBluetoothAction)
        assertEquals(View.VISIBLE, action.visibility)
        assertEquals("去开启定位", action.text.toString())
        assertEquals(
            View.GONE,
            activity.findViewById<View>(R.id.rowBridgePairingActions).visibility,
        )

        action.performClick()
        idle()
        val intent = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_LOCATION_SOURCE_SETTINGS, intent?.action)
    }

    @Test
    fun `rename and computer control toggle persist without wiping vlm profiles`() {
        val profile = VlmProfile(
            id = "p1",
            displayName = "DeepSeek",
            template = VlmTemplate.DEEPSEEK_OFFICIAL,
            baseUrl = "https://api.deepseek.com/v1",
            apiKey = "secret-key",
            model = "deepseek-chat",
        )
        val seeded = AgentConfig(
            vlmProfiles = listOf(profile),
            activeVlmProfileId = profile.id,
            hidToken = "local-token",
            deviceName = "旧名字",
            apiPort = 18765,
        )
        store().saveConfig(seeded)
        val activity = launch()

        // 首屏必须回填持久化的设备名；分组已随 t0181 移除。
        assertEquals(
            "旧名字",
            activity.findViewById<EditText>(R.id.etBridgeDeviceName).text.toString(),
        )
        activity.findViewById<EditText>(R.id.etBridgeDeviceName).setText("桥-02")
        activity.findViewById<Button>(R.id.btnBridgeSaveIdentity).performClick()
        await { store().loadConfig().deviceName == "桥-02" }

        activity.findViewById<SwitchMaterial>(R.id.swBridgeComputerControl).performClick()
        await { store().loadConfig().apiEnabled }
        idle()

        val saved = store().loadConfig()
        assertEquals(listOf(profile), saved.vlmProfiles)
        assertEquals(profile.id, saved.activeVlmProfileId)
        assertEquals("local-token", saved.hidToken)
        assertEquals(18765, saved.apiPort)
        assertTrue(activity.findViewById<TextView>(R.id.tvBridgeLanUrl).text.toString().contains("18765"))
        assertTrue(activity.findViewById<TextView>(R.id.tvBridgeLanState).text.contains("已开启"))
    }

    @Test
    fun `hard stop button reports released state`() {
        val activity = launch()
        activity.findViewById<Button>(R.id.btnBridgeHardStop).performClick()
        idle()
        assertTrue(activity.findViewById<TextView>(R.id.tvBridgeActionStatus).text.contains("硬急停"))
    }

    @Test
    fun `keep alive status renders exact values in both directions`() {
        val power = app().getSystemService(PowerManager::class.java)
        val notifications = app().getSystemService(NotificationManager::class.java)
        shadowOf(power).setIgnoringBatteryOptimizations(app().packageName, true)
        shadowOf(notifications).setNotificationsEnabled(true)
        val whitelisted = launch()
        assertEquals(
            "电池优化：已加入白名单 ｜ 通知：已允许",
            whitelisted.findViewById<TextView>(R.id.tvBridgeKeepAliveStatus).text.toString(),
        )
        whitelisted.finish()

        shadowOf(power).setIgnoringBatteryOptimizations(app().packageName, false)
        shadowOf(notifications).setNotificationsEnabled(false)
        val cold = launch()
        assertEquals(
            "电池优化：未加入白名单 ｜ 通知：未允许",
            cold.findViewById<TextView>(R.id.tvBridgeKeepAliveStatus).text.toString(),
        )
    }

    @Test
    fun `cold start panel shows bonded board id when disconnected`() {
        shadowOf(app()).grantPermissions(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
        )
        val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
        shadowOf(adapter).setEnabled(true)
        val bonded = adapter.getRemoteDevice("AA:BB:CC:DD:EE:FF")
        shadowOf(bonded).setName("AI Fei-112233")
        shadowOf(adapter).setBondedDevices(setOf(bonded))
        val activity = launch()
        idle()
        val status = activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString()
        assertTrue("冷启已绑未连须回读已绑板号，实际=$status", status.contains("已绑板 AI Fei-112233"))
    }

    @Test
    fun `connected usb peripheral shows wired summary and firmware upgrade only`() {
        StandaloneAgentHost.installTestPeripheralSnapshot(
            PeripheralStatusSnapshot(
                connected = true,
                transport = ControlTransport.USB_CDC,
                linkSummary = "USB CDC /dev/tty.usbmodem1101",
                boardId = "AI Fei-84C7BB",
            ),
        )
        val activity = launch()

        assertEquals(
            "USB 有线直连 · AI Fei-84C7BB",
            activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString(),
        )
        assertEquals(
            View.VISIBLE,
            activity.findViewById<View>(R.id.btnBridgeFirmwareUpgrade).visibility,
        )
        assertEquals(
            View.GONE,
            activity.findViewById<View>(R.id.rowBridgePairingActions).visibility,
        )
    }

    @Test
    fun `connected ble peripheral shows broadcast name tail and firmware upgrade only`() {
        val snapshot = PeripheralStatusSnapshot(
            connected = true,
            transport = ControlTransport.BLE_GATT,
            linkSummary = "RSSI -51 dBm",
            deviceName = "AI Fei-3F2A",
        )
        StandaloneAgentHost.installTestPeripheralSnapshot(snapshot)
        val activity = launch()

        assertEquals(
            "蓝牙已连接 · 3F2A · 板广播名 AI Fei-3F2A",
            activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString(),
        )
        assertEquals(
            View.VISIBLE,
            activity.findViewById<View>(R.id.btnBridgeFirmwareUpgrade).visibility,
        )
        assertEquals(
            View.GONE,
            activity.findViewById<View>(R.id.rowBridgePairingActions).visibility,
        )

        // 设备名为空时由 board_id 回退展示板号。
        StandaloneAgentHost.installTestPeripheralSnapshot(
            snapshot.copy(deviceName = "", boardId = "AI Fei-9F8E7D"),
        )
        idle()
        assertEquals(
            "蓝牙已连接 · 9F8E7D · 板广播名 AI Fei-9F8E7D",
            activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString(),
        )

        // 尾号超长（>12）或没有分隔符时回退完整广播名，不得截出半个标识。
        StandaloneAgentHost.installTestPeripheralSnapshot(
            snapshot.copy(deviceName = "AI Fei-ABCDEFGHIJKLMN"),
        )
        idle()
        assertEquals(
            "蓝牙已连接 · AI Fei-ABCDEFGHIJKLMN · 板广播名 AI Fei-ABCDEFGHIJKLMN",
            activity.findViewById<TextView>(R.id.tvBridgePeripheralStatus).text.toString(),
        )
    }

    @Test
    fun `risk guard status reflects both persisted branches`() {
        store().saveConfig(AgentConfig(riskGuardEnabled = false))
        val closed = launch()
        assertEquals(
            "风险拦截已关闭（risk_guard_enabled=false）：仅保留锁屏禁触控底线。",
            closed.findViewById<TextView>(R.id.tvBridgeRiskGuardStatus).text.toString(),
        )
        closed.finish()

        store().saveConfig(AgentConfig(riskGuardEnabled = true))
        val opened = launch()
        assertEquals(
            "风险拦截已开启（risk_guard_enabled=true）：密码框、支付与高风险节点会停手交接。",
            opened.findViewById<TextView>(R.id.tvBridgeRiskGuardStatus).text.toString(),
        )
    }
}
