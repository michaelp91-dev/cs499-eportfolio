package com.example.projectthree;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/**
 * Binds inventory rows from SQLite into the on-screen grid.
 */
public class InventoryAdapter extends RecyclerView.Adapter<InventoryAdapter.ItemViewHolder> {

    /**
     * InventoryActivity implements these callbacks so database work stays out of the adapter.
     */
    public interface ItemActionListener {
        void onIncreaseClicked(InventoryItem item);

        void onDecreaseClicked(InventoryItem item);

        void onQuantityClicked(InventoryItem item);

        void onDeleteClicked(InventoryItem item);
    }

    private final List<InventoryItem> items = new ArrayList<>();
    private final ItemActionListener listener;

    public InventoryAdapter(ItemActionListener listener) {
        this.listener = listener;
    }

    public void setItems(List<InventoryItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_inventory, parent, false);
        return new ItemViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ItemViewHolder holder, int position) {
        holder.bind(items.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ItemViewHolder extends RecyclerView.ViewHolder {
        private final TextView tvItemName;
        private final TextView tvQuantity;
        private final Button btnIncrease;
        private final Button btnDecrease;
        private final Button btnDelete;

        ItemViewHolder(@NonNull View itemView) {
            super(itemView);
            tvItemName = itemView.findViewById(R.id.tvItemName);
            tvQuantity = itemView.findViewById(R.id.tvQuantity);
            btnIncrease = itemView.findViewById(R.id.btnIncrease);
            btnDecrease = itemView.findViewById(R.id.btnDecrease);
            btnDelete = itemView.findViewById(R.id.btnDelete);
        }

        void bind(InventoryItem item, ItemActionListener listener) {
            tvItemName.setText(item.getName());
            tvQuantity.setText(String.valueOf(item.getQuantity()));

            // Zero-quantity rows are highlighted so low stock is visible in the grid.
            int nameColor = item.isLowStock()
                    ? ContextCompat.getColor(itemView.getContext(), R.color.low_stock)
                    : ContextCompat.getColor(itemView.getContext(), R.color.black);
            tvItemName.setTextColor(nameColor);
            tvQuantity.setTextColor(nameColor);

            btnIncrease.setOnClickListener(v -> listener.onIncreaseClicked(item));
            btnDecrease.setOnClickListener(v -> listener.onDecreaseClicked(item));
            tvQuantity.setOnClickListener(v -> listener.onQuantityClicked(item));
            btnDelete.setOnClickListener(v -> listener.onDeleteClicked(item));
        }
    }
}
