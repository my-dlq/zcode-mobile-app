package ai.zcode.remote.ui.main

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import ai.zcode.remote.R
import ai.zcode.remote.ui.remote.event.ListenerSnapshot
import ai.zcode.remote.ui.remote.event.ListenerStatus
import ai.zcode.remote.data.model.RemoteConnection
import ai.zcode.remote.databinding.ItemConnectionBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ConnectionAdapter(
    private var items: MutableList<RemoteConnection>,
    private val onConnectClick: (RemoteConnection) -> Unit,
    private val onSettingsClick: (RemoteConnection) -> Unit,
    private val onEditClick: (RemoteConnection) -> Unit,
    private val onDeleteClick: (RemoteConnection) -> Unit,
    private val onDetailsClick: (RemoteConnection) -> Unit,
    private val onLoginClick: (RemoteConnection) -> Unit = {},
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit = {},
    private val onOrderChanged: (List<String>) -> Unit = {},
) : RecyclerView.Adapter<ConnectionAdapter.ViewHolder>() {

    private var listener: ListenerSnapshot? = null

    fun updateListener(next: ListenerSnapshot?) {
        val old = listener
        listener = next
        if (old?.sourceId == next?.sourceId && old?.status == next?.status) return
        items.forEachIndexed { position, item ->
            val id = item.loginSpace.sourceId
            if (id == old?.sourceId || id == next?.sourceId) notifyItemChanged(position, PAYLOAD_STATUS)
        }
    }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    fun updateData(newItems: List<RemoteConnection>) {
        this.items = newItems.toMutableList()
        notifyDataSetChanged()
    }

    /** ItemTouchHelper 拖动回调：交换两个位置的元素。 */
    fun onItemMove(fromPosition: Int, toPosition: Int) {
        val item = items.removeAt(fromPosition)
        items.add(toPosition, item)
        notifyItemMoved(fromPosition, toPosition)
        // 分隔线可见性随 isLastItem 重新计算：拖动后实时刷新首尾受影响条目，
        // 避免拖到最底时旧位置仍显示分隔线、新位置却缺分隔线的"多一条线"现象
        val lo = minOf(fromPosition, toPosition)
        val hi = maxOf(fromPosition, toPosition)
        for (pos in lo..hi) {
            notifyItemChanged(pos, PAYLOAD_DIVIDER)
        }
        // 末位变化时刷新相邻旧末位与新末位
        if (hi == items.lastIndex || lo == items.lastIndex) {
            notifyItemChanged(items.lastIndex, PAYLOAD_DIVIDER)
            if (items.lastIndex - 1 >= 0) notifyItemChanged(items.lastIndex - 1, PAYLOAD_DIVIDER)
        }
    }

    /** ItemTouchHelper 拖动结束：通知外部保存新顺序。 */
    fun onMoveFinished() {
        // 拖动结束兜底：整列刷新一次分隔线，应对快速连续拖动可能漏刷的边界
        notifyItemRangeChanged(0, items.size, PAYLOAD_DIVIDER)
        onOrderChanged(items.map { it.id })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemConnectionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position == items.lastIndex)
    }

    /** 分隔线和状态点单独刷新，避免拖动过程中整项重绑闪烁。 */
    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            super.onBindViewHolder(holder, position, payloads)
            return
        }
        for (p in payloads) {
            if (p == PAYLOAD_STATUS) holder.updateStatus(items[position])
            if (p == PAYLOAD_DIVIDER) {
                holder.updateDivider(position == items.lastIndex)
            }
        }
    }

    override fun getItemCount(): Int = items.size

    companion object {
        /** 拖动过程中只刷新分隔线的 payload 标记。 */
        private const val PAYLOAD_STATUS = "status"
        private const val PAYLOAD_DIVIDER = "divider_only"
    }

    inner class ViewHolder(private val binding: ItemConnectionBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: RemoteConnection, isLastItem: Boolean) {
            binding.tvDeviceName.text = item.name
            binding.tvDeviceUrl.text = item.url
            binding.tvDeviceUrl.visibility = View.GONE

            val formattedTime = dateFormat.format(Date(item.lastConnectedTime))
            binding.tvLastConnectedLabel.visibility = View.GONE
            binding.tvLastConnectedTime.text = formattedTime
            binding.btnSettings.visibility = View.GONE
            binding.btnConnect.visibility = View.GONE
            updateStatus(item)
            binding.btnConnectionDetails.setOnClickListener { onDetailsClick(item) }
            binding.connectionDivider.visibility = if (isLastItem) View.GONE else View.VISIBLE

            binding.root.setOnClickListener {
                onConnectClick(item)
            }

            binding.btnSettings.setOnClickListener {
                onSettingsClick(item)
            }

            binding.btnConnect.setOnClickListener {
                onConnectClick(item)
            }

            binding.btnMore.setOnClickListener { view ->
                showPopupMenu(view, item)
            }
        }

        fun updateStatus(item: RemoteConnection) {
            val context = binding.root.context
            val status = listener?.statusFor(item.loginSpace.sourceId) ?: ListenerStatus.IDLE
            binding.viewConnectionStatus.backgroundTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, status.colorRes))
            binding.btnConnectionDetails.contentDescription = context.getString(
                R.string.listener_description, item.name, context.getString(status.labelRes)
            )
        }

        fun updateDivider(isLastItem: Boolean) {
            binding.connectionDivider.visibility = if (isLastItem) View.GONE else View.VISIBLE
        }

        private fun showPopupMenu(anchorView: View, item: RemoteConnection) {
            val popup = PopupMenu(anchorView.context, anchorView)
            val menu = popup.menu

            menu.add(0, 5, 0, R.string.listener_details)
            menu.add(0, 1, 1, anchorView.context.getString(R.string.action_edit))
            menu.add(0, 2, 2, anchorView.context.getString(R.string.action_copy_url))
            menu.add(0, 3, 3, anchorView.context.getString(R.string.action_delete))
            menu.add(0, 4, 4, anchorView.context.getString(R.string.connection_login_title))

            popup.setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    5 -> {
                        onDetailsClick(item)
                        true
                    }
                    4 -> {
                        onLoginClick(item)
                        true
                    }
                    1 -> {
                        onEditClick(item)
                        true
                    }
                    2 -> {
                        copyUrlToClipboard(anchorView, item)
                        true
                    }
                    3 -> {
                        onDeleteClick(item)
                        true
                    }
                    else -> false
                }
            }
            popup.show()
        }

        /** 复制连接地址到剪贴板并提示。 */
        private fun copyUrlToClipboard(anchorView: View, item: RemoteConnection) {
            val context = anchorView.context
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as android.content.ClipboardManager
            clipboard.setPrimaryClip(
                android.content.ClipData.newPlainText("url", item.url)
            )
            android.widget.Toast.makeText(
                context, context.getString(R.string.toast_url_copied), android.widget.Toast.LENGTH_SHORT
            ).show()
        }

    }
}
