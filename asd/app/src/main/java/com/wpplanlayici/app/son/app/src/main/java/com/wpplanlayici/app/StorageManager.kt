package com.wpplanlayici.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object StorageManager {
    private const val PREFS = "wp_planlayici_prefs"
    private const val KEY_CONTACTS = "contacts_json"
    private const val KEY_VARS = "vars_json"
    private const val KEY_TEMPLATE = "msg_template"
    private const val KEY_TARGET = "target_app"
    private const val KEY_DELAY_MIN = "delay_min"
    private const val KEY_DELAY_MAX = "delay_max"
    private const val KEY_TEST_MODE = "test_mode"

    fun saveAll(
        context: Context,
        contacts: List<ContactItem>,
        vars: Set<String>,
        template: String,
        target: TargetWhatsApp,
        delayMin: Int,
        delayMax: Int,
        testMode: Boolean
    ) {
        val arr = JSONArray()
        for (c in contacts) {
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("phone", c.phone)
            obj.put("status", c.status.name)
            obj.put("note", c.note)
            val vObj = JSONObject()
            c.vars.forEach { (k, v) -> vObj.put(k, v) }
            obj.put("vars", vObj)
            arr.put(obj)
        }

        val varsArr = JSONArray()
        vars.forEach { varsArr.put(it) }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CONTACTS, arr.toString())
            .putString(KEY_VARS, varsArr.toString())
            .putString(KEY_TEMPLATE, template)
            .putString(KEY_TARGET, target.name)
            .putInt(KEY_DELAY_MIN, delayMin)
            .putInt(KEY_DELAY_MAX, delayMax)
            .putBoolean(KEY_TEST_MODE, testMode)
            .apply()
    }

    fun loadContacts(context: Context): MutableList<ContactItem> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CONTACTS, null) ?: return mutableListOf()
        val list = mutableListOf<ContactItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val varsMap = mutableMapOf<String, String>()
                val vObj = obj.optJSONObject("vars")
                if (vObj != null) {
                    val keys = vObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        varsMap[k] = vObj.optString(k, "")
                    }
                }
                val statusName = obj.optString("status", ContactStatus.PENDING.name)
                val status = runCatching { ContactStatus.valueOf(statusName) }.getOrDefault(ContactStatus.PENDING)
                list.add(
                    ContactItem(
                        id = obj.optString("id"),
                        phone = obj.optString("phone"),
                        vars = varsMap,
                        status = if (status == ContactStatus.PROCESSING) ContactStatus.PENDING else status,
                        note = obj.optString("note", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun loadVars(context: Context): MutableSet<String> {
        val set = linkedSetOf("ad")
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VARS, null) ?: return set
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) set.add(v)
            }
        } catch (_: Exception) {
        }
        return set
    }

    fun loadTemplate(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TEMPLATE, "") ?: ""

    fun loadTarget(context: Context): TargetWhatsApp {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TARGET, TargetWhatsApp.WHATSAPP.name)
        return runCatching { TargetWhatsApp.valueOf(name ?: "") }.getOrDefault(TargetWhatsApp.WHATSAPP)
    }

    fun loadDelayMin(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_DELAY_MIN, 4)

    fun loadDelayMax(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_DELAY_MAX, 6)

    fun loadTestMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_TEST_MODE, false)
}
