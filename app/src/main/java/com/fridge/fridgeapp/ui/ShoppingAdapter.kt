package com.fridge.fridgeapp.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.fridge.fridgeapp.R
import com.fridge.fridgeapp.database.ShoppingItem
import com.fridge.fridgeapp.databinding.ItemShoppingBinding

class ShoppingAdapter(
    private val onPurchased: (ShoppingItem) -> Unit,
    private val onDelete: (ShoppingItem) -> Unit
) : ListAdapter<ShoppingItem, ShoppingAdapter.ItemHolder>(ShoppingDiff()) {

    inner class ItemHolder(private val binding: ItemShoppingBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: ShoppingItem) {
            val context = binding.root.context
            binding.checkboxPurchased.isChecked = false
            binding.tvName.text = item.name
            binding.tvMeta.text = context.getString(
                R.string.shopping_item_meta,
                item.category,
                item.quantity,
                if (item.sourceRecipe.isBlank()) {
                    context.getString(R.string.shopping_source_manual)
                } else {
                    item.sourceRecipe
                }
            )
            binding.btnPurchased.setOnClickListener { onPurchased(item) }
            binding.checkboxPurchased.setOnClickListener { onPurchased(item) }
            binding.btnDelete.setOnClickListener { onDelete(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemHolder {
        return ItemHolder(
            ItemShoppingBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )
    }

    override fun onBindViewHolder(holder: ItemHolder, position: Int) = holder.bind(getItem(position))

    private class ShoppingDiff : DiffUtil.ItemCallback<ShoppingItem>() {
        override fun areItemsTheSame(oldItem: ShoppingItem, newItem: ShoppingItem) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: ShoppingItem, newItem: ShoppingItem) =
            oldItem == newItem
    }
}
