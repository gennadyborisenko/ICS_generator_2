package com.example.icsgenerator

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.example.icsgenerator.databinding.ActivityMainBinding
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val dateFormat: DateFormat
        get() = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
    private val timeFormat: DateFormat
        get() = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())

    private var startMillis: Long = defaultStart()
    private var endMillis: Long = defaultEnd()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateDateTimeLabels()

        binding.switchAllDay.setOnCheckedChangeListener { _, isChecked ->
            val visible = if (isChecked) android.view.View.GONE else android.view.View.VISIBLE
            binding.rowStartTime.root.visibility = visible
            binding.rowEndTime.root.visibility = visible
            if (isChecked) {
                // Нормализуем к началу/концу дня
                startMillis = startOfDay(startMillis)
                endMillis = startOfDay(endMillis).coerceAtLeast(startMillis)
                updateDateTimeLabels()
            }
        }

        binding.rowStartDate.root.setOnClickListener { pickDate(isStart = true) }
        binding.rowEndDate.root.setOnClickListener { pickDate(isStart = false) }
        binding.rowStartTime.root.setOnClickListener { pickTime(isStart = true) }
        binding.rowEndTime.root.setOnClickListener { pickTime(isStart = false) }

        binding.buttonGenerate.setOnClickListener { onGenerate() }
        binding.buttonShare.setOnClickListener { onShareLastFile() }
    }

    private fun onGenerate() {
        val title = binding.inputTitle.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            binding.inputTitle.error = getString(R.string.error_title_required)
            binding.inputTitle.requestFocus()
            return
        }

        if (endMillis < startMillis) {
            Toast.makeText(this, R.string.error_end_before_start, Toast.LENGTH_LONG).show()
            return
        }

        val reminderMinutes = when (binding.spinnerReminder.selectedItemPosition) {
            1 -> 5
            2 -> 15
            3 -> 30
            4 -> 60
            else -> null
        }

        val event = CalendarEvent(
            title = title,
            description = binding.inputDescription.text?.toString()?.trim().orEmpty(),
            location = binding.inputLocation.text?.toString()?.trim().orEmpty(),
            startMillis = startMillis,
            endMillis = endMillis,
            isAllDay = binding.switchAllDay.isChecked,
            reminderMinutes = reminderMinutes
        )

        try {
            val icsContent = IcsBuilder.build(event)
            val file = saveIcsFile(icsContent)
            lastGeneratedFile = file
            binding.textPreview.text = icsContent
            binding.buttonShare.isEnabled = true
            Toast.makeText(this, R.string.toast_generated, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.error_generate, e.message), Toast.LENGTH_LONG).show()
        }
    }

    private var lastGeneratedFile: File? = null

    /** Сохраняет .ics во внутренний кэш для последующей отправки через FileProvider. */
    private fun saveIcsFile(content: String): File {
        val dir = File(cacheDir, "ics").apply { mkdirs() }
        val file = File(dir, "event_${System.currentTimeMillis()}.ics")
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun onShareLastFile() {
        val file = lastGeneratedFile ?: return
        val uri: Uri = FileProvider.getUriForFile(
            this, "$packageName.fileprovider", file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/calendar"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.share_ics)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.error_no_app, Toast.LENGTH_LONG).show()
        }
    }

    private fun pickDate(isStart: Boolean) {
        val c = Calendar.getInstance().apply {
            timeInMillis = if (isStart) startMillis else endMillis
        }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                val target = Calendar.getInstance().apply {
                    timeInMillis = if (isStart) startMillis else endMillis
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                }
                if (isStart) startMillis = target.timeInMillis
                else endMillis = target.timeInMillis
                updateDateTimeLabels()
            },
            c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickTime(isStart: Boolean) {
        val c = Calendar.getInstance().apply {
            timeInMillis = if (isStart) startMillis else endMillis
        }
        TimePickerDialog(
            this,
            { _, hour, minute ->
                val target = Calendar.getInstance().apply {
                    timeInMillis = if (isStart) startMillis else endMillis
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                }
                if (isStart) startMillis = target.timeInMillis
                else endMillis = target.timeInMillis
                updateDateTimeLabels()
            },
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true
        ).show()
    }

    private fun updateDateTimeLabels() {
        binding.rowStartDate.value.text = dateFormat.format(startMillis)
        binding.rowEndDate.value.text = dateFormat.format(endMillis)
        val showTime = !binding.switchAllDay.isChecked
        binding.rowStartTime.value.text = if (showTime) timeFormat.format(startMillis) else ""
        binding.rowEndTime.value.text = if (showTime) timeFormat.format(endMillis) else ""
    }

    companion object {
        /** Завтра в 10:00 — значение по умолчанию для начала события. */
        private fun defaultStart(): Long =
            Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 10)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        /** Завтра в 11:00 — значение по умолчанию для конца события. */
        private fun defaultEnd(): Long =
            Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 11)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

        private fun startOfDay(millis: Long): Long =
            Calendar.getInstance().apply {
                timeInMillis = millis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
    }
}
