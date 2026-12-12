package com.wpplanlayici.app

import java.util.UUID

enum class ContactStatus(val label: String) {
    PENDING("Bekliyor"),
    PROCESSING("Açılıyor"),
    SENT("Gönderildi"),
    UNREGISTERED("Kayıtsız"),
    ERROR("Hata")
}

data class ContactItem(
    val id: String = UUID.randomUUID().toString(),
    val phone: String,
    val vars: MutableMap<String, String> = mutableMapOf(),
    var status: ContactStatus = ContactStatus.PENDING,
    var note: String = ""
)

data class ImportSummary(
    val added: Int,
    val duplicates: Int,
    val invalid: Int
)

enum class TargetWhatsApp(val packageName: String, val displayName: String) {
    WHATSAPP("com.whatsapp", "WhatsApp"),
    BUSINESS("com.whatsapp.w4b", "WhatsApp Business")
}
