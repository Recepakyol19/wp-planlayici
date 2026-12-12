package com.wpplanlayici.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

object CampaignEngine {

    enum class StepResult {
        SENT,
        UNREGISTERED,
        ERROR
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    var targetPackage: String = TargetWhatsApp.WHATSAPP.packageName
        private set

    @Volatile
    var awaitingSend: Boolean = false
        private set

    @Volatile
    var currentTestMode: Boolean = false
        private set

    private var stepDeferred: CompletableDeferred<Pair<StepResult, String>>? = null
    private val logLines = mutableListOf<String>()

    var onStateChanged: (() -> Unit)? = null

    fun getLogsText(): String = logLines.joinToString("\n")

    fun addLog(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale("tr", "TR")).format(Date())
        logLines.add("[$time] $message")
        if (logLines.size > 40) logLines.removeAt(0)
        scope.launch { onStateChanged?.invoke() }
    }

    fun notifyStepCompleted(result: StepResult, detail: String) {
        if (!awaitingSend) return
        awaitingSend = false
        stepDeferred?.complete(result to detail)
    }

    fun start(
        appContext: Context,
        contacts: List<ContactItem>,
        vars: Set<String>,
        template: String,
        target: TargetWhatsApp,
        delayMinSec: Int,
        delayMaxSec: Int,
        testMode: Boolean,
        scheduledTimeMillis: Long?
    ) {
        if (isRunning) return

        val pending = contacts.filter { it.status == ContactStatus.PENDING }
        if (pending.isEmpty()) {
            addLog("İşlenecek bekleyen numara yok.")
            return
        }

        isRunning = true
        targetPackage = target.packageName
        currentTestMode = testMode
        onStateChanged?.invoke()

        job = scope.launch {
            try {
                // Zamanlayıcı aktifse hedef saate kadar geri say
                if (scheduledTimeMillis != null && scheduledTimeMillis > System.currentTimeMillis()) {
                    val fmt = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
                    addLog("Zamanlandı: ${fmt.format(Date(scheduledTimeMillis))} tarihinde başlayacak.")
                    while (isRunning) {
                        val remaining = scheduledTimeMillis - System.currentTimeMillis()
                        if (remaining <= 0) break
                        delay(minOf(remaining, 1000L))
                    }
                    if (!isRunning) return@launch
                    addLog("Zamanı geldi! Gönderim başlıyor...")
                }

                val safeMin = delayMinSec.coerceAtLeast(2)
                val safeMax = delayMaxSec.coerceAtLeast(safeMin)

                for (contact in pending) {
                    if (!isRunning) break

                    contact.status = ContactStatus.PROCESSING
                    contact.note = ""
                    onStateChanged?.invoke()

                    val personalizedMsg = PhoneAndFileHelper.renderMessage(template, contact)
                    addLog("+${contact.phone} açılıyor (${target.displayName})...")

                    val deferred = CompletableDeferred<Pair<StepResult, String>>()
                    stepDeferred = deferred
                    awaitingSend = true

                    val opened = openWhatsAppChat(appContext, target.packageName, contact.phone, personalizedMsg)
                    if (!opened) {
                        awaitingSend = false
                        contact.status = ContactStatus.ERROR
                        contact.note = "${target.displayName} açılamadı (yüklü mü?)"
                        addLog("+${contact.phone}: ${contact.note}")
                    } else if (testMode) {
                        // Test modunda gönder butonuna basmadan kısa süre bekle
                        awaitingSend = false
                        delay(2200)
                        contact.status = ContactStatus.SENT
                        contact.note = "Test modu: Sohbet açıldı"
                        addLog("+${contact.phone}: Test modu tamamlandı.")
                    } else {
                        val outcome = withTimeoutOrNull(14_000L) { deferred.await() }
                        awaitingSend = false
                        if (outcome == null) {
                            contact.status = ContactStatus.ERROR
                            contact.note = "Zaman aşımı (Gönder butonu yakalanamadı)"
                            addLog("+${contact.phone}: Zaman aşımı.")
                        } else {
                            when (outcome.first) {
                                StepResult.SENT -> {
                                    contact.status = ContactStatus.SENT
                                    contact.note = outcome.second
                                    addLog("+${contact.phone}: Gönderildi.")
                                }
                                StepResult.UNREGISTERED -> {
                                    contact.status = ContactStatus.UNREGISTERED
                                    contact.note = outcome.second
                                    addLog("+${contact.phone}: WhatsApp'ta kayıtlı değil, atlandı.")
                                }
                                StepResult.ERROR -> {
                                    contact.status = ContactStatus.ERROR
                                    contact.note = outcome.second
                                    addLog("+${contact.phone}: Hata (${outcome.second})")
                                }
                            }
                        }
                    }

                    withContext(Dispatchers.IO) {
                        StorageManager.saveAll(
                            appContext, contacts, vars, template, target, safeMin, safeMax, testMode
                        )
                    }
                    onStateChanged?.invoke()

                    if (!isRunning) break
                    val waitMs = if (safeMin == safeMax) {
                        safeMin * 1000L
                    } else {
                        Random.nextLong(safeMin * 1000L, safeMax * 1000L + 1L)
                    }
                    delay(waitMs)
                }

                if (isRunning) {
                    addLog("Listedeki tüm numaralar işlendi.")
                    bringAppToFront(appContext)
                }
            } finally {
                awaitingSend = false
                isRunning = false
                stepDeferred = null
                onStateChanged?.invoke()
            }
        }
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        awaitingSend = false
        stepDeferred?.cancel()
        job?.cancel()
        addLog("İşlem kullanıcı tarafından durduruldu.")
        onStateChanged?.invoke()
    }

    private fun openWhatsAppChat(
        appContext: Context,
        pkg: String,
        phone: String,
        message: String
    ): Boolean {
        val launcherContext: Context = WhatsAppAccessibilityService.instance ?: appContext
        val encoded = Uri.encode(message)

        val candidates = listOf(
            Uri.parse("whatsapp://send?phone=$phone&text=$encoded"),
            Uri.parse("https://api.whatsapp.com/send?phone=$phone&text=$encoded")
        )

        for (uri in candidates) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                launcherContext.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun bringAppToFront(appContext: Context) {
        try {
            val ctx = WhatsAppAccessibilityService.instance ?: appContext
            val intent = Intent(ctx, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
