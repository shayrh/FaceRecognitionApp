package com.shay.facerecognition.ui

import android.os.Bundle
import android.view.ViewGroup
import android.view.Menu
import android.view.MenuItem
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.shay.facerecognition.R
import com.shay.facerecognition.data.FaceRepository
import android.view.LayoutInflater
import android.widget.TextView
import android.graphics.BitmapFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.app.AlertDialog
import android.widget.EditText
import com.shay.facerecognition.data.Capture
import androidx.appcompat.widget.SearchView
import android.widget.CheckBox
import com.shay.facerecognition.util.BiometricAuth
import androidx.core.view.isVisible

class CapturesActivity : AppCompatActivity() {
    private lateinit var repo: FaceRepository
    private var selectionMode: Boolean = false
    private lateinit var adapter: CapturesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_captures)
        supportActionBar?.title = getString(R.string.captures_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        if (BiometricAuth.isAvailable(this)) {
            BiometricAuth.authenticate(
                this,
                title = getString(R.string.app_name),
                subtitle = "Authenticate to view gallery",
                onSuccess = { /* proceed */ },
                onFailOrCancel = { finish() }
            )
        }

        repo = FaceRepository(this)
        val recycler = findViewById<RecyclerView>(R.id.recyclerCaptures)
        recycler.layoutManager = LinearLayoutManager(this)
        adapter = CapturesAdapter(
            repo,
            onItemTap = { cap, pos, adp -> if (selectionMode) adp.toggleSelection(cap.id); else showActionsDialog(cap, pos, adp) },
            onItemLongPress = { cap, pos, adp -> if (!selectionMode) { setSelectionMode(true); adp.toggleSelection(cap.id) } }
        )
        recycler.adapter = adapter
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.captures_menu, menu)
        val searchItem = menu.findItem(R.id.action_search)
        val searchView = searchItem.actionView as SearchView
        searchView.queryHint = "Search by name"
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                adapter.filter(query)
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                adapter.filter(newText)
                return true
            }
        })
        // Toggle menu items for selection mode
        val selectItem = menu.findItem(R.id.action_select)
        val deleteItem = menu.findItem(R.id.action_delete_selected)
        val cancelItem = menu.findItem(R.id.action_cancel_select)
        val selectAllItem = menu.findItem(R.id.action_select_all)
        val clearItem = menu.findItem(R.id.action_clear_selection)
        selectItem.isVisible = !selectionMode
        searchItem.isVisible = !selectionMode
        deleteItem.isVisible = selectionMode
        cancelItem.isVisible = selectionMode
        selectAllItem.isVisible = selectionMode
        clearItem.isVisible = selectionMode
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_select -> { setSelectionMode(true); true }
            R.id.action_cancel_select -> { setSelectionMode(false); true }
            R.id.action_delete_selected -> { confirmDeleteSelected(); true }
            R.id.action_select_all -> { adapter.selectAllVisible(); true }
            R.id.action_clear_selection -> { adapter.clearSelection(); true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun showActionsDialog(cap: Capture, position: Int, adapter: CapturesAdapter) {
        val options = arrayOf("Rename", "Delete")
        AlertDialog.Builder(this)
            .setTitle(File(cap.imagePath).name)
            .setItems(options) { d, which ->
                when (which) {
                    0 -> showRenameDialog(cap, position, adapter)
                    1 -> confirmDelete(cap, position, adapter)
                }
                d.dismiss()
            }
            .show()
    }

    private fun showRenameDialog(cap: Capture, position: Int, adapter: CapturesAdapter) {
        val input = EditText(this)
        input.setText(cap.name ?: File(cap.imagePath).nameWithoutExtension)
        AlertDialog.Builder(this)
            .setTitle("Rename Photo")
            .setView(input)
            .setPositiveButton("Save") { d, _ ->
                val name = input.text?.toString()?.trim()
                repo.updateCaptureName(cap.id, name)
                adapter.setNameAt(position, name)
                d.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun confirmDelete(cap: Capture, position: Int, adapter: CapturesAdapter) {
        AlertDialog.Builder(this)
            .setTitle("Delete Photo")
            .setMessage("Delete this photo permanently?")
            .setPositiveButton("Delete") { d, _ ->
                try {
                    // Remove file from disk first
                    val f = File(cap.imagePath)
                    if (f.exists()) runCatching { f.delete() }
                    // Remove DB record
                    repo.deleteCapture(cap.id)
                    // Update UI
                    adapter.removeAt(position)
                } finally {
                    d.dismiss()
                }
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun setSelectionMode(enabled: Boolean) {
        selectionMode = enabled
        adapter.setSelectionMode(enabled)
        invalidateOptionsMenu()
    }

    private fun confirmDeleteSelected() {
        val selected = adapter.getSelectedItems()
        if (selected.isEmpty()) { setSelectionMode(false); return }
        AlertDialog.Builder(this)
            .setTitle("Delete ${selected.size} photos?")
            .setMessage("This will permanently delete the selected photos.")
            .setPositiveButton("Delete") { d, _ ->
                try {
                    selected.forEach { cap ->
                        val f = File(cap.imagePath)
                        if (f.exists()) runCatching { f.delete() }
                        repo.deleteCapture(cap.id)
                    }
                    adapter.removeIds(selected.map { it.id }.toSet())
                    setSelectionMode(false)
                } finally {
                    d.dismiss()
                }
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }
}

private class CapturesAdapter(
    private val repo: FaceRepository,
    private val onItemTap: (cap: com.shay.facerecognition.data.Capture, position: Int, adapter: CapturesAdapter) -> Unit,
    private val onItemLongPress: (cap: com.shay.facerecognition.data.Capture, position: Int, adapter: CapturesAdapter) -> Unit
) : RecyclerView.Adapter<CaptureVH>() {
    private val allItems = repo.listCaptures().toMutableList()
    private val items = allItems.toMutableList()
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val selected = mutableSetOf<Int>()
    private var selectionMode: Boolean = false

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CaptureVH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_capture, parent, false)
        return CaptureVH(view as ViewGroup)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: CaptureVH, position: Int) {
        val cap = items[position]
        holder.itemView.setOnClickListener { onItemTap(cap, position, this) }
        holder.itemView.setOnLongClickListener { onItemLongPress(cap, position, this); true }
        holder.time.text = fmt.format(Date(cap.createdAt))
        holder.name.text = cap.name ?: File(cap.imagePath).name
        val f = File(cap.imagePath)
        if (f.exists()) {
            val bmp = BitmapFactory.decodeFile(f.absolutePath)
            holder.image.setImageBitmap(bmp)
        } else {
            holder.image.setImageResource(android.R.drawable.ic_menu_report_image)
        }
        if (!cap.matchedPersonName.isNullOrBlank()) {
            holder.match.text = "Matched: ${cap.matchedPersonName}"
            holder.match.isVisible = true
        } else {
            holder.match.isVisible = false
        }
        holder.check.isVisible = selectionMode
        holder.check.isChecked = selected.contains(cap.id)
        holder.check.setOnCheckedChangeListener(null)
        holder.check.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) selected.add(cap.id) else selected.remove(cap.id)
        }
    }

    fun setNameAt(position: Int, name: String?) {
        val current = items[position]
        val updated = current.copy(name = name)
        items[position] = updated
        val idx = allItems.indexOfFirst { it.id == current.id }
        if (idx >= 0) allItems[idx] = updated
        notifyItemChanged(position)
    }

    fun removeAt(position: Int) {
        val removed = items.removeAt(position)
        val idx = allItems.indexOfFirst { it.id == removed.id }
        if (idx >= 0) allItems.removeAt(idx)
        notifyItemRemoved(position)
    }

    fun filter(query: String?) {
        val q = query?.trim()?.lowercase(Locale.getDefault()).orEmpty()
        items.clear()
        if (q.isEmpty()) {
            items.addAll(allItems)
        } else {
            items.addAll(
                allItems.filter { (it.name ?: File(it.imagePath).name).lowercase(Locale.getDefault()).contains(q) }
            )
        }
        notifyDataSetChanged()
    }

    fun setSelectionMode(enabled: Boolean) {
        selectionMode = enabled
        if (!enabled) selected.clear()
        notifyDataSetChanged()
    }

    fun toggleSelection(id: Int) {
        if (selected.contains(id)) selected.remove(id) else selected.add(id)
        notifyDataSetChanged()
    }

    fun getSelectedItems(): List<com.shay.facerecognition.data.Capture> {
        if (selected.isEmpty()) return emptyList()
        val set = selected.toSet()
        return allItems.filter { it.id in set }
    }

    fun removeIds(ids: Set<Int>) {
        if (ids.isEmpty()) return
        allItems.removeAll { it.id in ids }
        items.removeAll { it.id in ids }
        selected.removeAll(ids)
        notifyDataSetChanged()
    }

    fun selectAllVisible() {
        selected.addAll(items.map { it.id })
        notifyDataSetChanged()
    }

    fun clearSelection() {
        selected.clear()
        notifyDataSetChanged()
    }
}

private class CaptureVH(root: ViewGroup) : RecyclerView.ViewHolder(root) {
    val image: ImageView = root.findViewById(R.id.imageCapture)
    val time: TextView = root.findViewById(R.id.textTime)
    val name: TextView = root.findViewById(R.id.textName)
    val check: CheckBox = root.findViewById(R.id.checkSelect)
    val match: TextView = root.findViewById(R.id.textMatch)
}
