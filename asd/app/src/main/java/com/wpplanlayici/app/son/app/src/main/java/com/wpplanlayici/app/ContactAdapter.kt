package com.wpplanlayici.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ContactAdapter(
    private val items: List<ContactItem>
) : RecyclerView.Adapter<ContactAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvPhone: TextView = view.findViewById(R.id.tvContactPhone)
        val tvVars: TextView = view.findViewById(R.id.tvContactVars)
        val tvNote: TextView = view.findViewById(R.id.tvContactNote)
        val tvStatus: TextView = view.findViewById(R.id.tvContactStatus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_contact, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.tvPhone.text = "+${item.phone}"

        val summary = item.vars.entries.take(2).joinToString(" • ") { "${it.key}: ${it.value}" }
        if (summary.isNotBlank()) {
            holder.tvVars.visibility = View.VISIBLE
            holder.tvVars.text = summary
        } else {
            holder.tvVars.visibility = View.GONE
        }

        if (item.status == ContactStatus.ERROR && item.note.isNotBlank()) {
            holder.tvNote.visibility = View.VISIBLE
            holder.tvNote.text = item.note
        } else {
            holder.tvNote.visibility = View.GONE
        }

        holder.tvStatus.text = item.status.label
        val (bgColor, textColor) = when (item.status) {
            ContactStatus.PENDING -> Color.parseColor("#374853") to Color.parseColor("#D1D7DB")
            ContactStatus.PROCESSING -> Color.parseColor("#FBBC04") to Color.parseColor("#111B21")
            ContactStatus.SENT -> Color.parseColor("#00A884") to Color.parseColor("#111B21")
            ContactStatus.UNREGISTERED -> Color.parseColor("#EA4335") to Color.WHITE
            ContactStatus.ERROR -> Color.parseColor("#C5221F") to Color.WHITE
        }
        val bg = holder.tvStatus.background.mutate() as? GradientDrawable
        bg?.setColor(bgColor)
        holder.tvStatus.setTextColor(textColor)
    }

    override fun getItemCount(): Int = items.size
}
