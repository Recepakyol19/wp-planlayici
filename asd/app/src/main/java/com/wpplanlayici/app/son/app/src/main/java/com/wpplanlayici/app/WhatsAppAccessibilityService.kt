package com.wpplanlayici.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class WhatsAppAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: WhatsAppAccessibilityService? = null
            private set

        fun isServiceEnabled(): Boolean = instance != null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastActionTimeMs = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        CampaignEngine.addLog("Erişilebilirlik servisi bağlandı.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!CampaignEngine.isRunning || !CampaignEngine.awaitingSend || CampaignEngine.currentTestMode) {
            return
        }

        val eventPkg = event?.packageName?.toString() ?: return
        if (eventPkg != CampaignEngine.targetPackage) return

        val now = System.currentTimeMillis()
        if (now - lastActionTimeMs < 450L) return

        val root = rootInActiveWindow ?: return

        // 1. Kayıtlı olmayan numara uyarı penceresini algıla ve atla
        if (handleUnregisteredDialog(root)) {
            lastActionTimeMs = System.currentTimeMillis()
            return
        }

        // 2. Gönder butonunu bul ve tıkla
        val sendNode = findSendButton(root, eventPkg)
        if (sendNode != null) {
            lastActionTimeMs = System.currentTimeMillis()
            handler.postDelayed({
                if (!CampaignEngine.isRunning || !CampaignEngine.awaitingSend) return@postDelayed
                val freshRoot = rootInActiveWindow
                val freshSend = if (freshRoot != null) findSendButton(freshRoot, eventPkg) else sendNode
                val clicked = performSafeClick(freshSend ?: sendNode)
                if (clicked) {
                    CampaignEngine.notifyStepCompleted(CampaignEngine.StepResult.SENT, "Gönderildi")
                }
            }, 350L)
        }
    }

    private fun handleUnregisteredDialog(root: AccessibilityNodeInfo): Boolean {
        val texts = mutableListOf<String>()
        collectTexts(root, texts)
        val combined = texts.joinToString(" ").lowercase()

        val isUnregistered =
            combined.contains("whatsapp'ta değil") ||
                combined.contains("whatsapp’ta değil") ||
                combined.contains("whatsapp'ta bulunamadı") ||
                combined.contains("whatsapp’ta bulunamadı") ||
                combined.contains("not on whatsapp") ||
                combined.contains("isn't on whatsapp") ||
                combined.contains("kayıtlı değil") ||
                (combined.contains("telefon numarası") && combined.contains("whatsapp"))

        if (!isUnregistered) return false

        val okButton = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()
            ?: findClickableByText(root, listOf("tamam", "ok", "kapat", "close", "iptal", "cancel"))

        if (okButton != null) {
            performSafeClick(okButton)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        CampaignEngine.notifyStepCompleted(
            CampaignEngine.StepResult.UNREGISTERED,
            "WhatsApp'ta kayıtlı değil"
        )
        return true
    }

    private fun findSendButton(root: AccessibilityNodeInfo, pkg: String): AccessibilityNodeInfo? {
        // 1. Öncelik: Resmi WhatsApp / Business kaynak ID'si
        val byId = root.findAccessibilityNodeInfosByViewId("$pkg:id/send")
            .firstOrNull { it.isVisibleToUser && it.isEnabled }
        if (byId != null) return byId

        // 2. Öncelik: contentDescription "Gönder" / "Send" (sesli mesaj butonu hariç)
        return findNodeRecursive(root) { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@findNodeRecursive false
            val desc = node.contentDescription?.toString()?.trim()?.lowercase() ?: ""
            val viewId = node.viewIdResourceName?.lowercase() ?: ""
            if (viewId.contains("voice") || desc.contains("sesli") || desc.contains("voice") || desc.contains("mikrofon")) {
                return@findNodeRecursive false
            }
            desc == "gönder" || desc == "send" || viewId.endsWith(":id/send")
        }
    }

    private fun findClickableByText(root: AccessibilityNodeInfo, keywords: List<String>): AccessibilityNodeInfo? {
        return findNodeRecursive(root) { node ->
            if (!node.isVisibleToUser) return@findNodeRecursive false
            val txt = node.text?.toString()?.trim()?.lowercase() ?: ""
            keywords.any { txt == it }
        }
    }

    private fun performSafeClick(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null || out.size > 40) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            collectTexts(node.getChild(i), out)
        }
    }

    private fun findNodeRecursive(
        node: AccessibilityNodeInfo?,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (node == null) return null
        if (predicate(node)) return node
        for (i in 0 until node.childCount) {
            val found = findNodeRecursive(node.getChild(i), predicate)
            if (found != null) return found
        }
        return null
    }

    override fun onInterrupt() {
        CampaignEngine.addLog("Erişilebilirlik servisi kesintiye uğradı.")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }
}
