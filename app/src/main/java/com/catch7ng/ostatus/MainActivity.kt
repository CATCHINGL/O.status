package com.catch7ng.ostatus

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

class MainActivity : SettingsPageActivity() {
    override val pageTitle = R.string.app_name
    override val showBackButton = false
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var permissions: PermissionRows
    private val shizukuReceived = Shizuku.OnBinderReceivedListener { runOnUiThread(::refreshPermissionStates) }
    private val shizukuDied = Shizuku.OnBinderDeadListener { runOnUiThread(::refreshPermissionStates) }
    private val shizukuAuthorized = Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread(::refreshPermissionStates) }

    override fun onStart() {
        super.onStart()
        Shizuku.addBinderReceivedListener(shizukuReceived)
        Shizuku.addBinderDeadListener(shizukuDied)
        Shizuku.addRequestPermissionResultListener(shizukuAuthorized)
    }

    override fun onStop() {
        Shizuku.removeBinderReceivedListener(shizukuReceived)
        Shizuku.removeBinderDeadListener(shizukuDied)
        Shizuku.removeRequestPermissionResultListener(shizukuAuthorized)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
        ensureOverlayStartedIfEnabled()
    }

    private fun ensureOverlayStartedIfEnabled() {
        // The main switch defaults to ON. If the user returns after granting
        // overlay permission, start the service immediately instead of
        // requiring an OFF -> ON toggle.
        if (!prefs.getBoolean("duo_enabled", true) || !Settings.canDrawOverlays(this)) {
            IndicatorWidgets.resumeWithoutOverlay(this)
            return
        }
        BootPrefs.setEnabled(this, true)
        ContextCompat.startForegroundService(this, Intent(this, StatusBarService::class.java))
    }

    override fun addSettings(content: LinearLayout) {
        addSectionTitle(content, R.string.section_status_bar)
        val mainCard = card()
        val onRow = row(getString(R.string.status_bar))
        onRow.addToggle(prefs.getBoolean("duo_enabled", true)) { requested ->
            if (requested && !Settings.canDrawOverlays(this@MainActivity)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                false
            } else {
                prefs.edit().putBoolean("duo_enabled", requested).apply()
                BootPrefs.setEnabled(this@MainActivity, requested)
                if (requested) ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, StatusBarService::class.java))
                else stopService(Intent(this@MainActivity, StatusBarService::class.java))
                true
            }
        }
        mainCard.addView(onRow)
        content.addView(mainCard)

        addSectionTitle(content, R.string.section_permissions)
        permissions = PermissionRows(this, grantedOnly = false)
        permissions.card.addView(navigationRow(R.string.allowed_permissions, AllowedPermissionsActivity::class.java))
        content.addView(permissions.card)

        addSectionTitle(content, R.string.section_appearance)
        val appearance = SettingsCard(this, cardColor, separator)
        appearance.addView(navigationRow(R.string.indicator_appearance, AppearanceActivity::class.java))
        val languageLabel = TextView(this).apply {
            setText(R.string.language_english_label)
            textSize = 13f
            setTextColor(secondary)
        }.takeUnless { it.text.toString() == getString(R.string.language) }
        appearance.addView(navigationRow(R.string.language, LanguageActivity::class.java, languageLabel))
        content.addView(appearance)

        addSectionTitle(content, R.string.section_options)
        val options = card()
        options.addView(navigationRow(R.string.details, DetailsActivity::class.java))
        content.addView(options)

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(8))
        }
        fun footerText(value: String, clickable: Boolean = false) = TextView(this).apply {
            text = value
            textSize = 11.5f
            setTextColor(secondary)
            gravity = Gravity.CENTER
            if (clickable) {
                setOnClickListener {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/CATCHINGL")))
                }
            }
        }
        val footerMain = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        footerMain.addView(footerText(getString(R.string.version_label, displayVersion())))
        footerMain.addView(footerText("  ·  "))
        footerMain.addView(footerText(getString(R.string.github), true))
        footerMain.addView(footerText("  ·  "))
        footerMain.addView(footerText(getString(R.string.copyright_notice)))
        footer.addView(footerMain)
        content.addView(footer)

        refreshPermissionStates()
    }

    private fun refreshPermissionStates() {
        if (::permissions.isInitialized) permissions.refresh()
    }

    private fun navigationRow(label: Int, screen: Class<*>, subtitle: TextView? = null) =
        row(getString(label), subtitle).apply {
            addView(ForwardChevronView(this@MainActivity), LinearLayout.LayoutParams(dp(18), dp(32)))
            setOnClickListener { startActivity(Intent(this@MainActivity, screen)) }
            isFocusable = true
        }

    private fun displayVersion(): String {
        val raw = packageManager.getPackageInfo(packageName, 0).versionName ?: "2.0.0"
        return raw
    }

    private fun card() = SettingsCard(this, cardColor)

    private fun row(title: String, subtitle: TextView? = null) = SettingsRow(this, title, primary, subtitle)

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults); refreshPermissionStates()
    }
}
