package com.saba.portal.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.saba.portal.R
import com.saba.portal.databinding.ItemPortalRowBinding

data class PortalRowUi(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val badge: String = "",
    val trailing: String = "",
    @ColorRes val trailingColorRes: Int? = null,
    val primaryLabel: String = "",
    val secondaryLabel: String = "",
    val onCardClick: (() -> Unit)? = null,
    val onPrimary: (() -> Unit)? = null,
    val onSecondary: (() -> Unit)? = null
)

class PortalListAdapter : ListAdapter<PortalRowUi, PortalListAdapter.RowHolder>(Diff) {

    class RowHolder(val binding: ItemPortalRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowHolder {
        val binding = ItemPortalRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return RowHolder(binding)
    }

    override fun onBindViewHolder(holder: RowHolder, position: Int) {
        val item = getItem(position)
        val b = holder.binding
        b.rowTitle.text = item.title

        if (item.onCardClick != null) {
            b.root.isClickable = true
            b.root.isFocusable = true
            b.root.setOnClickListener { item.onCardClick.invoke() }
        } else {
            b.root.setOnClickListener(null)
            b.root.isClickable = false
            b.root.isFocusable = false
        }

        if (item.subtitle.isNotBlank()) {
            b.rowSubtitle.visibility = View.VISIBLE
            b.rowSubtitle.text = item.subtitle
        } else {
            b.rowSubtitle.visibility = View.GONE
        }

        if (item.badge.isNotBlank()) {
            b.rowBadge.visibility = View.VISIBLE
            b.rowBadge.text = item.badge
        } else {
            b.rowBadge.visibility = View.GONE
        }

        if (item.trailing.isNotBlank()) {
            b.rowTrailing.visibility = View.VISIBLE
            b.rowTrailing.text = item.trailing
            val colorRes = item.trailingColorRes ?: R.color.m3_primary
            b.rowTrailing.setTextColor(ContextCompat.getColor(b.root.context, colorRes))
        } else {
            b.rowTrailing.visibility = View.GONE
        }

        val hasPrimary = item.primaryLabel.isNotBlank() && item.onPrimary != null
        val hasSecondary = item.secondaryLabel.isNotBlank() && item.onSecondary != null
        b.rowActions.visibility = if (hasPrimary || hasSecondary) View.VISIBLE else View.GONE

        if (hasPrimary) {
            b.btnRowPrimary.visibility = View.VISIBLE
            b.btnRowPrimary.text = item.primaryLabel
            b.btnRowPrimary.setOnClickListener { item.onPrimary?.invoke() }
        } else {
            b.btnRowPrimary.visibility = View.GONE
            b.btnRowPrimary.setOnClickListener(null)
        }

        if (hasSecondary) {
            b.btnRowSecondary.visibility = View.VISIBLE
            b.btnRowSecondary.text = item.secondaryLabel
            b.btnRowSecondary.setOnClickListener { item.onSecondary?.invoke() }
        } else {
            b.btnRowSecondary.visibility = View.GONE
            b.btnRowSecondary.setOnClickListener(null)
        }
    }

    private object Diff : DiffUtil.ItemCallback<PortalRowUi>() {
        override fun areItemsTheSame(oldItem: PortalRowUi, newItem: PortalRowUi): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: PortalRowUi, newItem: PortalRowUi): Boolean =
            oldItem.title == newItem.title &&
                oldItem.subtitle == newItem.subtitle &&
                oldItem.badge == newItem.badge &&
                oldItem.trailing == newItem.trailing &&
                oldItem.trailingColorRes == newItem.trailingColorRes &&
                oldItem.primaryLabel == newItem.primaryLabel &&
                oldItem.secondaryLabel == newItem.secondaryLabel
    }
}
