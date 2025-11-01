package com.shay.facerecognition.ui

import android.os.Bundle
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Switch
import androidx.activity.ComponentActivity
import com.shay.facerecognition.R
import com.shay.facerecognition.data.FaceRepository

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val repo = FaceRepository(this)
        val seek = findViewById<SeekBar>(R.id.seekThreshold)
        val label = findViewById<TextView>(R.id.txtThreshold)
        val sw = findViewById<Switch>(R.id.switchBiometric)
        val swAuto = findViewById<Switch>(R.id.switchAutoLock)

        val min = 50 // 0.50
        val max = 150 // 1.50
        val current = (repo.getThreshold() * 100).toInt().coerceIn(min, max)

        fun updateLabel(v: Int) {
            label.text = "Distance threshold: %.2f".format(v / 100f)
        }

        seek.max = max - min
        seek.progress = current - min
        updateLabel(current)

        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = (progress + min)
                updateLabel(value)
                repo.setThreshold(value / 100f)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        sw.isChecked = repo.isBiometricRequired()
        sw.setOnCheckedChangeListener { _, isChecked ->
            repo.setBiometricRequired(isChecked)
        }

        swAuto.isChecked = repo.isAutoLockEnabled()
        swAuto.setOnCheckedChangeListener { _, isChecked ->
            repo.setAutoLockEnabled(isChecked)
        }
    }
}
