package com.arczi.osiris
import android.graphics.Color
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
data class OsirisDrawerChannel(val id: String, val name: String, val logoUrl: String?, val epgNow: String?, val epgNext: String?, val streamUrl: String)
class OsirisDrawerAdapter(private val onSelect: (OsirisDrawerChannel) -> Unit, private val onLoadLogo: (ImageView, String?) -> Unit) : RecyclerView.Adapter<OsirisDrawerAdapter.VH>() {
    private val items = mutableListOf<OsirisDrawerChannel>()
    private var activeId: String? = null
    fun submit(list: List<OsirisDrawerChannel>, currentId: String?) { items.clear(); items.addAll(list); activeId = currentId; notifyDataSetChanged() }
    fun indexOf(channelId: String?): Int = if (channelId == null) -1 else items.indexOfFirst { it.id == channelId }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH = VH(LayoutInflater.from(parent.context).inflate(R.layout.osiris_drawer_item, parent, false))
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.name.text = item.name
        holder.epgNow.text = if (!item.epgNow.isNullOrBlank()) "Teraz: {item.epgNow}" else "Teraz: brak EPG"
        holder.epgNext.text = if (!item.epgNext.isNullOrBlank()) "Nastepnie: {item.epgNext}" else ""
        holder.epgNext.visibility = if (holder.epgNext.text.isEmpty()) View.GONE else View.VISIBLE
        holder.root.setBackgroundColor(if (item.id == activeId) Color.parseColor("#3949AB") else Color.parseColor("#242B38"))
        onLoadLogo(holder.logo, item.logoUrl)
        holder.root.setOnClickListener { onSelect(item) }
        holder.root.setOnKeyListener { _, kc, ev -> if (ev.action == KeyEvent.ACTION_DOWN && (kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER)) { onSelect(item); true } else false }
    }
    override fun getItemCount(): Int = items.size
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val root: View = v.findViewById(R.id.osiris_drawer_item_root)
        val logo: ImageView = v.findViewById(R.id.osiris_item_logo)
        val name: TextView = v.findViewById(R.id.osiris_item_name)
        val epgNow: TextView = v.findViewById(R.id.osiris_item_epg_now)
        val epgNext: TextView = v.findViewById(R.id.osiris_item_epg_next)
    }
}