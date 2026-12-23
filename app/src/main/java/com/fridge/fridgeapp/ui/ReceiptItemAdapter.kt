package com.fridge.fridgeapp.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.fridge.fridgeapp.R
import com.fridge.fridgeapp.databinding.ItemReceiptBinding

data class SelectableReceiptItem(
    val name: String,
    val category: String,
    val quantity: Int,
    val selected: Boolean = true
)

class ReceiptItemAdapter(
    private var items: List<SelectableReceiptItem> = emptyList()
) : RecyclerView.Adapter<ReceiptItemAdapter.Holder>() {
    fun submitItems(newItems: List<SelectableReceiptItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    fun selectedItems(): List<SelectableReceiptItem> = items.filter { it.selected }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemReceiptBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    inner class Holder(private val binding: ItemReceiptBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: SelectableReceiptItem) {
            binding.checkbox.setOnCheckedChangeListener(null)
            binding.checkbox.isChecked = item.selected
            binding.tvName.text = item.name
            binding.tvMeta.text = binding.root.context.getString(
                R.string.receipt_item_meta,
                item.category,
                item.quantity
            )
            binding.checkbox.setOnCheckedChangeListener { _, checked ->
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    items = items.toMutableList().also {
                        it[position] = it[position].copy(selected = checked)
                    }
                }
            }
        }
    }
}
