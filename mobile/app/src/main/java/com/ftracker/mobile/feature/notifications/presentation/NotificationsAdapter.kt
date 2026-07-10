package com.ftracker.mobile.feature.notifications.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.core.notifications.CapturedNotification
import com.ftracker.mobile.databinding.ItemNotificationBinding
import java.text.DateFormat
import java.util.Date

class NotificationsAdapter : ListAdapter<CapturedNotification, NotificationsAdapter.NotificationViewHolder>(
    DiffCallback
) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val binding: ItemNotificationBinding = ItemNotificationBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return NotificationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class NotificationViewHolder(
        private val binding: ItemNotificationBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: CapturedNotification): Unit {
            binding.packageText.text = item.packageName
            binding.titleText.text = item.title.ifBlank { "—" }
            binding.bodyText.text = item.text.ifBlank { "—" }
            binding.timeText.text = DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.MEDIUM
            ).format(Date(item.postedAtEpochMs))
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<CapturedNotification>() {
        override fun areItemsTheSame(
            oldItem: CapturedNotification,
            newItem: CapturedNotification
        ): Boolean {
            return oldItem.key == newItem.key && oldItem.postedAtEpochMs == newItem.postedAtEpochMs
        }

        override fun areContentsTheSame(
            oldItem: CapturedNotification,
            newItem: CapturedNotification
        ): Boolean {
            return oldItem == newItem
        }
    }
}
