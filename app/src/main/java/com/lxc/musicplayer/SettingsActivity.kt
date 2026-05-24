package com.lxc.musicplayer

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.lxc.musicplayer.R

class SettingsActivity : AppCompatActivity() {

    private lateinit var rgSource: RadioGroup
    private lateinit var etSearchApi: EditText
    private lateinit var etLyricApi: EditText
    private lateinit var etSongUrlApi: EditText
    private lateinit var etLyricDir: EditText
    private lateinit var swSmartParse: SwitchCompat
    private lateinit var swAutoLyric: SwitchCompat
    private lateinit var btnSave: Button

    companion object {
        private const val PREFS = "lxc_music_settings"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        rgSource     = findViewById(R.id.rgSource)
        etSearchApi  = findViewById(R.id.etSearchApi)
        etLyricApi   = findViewById(R.id.etLyricApi)
        etSongUrlApi = findViewById(R.id.etSongUrlApi)
        etLyricDir   = findViewById(R.id.etLyricDir)
        swSmartParse  = findViewById(R.id.swSmartParse)
        swAutoLyric  = findViewById(R.id.swAutoLyric)
        btnSave       = findViewById(R.id.btnSave)

        findViewById<android.widget.ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        loadSettings()
        btnSave.setOnClickListener { saveAndFinish() }
    }

    private fun loadSettings() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        when (prefs.getString("source", "netease")) {
            "qqmusic" -> rgSource.check(R.id.rbQQMusic)
            "free"    -> rgSource.check(R.id.rbFree)
            else       -> rgSource.check(R.id.rbNetease)
        }
        etSearchApi.setText(prefs.getString("search_api", ""))
        etLyricApi.setText(prefs.getString("lyric_api", ""))
        etSongUrlApi.setText(prefs.getString("songurl_api", ""))
        etLyricDir.setText(prefs.getString("lyric_dir", ""))
        swSmartParse.isChecked = prefs.getBoolean("smart_parse", true)
        swAutoLyric.isChecked  = prefs.getBoolean("auto_lyric", true)
    }

    private fun saveAndFinish() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val editor = prefs.edit()

        val source = when (rgSource.checkedRadioButtonId) {
            R.id.rbQQMusic -> "qqmusic"
            R.id.rbFree    -> "free"
            else            -> "netease"
        }
        editor.putString("source", source)
        editor.putString("search_api", etSearchApi.text.toString().trim())
        editor.putString("lyric_api",  etLyricApi.text.toString().trim())
        editor.putString("songurl_api", etSongUrlApi.text.toString().trim())
        editor.putString("lyric_dir",   etLyricDir.text.toString().trim())
        editor.putBoolean("smart_parse", swSmartParse.isChecked)
        editor.putBoolean("auto_lyric",  swAutoLyric.isChecked)
        editor.apply()

        android.widget.Toast.makeText(this, "设置已保存", android.widget.Toast.LENGTH_SHORT).show()
        finish()
    }
}
