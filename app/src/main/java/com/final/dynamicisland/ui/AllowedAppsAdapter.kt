package com.final.dynamicisland.ui

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.final.dynamicisland.R
import com.google.android.material.materialswitch.MaterialSwitch

data class AllowedAppItem(
    val appName: String,
    val packageName: String,
    var isAllowed: Boolean
)

class AllowedAppsAdapter(
    private val packageManager: PackageManager,
    private val onToggleChanged: (packageName: String, allowed: Boolean) -> Unit
) : RecyclerView.Adapter<AllowedAppsAdapter.AppViewHolder>() {

    private val items = mutableListOf<AllowedAppItem>()
    private val iconCache = LruCache<String, Drawable>(64)

    fun submitList(newItems: List<AllowedAppItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_allowed_app, parent, false)
        return AppViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class AppViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val ivIcon: ImageView = itemView.findViewById(R.id.ivAppIcon)
        private val tvAppName: TextView = itemView.findViewById(R.id.tvAppName)
        private val tvPackageName: TextView = itemView.findViewById(R.id.tvPackageName)
        private val switchAllowed: MaterialSwitch = itemView.findViewById(R.id.switchAppAllowed)

        fun bind(item: AllowedAppItem) {
            tvAppName.text = item.appName
            tvPackageName.text = item.packageName

            val cachedIcon = iconCache.get(item.packageName)
            if (cachedIcon != null) {
                ivIcon.setImageDrawable(cachedIcon)
            } else {
                try {
                    val icon = packageManager.getApplicationIcon(item.packageName)
                    iconCache.put(item.packageName, icon)
                    ivIcon.setImageDrawable(icon)
                } catch (_: Exception) {
                    ivIcon.setImageResource(R.drawable.ic_notifications)
                }
            }

            switchAllowed.setOnCheckedChangeListener(null)
            switchAllowed.isChecked = item.isAllowed
            switchAllowed.setOnCheckedChangeListener { _, isChecked ->
                item.isAllowed = isChecked
                onToggleChanged(item.packageName, isChecked)
            }

            itemView.setOnClickListener {
                switchAllowed.toggle()
            }
        }
    }
}
