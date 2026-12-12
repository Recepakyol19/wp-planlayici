package com.wpplanlayici.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.BufferedReader
import java.io.InputStreamReader

object PhoneAndFileHelper {

    fun cleanPhoneNumber(rawValue: String?, defaultCountryCode: String = "90"): String? {
        if (rawValue.isNullOrBlank()) return null
        var text = rawValue.trim()

        // Excel'den 5321234567.0 veya bilimsel gösterim (9.0532E+11) gelirse temizle
        if (text.matches(Regex("^\\d+\\.0+$"))) {
            text = text.substringBefore(".")
        } else if (text.matches(Regex("^[0-9.,]+[eE][+]?\\d+$"))) {
            text.replace(",", ".").toBigDecimalOrNull()?.toPlainString()?.let { plain ->
                text = plain.substringBefore(".")
            }
        }

        var digits = text.filter { it.isDigit() }
        if (digits.isEmpty()) return null

        if (digits.startsWith("00")) {
            digits = digits.substring(2)
        }

        if (defaultCountryCode == "90") {
            when {
                digits.length == 10 && digits.startsWith("5") -> digits = "90$digits"
                digits.length == 11 && digits.startsWith("05") -> digits = "90${digits.substring(1)}"
                digits.length == 13 && digits.startsWith("0905") -> digits = digits.substring(1)
            }
        }

        if (digits.length < 10 || digits.length > 15 || digits.startsWith("0")) {
            return null
        }
        return digits
    }

    fun normalizeKey(header: String?): String {
        val raw = (header ?: "").lowercase().trim()
        val mapped = buildString {
            for (ch in raw) {
                when (ch) {
                    'ç' -> append('c')
                    'ğ' -> append('g')
                    'ı' -> append('i')
                    'ö' -> append('o')
                    'ş' -> append('s')
                    'ü' -> append('u')
                    else -> append(ch)
                }
            }
        }
        return mapped
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
    }

    fun parseCsvOrTxt(text: String): List<List<String>> {
        val clean = text.removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return emptyList()

        val lines = clean.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val first = lines[0]
        val delimiter = when {
            first.contains(';') -> ';'
            first.contains('\t') -> '\t'
            else -> ','
        }

        return lines.map { line ->
            val cells = mutableListOf<String>()
            val current = StringBuilder()
            var inQuotes = false
            for (ch in line) {
                when {
                    ch == '"' -> inQuotes = !inQuotes
                    ch == delimiter && !inQuotes -> {
                        cells.add(current.toString().trim())
                        current.clear()
                    }
                    else -> current.append(ch)
                }
            }
            cells.add(current.toString().trim())
            cells
        }
    }

    fun readFileMatrix(context: Context, uri: Uri): List<List<String>> {
        val fileName = getDisplayName(context, uri).lowercase()
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Dosya açılamadı.")

        return input.use { stream ->
            when {
                fileName.endsWith(".xlsx") -> SimpleXlsxReader.readMatrix(stream)
                fileName.endsWith(".xls") -> throw IllegalArgumentException(
                    "Eski .xls formatı yerine dosyayı Excel'de .xlsx veya .csv olarak kaydedip yükle."
                )
                else -> {
                    val content = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                    parseCsvOrTxt(content)
                }
            }
        }
    }

    fun importMatrix(
        matrix: List<List<String>>,
        existingList: MutableList<ContactItem>,
        detectedVars: MutableSet<String>
    ): ImportSummary {
        if (matrix.isEmpty()) return ImportSummary(0, 0, 0)

        val firstRow = matrix[0].map { it.trim() }
        val firstRowHasPhone = firstRow.any { cleanPhoneNumber(it) != null }

        val headers: List<String>
        val dataRows: List<List<String>>
        if (!firstRowHasPhone && matrix.size > 1) {
            headers = firstRow.mapIndexed { idx, col ->
                normalizeKey(col).ifEmpty { "sutun${idx + 1}" }
            }
            dataRows = matrix.drop(1)
        } else {
            headers = emptyList()
            dataRows = matrix
        }

        var phoneCol = headers.indexOfFirst {
            it.contains(Regex("(tel|numara|phone|gsm|cep|mobile|whatsapp)"))
        }
        if (phoneCol == -1) {
            val scores = mutableMapOf<Int, Int>()
            dataRows.take(15).forEach { row ->
                row.forEachIndexed { idx, cell ->
                    if (cleanPhoneNumber(cell) != null) {
                        scores[idx] = (scores[idx] ?: 0) + 1
                    }
                }
            }
            phoneCol = scores.maxByOrNull { it.value }?.key ?: 0
        }

        val existingPhones = existingList.map { it.phone }.toMutableSet()
        var added = 0
        var duplicates = 0
        var invalid = 0

        for (row in dataRows) {
            if (row.all { it.isBlank() }) continue
            val rawPhone = row.getOrNull(phoneCol)
            val cleanPhone = cleanPhoneNumber(rawPhone)
            if (cleanPhone == null) {
                invalid++
                continue
            }
            if (existingPhones.contains(cleanPhone)) {
                duplicates++
                continue
            }

            val varsMap = mutableMapOf<String, String>()
            row.forEachIndexed { idx, cell ->
                if (idx == phoneCol) return@forEachIndexed
                val value = cell.trim()
                if (value.isEmpty()) return@forEachIndexed

                val key = headers.getOrNull(idx)
                    ?: if (varsMap.isEmpty()) "ad" else "sutun${idx + 1}"
                varsMap[key] = value
                detectedVars.add(key)
            }

            existingPhones.add(cleanPhone)
            existingList.add(ContactItem(phone = cleanPhone, vars = varsMap))
            added++
        }

        return ImportSummary(added, duplicates, invalid)
    }

    fun renderMessage(template: String, contact: ContactItem): String {
        if (template.isBlank()) return ""
        val regex = Regex("\\{([^}]+)\\}")
        val replaced = regex.replace(template) { match ->
            val key = normalizeKey(match.groupValues[1])
            when (key) {
                "numara", "telefon" -> contact.phone
                else -> contact.vars[key] ?: ""
            }
        }
        return replaced.replace(Regex("[ \\t]{2,}"), " ").trim()
    }

    private fun getDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return cursor.getString(idx) ?: ""
            }
        }
        return uri.lastPathSegment ?: ""
    }
}
