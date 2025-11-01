package com.shay.facerecognition.ui

import android.app.AlertDialog
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.shay.facerecognition.util.BiometricAuth
import com.shay.facerecognition.R
import com.shay.facerecognition.data.FaceRepository
import com.shay.facerecognition.data.PersonWithCount

class IdentitiesActivity : AppCompatActivity() {
    private lateinit var repo: FaceRepository
    private lateinit var list: ListView
    private var data: List<PersonWithCount> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_identities)

        if (BiometricAuth.isAvailable(this)) {
            BiometricAuth.authenticate(
                this,
                title = getString(R.string.app_name),
                subtitle = "Authenticate to view identities",
                onSuccess = { /* proceed */ },
                onFailOrCancel = { finish() }
            )
        }

        repo = FaceRepository(this)
        list = findViewById(R.id.listPersons)
        refresh()

        list.setOnItemClickListener { _, _, position, _ ->
            val item = data[position]
            showActions(item.person.id, item.person.name)
        }
        list.setOnItemLongClickListener { _, _, position, _ ->
            val item = data[position]
            showActions(item.person.id, item.person.name)
            true
        }
    }

    private fun refresh() {
        data = repo.listPersonsWithCount()
        val items = data.map { "${it.person.name}  (${it.count})" }
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
    }

    private fun showActions(id: Int, name: String) {
        val options = arrayOf("Rename", "Delete")
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(options) { d, which ->
                when (which) {
                    0 -> promptRename(id, name)
                    1 -> confirmDelete(id, name)
                }
                d.dismiss()
            }
            .show()
    }

    private fun promptRename(id: Int, name: String) {
        val input = EditText(this)
        input.setText(name)
        AlertDialog.Builder(this)
            .setTitle("Rename")
            .setView(input)
            .setPositiveButton("Save") { d, _ ->
                val newName = input.text?.toString()?.trim().orEmpty()
                if (newName.isEmpty()) {
                    Toast.makeText(this, "Name required", Toast.LENGTH_SHORT).show()
                } else {
                    repo.renamePerson(id, newName)
                    refresh()
                }
                d.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }

    private fun confirmDelete(id: Int, name: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete")
            .setMessage("Delete $name and all embeddings?")
            .setPositiveButton("Delete") { d, _ ->
                repo.deletePerson(id)
                refresh()
                d.dismiss()
            }
            .setNegativeButton("Cancel") { d, _ -> d.dismiss() }
            .show()
    }
}
