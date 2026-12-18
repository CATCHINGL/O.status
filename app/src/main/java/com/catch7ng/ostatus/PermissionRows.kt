package com.catch7ng.ostatus

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

internal class PermissionRows(private val activity: SettingsPageActivity, private val grantedOnly: Boolean) {
    val card = SettingsCard(activity, activity.cardColor, activity.separator)
    private val rows = PermissionItem.entries.associateWith { item ->
        val row = SettingsRow(activity, activity.getString(item.label), activity.primary)
        val status = TextView(activity).apply {
            textSize = 14f
            setTextColor(activity.secondary)
        }
        row.addValue(status)
        if (!grantedOnly) {
            row.setOnClickListener { item.open(activity) }
            row.isFocusable = true
        }
        card.addView(row)
        row to status
    }

    fun refresh(): Int {
        var visible = 0
        for ((item, views) in rows) {
            val (row, status) = views
            val granted = item.isGranted(activity)
            row.visibility = if (granted == grantedOnly) View.VISIBLE else View.GONE
            if (row.visibility == View.VISIBLE) {
                visible++
                status.text = when {
                    granted -> activity.getText(R.string.allowed)
                    item == PermissionItem.SHIZUKU -> ShizukuAppearanceManager.status(activity)
                    else -> activity.getText(R.string.permission_required)
                }
            }
        }
        return visible
    }
}

private enum class PermissionItem(val label: Int) {
    OVERLAY(R.string.display_over_apps), PHONE(R.string.phone_status),
    DND(R.string.do_not_disturb_access), SHIZUKU(R.string.shizuku);

    fun isGranted(activity: SettingsPageActivity) = when (this) {
        OVERLAY -> Settings.canDrawOverlays(activity)
        PHONE -> ContextCompat.checkSelfPermission(activity, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        DND -> activity.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        SHIZUKU -> ShizukuAppearanceManager.isAuthorized()
    }

    fun open(activity: SettingsPageActivity) {
        when (this) {
            OVERLAY -> activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName)))
            PHONE -> ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.READ_PHONE_STATE), 10)
            DND -> activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            SHIZUKU -> when {
                !ShizukuAppearanceManager.isInstalled(activity) -> {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=moe.shizuku.privileged.api")))
                    } catch (_: android.content.ActivityNotFoundException) {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api")))
                    }
                }
                ShizukuAppearanceManager.isRunning() && !ShizukuAppearanceManager.isAuthorized() -> Shizuku.requestPermission(1001)
                else -> activity.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let(activity::startActivity)
            }
        }
    }
}

class AllowedPermissionsActivity : SettingsPageActivity() {
    override val pageTitle = R.string.allowed_permissions
    private lateinit var rows: PermissionRows
    private lateinit var empty: TextView

    override fun addSettings(content: LinearLayout) {
        rows = PermissionRows(this, grantedOnly = true)
        content.addView(rows.card)
        empty = TextView(this).apply {
            setText(R.string.no_allowed_permissions)
            textSize = 15f
            setTextColor(secondary)
            setPaddingRelative(dp(16), dp(16), dp(16), dp(16))
        }
        content.addView(empty)
        updatePermissions()
    }

    override fun onResume() {
        super.onResume()
        updatePermissions()
    }

    private fun updatePermissions() {
        val hasPermissions = rows.refresh() > 0
        empty.visibility = if (hasPermissions) View.GONE else View.VISIBLE
        rows.card.visibility = if (hasPermissions) View.VISIBLE else View.GONE
    }
}
