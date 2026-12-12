package com.wpplanlayici.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val contacts = mutableListOf<ContactItem>()
    private val detectedVars = linkedSetOf("ad")
    private lateinit var adapter: ContactAdapter

    private lateinit var tvServiceBadge: TextView
    private lateinit var rgTargetApp: RadioGroup
    private lateinit var rbWhatsApp: RadioButton
    private lateinit var rbWhatsAppBusiness: RadioButton
    private lateinit var tvInstalledStatus: TextView
    private lateinit var btnOpenAccessibility: Button

    private lateinit var btnPickFile: Button
    private lateinit var etManualInput: EditText
    private lateinit var btnAddManual: Button
    private lateinit var btnClearList: Button

    private lateinit var chipGroupVars: ChipGroup
    private lateinit var etMessageTemplate: EditText
    private lateinit var tvMessagePreview: TextView

    private lateinit var cbUseSchedule: CheckBox
    private lateinit var layoutSchedulePicker: LinearLayout
    private lateinit var btnPickDate: Button
    private lateinit var btnPickTime: Button
    private lateinit var tvScheduleSummary: TextView
    private lateinit var etDelayMin: EditText
    private lateinit var etDelayMax: EditText
    private lateinit var cbTestMode: CheckBox

    private lateinit var tvStats: TextView
    private lateinit var rvContacts: RecyclerView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
    private lateinit var btnRetryErrors: Button
    private lateinit var btnResetAll: Button
    private lateinit var tvLog: TextView

    private val scheduleCalendar: Calendar = Calendar.getInstance().apply {
        add(Calendar.MINUTE, 15)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val matrix = PhoneAndFileHelper.readFileMatrix(this, uri)
            val summary = PhoneAndFileHelper.importMatrix(matrix, contacts, detectedVars)
            saveCurrentState()
            refreshAllUi()
            CampaignEngine.addLog(
                "Dosya yüklendi: ${summary.added} eklendi, ${summary.duplicates} mükerrer, ${summary.invalid} hatalı."
            )
        } catch (e: Exception) {
            CampaignEngine.addLog("Dosya okuma hatası: ${e.message}")
            Toast.makeText(this, "Hata: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        loadSavedState()
        setupListeners()
        refreshAllUi()

        CampaignEngine.onStateChanged = {
            runOnUiThread { refreshAllUi() }
        }
    }

    override fun onResume() {
        super.onResume()
        updateServiceAndInstalledUi()
        refreshAllUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (CampaignEngine.onStateChanged != null) {
            CampaignEngine.onStateChanged = null
        }
    }

    private fun bindViews() {
        tvServiceBadge = findViewById(R.id.tvServiceBadge)
        rgTargetApp = findViewById(R.id.rgTargetApp)
        rbWhatsApp = findViewById(R.id.rbWhatsApp)
        rbWhatsAppBusiness = findViewById(R.id.rbWhatsAppBusiness)
        tvInstalledStatus = findViewById(R.id.tvInstalledStatus)
        btnOpenAccessibility = findViewById(R.id.btnOpenAccessibility)

        btnPickFile = findViewById(R.id.btnPickFile)
        etManualInput = findViewById(R.id.etManualInput)
        btnAddManual = findViewById(R.id.btnAddManual)
        btnClearList = findViewById(R.id.btnClearList)

        chipGroupVars = findViewById(R.id.chipGroupVars)
        etMessageTemplate = findViewById(R.id.etMessageTemplate)
        tvMessagePreview = findViewById(R.id.tvMessagePreview)

        cbUseSchedule = findViewById(R.id.cbUseSchedule)
        layoutSchedulePicker = findViewById(R.id.layoutSchedulePicker)
        btnPickDate = findViewById(R.id.btnPickDate)
        btnPickTime = findViewById(R.id.btnPickTime)
        tvScheduleSummary = findViewById(R.id.tvScheduleSummary)
        etDelayMin = findViewById(R.id.etDelayMin)
        etDelayMax = findViewById(R.id.etDelayMax)
        cbTestMode = findViewById(R.id.cbTestMode)

        tvStats = findViewById(R.id.tvStats)
        rvContacts = findViewById(R.id.rvContacts)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)
        btnRetryErrors = findViewById(R.id.btnRetryErrors)
        btnResetAll = findViewById(R.id.btnResetAll)
        tvLog = findViewById(R.id.tvLog)

        adapter = ContactAdapter(contacts)
        rvContacts.layoutManager = LinearLayoutManager(this)
        rvContacts.adapter = adapter
    }

    private fun loadSavedState() {
        contacts.clear()
        contacts.addAll(StorageManager.loadContacts(this))

        detectedVars.clear()
        detectedVars.addAll(StorageManager.loadVars(this))

        etMessageTemplate.setText(StorageManager.loadTemplate(this))
        etDelayMin.setText(StorageManager.loadDelayMin(this).toString())
        etDelayMax.setText(StorageManager.loadDelayMax(this).toString())
        cbTestMode.isChecked = StorageManager.loadTestMode(this)

        when (StorageManager.loadTarget(this)) {
            TargetWhatsApp.WHATSAPP -> rbWhatsApp.isChecked = true
            TargetWhatsApp.BUSINESS -> rbWhatsAppBusiness.isChecked = true
        }
        updateScheduleText()
    }

    private fun setupListeners() {
        btnOpenAccessibility.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Ayarlar > Erişilebilirlik menüsünü manuel açın.", Toast.LENGTH_LONG).show()
            }
        }

        rgTargetApp.setOnCheckedChangeListener { _, _ -> saveCurrentState() }

        btnPickFile.setOnClickListener {
            filePickerLauncher.launch(arrayOf("*/*"))
        }

        btnAddManual.setOnClickListener {
            val text = etManualInput.text.toString().trim()
            if (text.isEmpty()) return@setOnClickListener
            val matrix = PhoneAndFileHelper.parseCsvOrTxt(text)
            val summary = PhoneAndFileHelper.importMatrix(matrix, contacts, detectedVars)
            etManualInput.text.clear()
            saveCurrentState()
            refreshAllUi()
            CampaignEngine.addLog(
                "Elle eklendi: ${summary.added} yeni, ${summary.duplicates} mükerrer, ${summary.invalid} hatalı."
            )
        }

        btnClearList.setOnClickListener {
            if (CampaignEngine.isRunning) return@setOnClickListener
            contacts.clear()
            detectedVars.clear()
            detectedVars.add("ad")
            saveCurrentState()
            refreshAllUi()
            CampaignEngine.addLog("Liste temizlendi.")
        }

        etMessageTemplate.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updatePreview()
                saveCurrentState()
            }
        })

        cbUseSchedule.setOnCheckedChangeListener { _, isChecked ->
            layoutSchedulePicker.visibility = if (isChecked) View.VISIBLE else View.GONE
            updateScheduleText()
        }

        btnPickDate.setOnClickListener {
            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    scheduleCalendar.set(Calendar.YEAR, year)
                    scheduleCalendar.set(Calendar.MONTH, month)
                    scheduleCalendar.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                    updateScheduleText()
                },
                scheduleCalendar.get(Calendar.YEAR),
                scheduleCalendar.get(Calendar.MONTH),
                scheduleCalendar.get(Calendar.DAY_OF_MONTH)
            ).show()
        }

        btnPickTime.setOnClickListener {
            TimePickerDialog(
                this,
                { _, hourOfDay, minute ->
                    scheduleCalendar.set(Calendar.HOUR_OF_DAY, hourOfDay)
                    scheduleCalendar.set(Calendar.MINUTE, minute)
                    scheduleCalendar.set(Calendar.SECOND, 0)
                    updateScheduleText()
                },
                scheduleCalendar.get(Calendar.HOUR_OF_DAY),
                scheduleCalendar.get(Calendar.MINUTE),
                true
            ).show()
        }

        cbTestMode.setOnCheckedChangeListener { _, _ -> saveCurrentState() }

        btnStart.setOnClickListener { startCampaign() }
        btnStop.setOnClickListener { CampaignEngine.stop() }

        btnRetryErrors.setOnClickListener {
            if (CampaignEngine.isRunning) return@setOnClickListener
            var count = 0
            contacts.forEach {
                if (it.status == ContactStatus.ERROR) {
                    it.status = ContactStatus.PENDING
                    it.note = ""
                    count++
                }
            }
            saveCurrentState()
            refreshAllUi()
            CampaignEngine.addLog("$count hatalı numara tekrar 'Bekliyor' durumuna alındı.")
        }

        btnResetAll.setOnClickListener {
            if (CampaignEngine.isRunning) return@setOnClickListener
            contacts.forEach {
                it.status = ContactStatus.PENDING
                it.note = ""
            }
            saveCurrentState()
            refreshAllUi()
            CampaignEngine.addLog("Tüm numaralar sıfırlandı.")
        }
    }

    private fun startCampaign() {
        val template = etMessageTemplate.text.toString().trim()
        if (template.isEmpty()) {
            Toast.makeText(this, "Lütfen gönderilecek mesajı yazın.", Toast.LENGTH_SHORT).show()
            return
        }

        val target = selectedTarget()
        if (!isPackageInstalled(target.packageName)) {
            Toast.makeText(this, "${target.displayName} telefonunuzda yüklü değil.", Toast.LENGTH_LONG).show()
            return
        }

        val testMode = cbTestMode.isChecked
        if (!testMode && !WhatsAppAccessibilityService.isServiceEnabled()) {
            Toast.makeText(
                this,
                "Otomatik gönderim için önce 'Erişilebilirlik İznini Aç' butonundan servisi etkinleştirin.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val minSec = (etDelayMin.text.toString().toIntOrNull() ?: 4).coerceAtLeast(2)
        val maxSec = (etDelayMax.text.toString().toIntOrNull() ?: 6).coerceAtLeast(minSec)

        val scheduledMillis = if (cbUseSchedule.isChecked) {
            if (scheduleCalendar.timeInMillis <= System.currentTimeMillis() + 5_000L) {
                Toast.makeText(this, "Lütfen ileri bir tarih ve saat seçin.", Toast.LENGTH_SHORT).show()
                return
            }
            scheduleCalendar.timeInMillis
        } else {
            null
        }

        saveCurrentState()
        CampaignEngine.start(
            appContext = applicationContext,
            contacts = contacts,
            vars = detectedVars,
            template = template,
            target = target,
            delayMinSec = minSec,
            delayMaxSec = maxSec,
            testMode = testMode,
            scheduledTimeMillis = scheduledMillis
        )
    }

    private fun selectedTarget(): TargetWhatsApp =
        if (rbWhatsAppBusiness.isChecked) TargetWhatsApp.BUSINESS else TargetWhatsApp.WHATSAPP

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun updateServiceAndInstalledUi() {
        val enabled = WhatsAppAccessibilityService.isServiceEnabled()
        tvServiceBadge.text = if (enabled) "Servis Aktif" else "Servis Kapalı"
        val badgeBg = tvServiceBadge.background.mutate() as? GradientDrawable
        badgeBg?.setColor(if (enabled) Color.parseColor("#00A884") else Color.parseColor("#EA4335"))
        tvServiceBadge.setTextColor(if (enabled) Color.parseColor("#111B21") else Color.WHITE)

        val wpOk = if (isPackageInstalled(TargetWhatsApp.WHATSAPP.packageName)) "Yüklü" else "Yok"
        val bizOk = if (isPackageInstalled(TargetWhatsApp.BUSINESS.packageName)) "Yüklü" else "Yok"
        tvInstalledStatus.text = "Durum: WhatsApp ($wpOk)  •  WP Business ($bizOk)"
    }

    private fun updateScheduleText() {
        val fmtDate = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))
        val fmtTime = SimpleDateFormat("HH:mm", Locale("tr", "TR"))
        val d = scheduleCalendar.time
        btnPickDate.text = "Tarih: ${fmtDate.format(d)}"
        btnPickTime.text = "Saat: ${fmtTime.format(d)}"
        tvScheduleSummary.text = "Seçilen başlangıç: ${fmtDate.format(d)} ${fmtTime.format(d)}"
    }

    private fun updateVarChips() {
        chipGroupVars.removeAllViews()
        for (v in detectedVars) {
            val chip = Chip(this).apply {
                text = "{$v}"
                isCheckable = false
                setTextColor(Color.parseColor("#00A884"))
                setChipBackgroundColorResource(R.color.wp_input)
                setChipStrokeColorResource(R.color.wp_green)
                chipStrokeWidth = 2f
                setOnClickListener {
                    val start = etMessageTemplate.selectionStart.coerceAtLeast(0)
                    val end = etMessageTemplate.selectionEnd.coerceAtLeast(0)
                    val insert = "{$v}"
                    etMessageTemplate.text.replace(minOf(start, end), maxOf(start, end), insert)
                }
            }
            chipGroupVars.addView(chip)
        }
    }

    private fun updatePreview() {
        val template = etMessageTemplate.text.toString()
        if (template.isBlank()) {
            tvMessagePreview.text = "Önizleme burada görünecek..."
            return
        }
        val sample = contacts.firstOrNull()
            ?: ContactItem(phone = "905321234567", vars = mutableMapOf("ad" to "Ahmet"))
        tvMessagePreview.text = PhoneAndFileHelper.renderMessage(template, sample)
    }

    private fun refreshAllUi() {
        updateServiceAndInstalledUi()
        updateVarChips()
        updatePreview()

        val total = contacts.size
        val sent = contacts.count { it.status == ContactStatus.SENT }
        val unreg = contacts.count { it.status == ContactStatus.UNREGISTERED }
        val errors = contacts.count { it.status == ContactStatus.ERROR }
        tvStats.text = "Toplam: $total  •  Gönderilen: $sent  •  Kayıtsız: $unreg  •  Hata: $errors"

        adapter.notifyDataSetChanged()

        btnStart.isEnabled = !CampaignEngine.isRunning
        btnStop.isEnabled = CampaignEngine.isRunning
        btnStart.text = if (cbUseSchedule.isChecked) "Zamanlamayı Başlat" else "Gönderimi Başlat"

        val logs = CampaignEngine.getLogsText()
        if (logs.isNotBlank()) {
            tvLog.text = logs
        }
    }

    private fun saveCurrentState() {
        val minSec = (etDelayMin.text.toString().toIntOrNull() ?: 4).coerceAtLeast(2)
        val maxSec = (etDelayMax.text.toString().toIntOrNull() ?: 6).coerceAtLeast(minSec)
        StorageManager.saveAll(
            context = this,
            contacts = contacts,
            vars = detectedVars,
            template = etMessageTemplate.text.toString(),
            target = selectedTarget(),
            delayMin = minSec,
            delayMax = maxSec,
            testMode = cbTestMode.isChecked
        )
    }
}
