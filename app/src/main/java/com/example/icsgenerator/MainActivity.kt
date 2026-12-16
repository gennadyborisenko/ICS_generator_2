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
import com.example.icsgenerator.databinding.FormCreateEventBinding
import com.google.android.material.tabs.TabLayout
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var form: FormCreateEventBinding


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
        // Bind формы по её полям, не по id корня <include> (он может не проставляться в рантайме)
        form = FormCreateEventBinding.bind(binding.root)

        setupTabs()
        updateDateTimeLabels()

        form.switchAllDay.setOnCheckedChangeListener { _, isChecked ->
            val visible = if (isChecked) android.view.View.GONE else android.view.View.VISIBLE
            form.rowStartTime.root.visibility = visible
            form.rowEndTime.root.visibility = visible
            if (isChecked) {
                // Нормализуем к началу/концу дня
                startMillis = startOfDay(startMillis)
                endMillis = startOfDay(endMillis).coerceAtLeast(startMillis)
                updateDateTimeLabels()
            }
        }

                form.rowStartDate.root.setOnClickListener { pickDate(isStart = true) }
        form.rowEndDate.root.setOnClickListener { pickDate(isStart = false) }
        form.rowStartTime.root.setOnClickListener { pickTime(isStart = true) }
        form.rowEndTime.root.setOnClickListener { pickTime(isStart = false) }

        form.buttonGenerate.setOnClickListener { onGenerate() }
        form.buttonShare.setOnClickListener { onShareLastFile() }

        binding.buttonPack.setOnClickListener { onPackIcsText() }
        binding.buttonImportShare.setOnClickListener { lastImportedFile?.let { shareFile(it) } }
        binding.buttonAddToCalendar.setOnClickListener { onAddToCalendar() }
    }

    private fun setupTabs() {
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val isCreate = tab.position == 0
                binding.scrollCreate.visibility =
                    if (isCreate) android.view.View.VISIBLE else android.view.View.GONE
                binding.scrollImport.visibility =
                    if (isCreate) android.view.View.GONE else android.view.View.VISIBLE
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
    }

    // ---------- Вкладка «Из текста ICS» ----------

    private var lastImportedFile: File? = null

    private fun onPackIcsText() {
        val raw = binding.inputIcsText.text?.toString().orEmpty()
        try {
            val result = IcsTextProcessor.normalize(raw)
            val file = saveIcsFile(result.content, prefix = "calendar")
            lastImportedFile = file
            binding.textImportPreview.text = result.content
            binding.buttonImportShare.isEnabled = true
            binding.buttonAddToCalendar.isEnabled = true
            Toast.makeText(
                this, getString(R.string.toast_packed, result.eventCount), Toast.LENGTH_SHORT
            ).show()
        } catch (e: IcsFormatException) {
            binding.textImportPreview.text = ""
            binding.buttonImportShare.isEnabled = false
            binding.buttonAddToCalendar.isEnabled = false
            Toast.makeText(this, getString(R.string.error_pack, e.message), Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.error_pack, e.message), Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Открывает файл в приложении-календаре (Google Calendar и др.):
     * календарь импортирует сразу все события из .ics.
     */
    private fun onAddToCalendar() {
        val file = lastImportedFile ?: return
        val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/calendar")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.error_no_calendar, Toast.LENGTH_LONG).show()
        }
    }

        private fun onGenerate() {
        val title = form.inputTitle.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            form.inputTitle.error = getString(R.string.error_title_required)
            form.inputTitle.requestFocus()
            return
        }

        if (endMillis < startMillis) {
            Toast.makeText(this, R.string.error_end_before_start, Toast.LENGTH_LONG).show()
            return
        }

        val reminderMinutes = when (form.spinnerReminder.selectedItemPosition) {
            1 -> 5
            2 -> 15
            3 -> 30
            4 -> 60
            else -> null
        }

        val event = CalendarEvent(
            title = title,
            description = form.inputDescription.text?.toString()?.trim().orEmpty(),
            location = form.inputLocation.text?.toString()?.trim().orEmpty(),
            startMillis = startMillis,
            endMillis = endMillis,
            isAllDay = form.switchAllDay.isChecked,
            reminderMinutes = reminderMinutes
        )

        try {
            val icsContent = IcsBuilder.build(event)
            val file = saveIcsFile(icsContent)
            lastGeneratedFile = file
            form.textPreview.text = icsContent
            form.buttonShare.isEnabled = true
            Toast.makeText(this, R.string.toast_generated, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.error_generate, e.message), Toast.LENGTH_LONG).show()
        }
    }

    private var lastGeneratedFile: File? = null

    /** Сохраняет .ics во внутренний кэш для последующей отправки через FileProvider. */
    private fun saveIcsFile(content: String, prefix: String = "event"): File {
        val dir = File(cacheDir, "ics").apply { mkdirs() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.ics")
        file.writeText(content, Charsets.UTF_8)
        return file
    }

    private fun onShareLastFile() {
        lastGeneratedFile?.let { shareFile(it) }
    }

    private fun shareFile(file: File) {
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
        form.rowStartDate.value.text = dateFormat.format(startMillis)
        form.rowEndDate.value.text = dateFormat.format(endMillis)
        val showTime = !form.switchAllDay.isChecked
        form.rowStartTime.value.text = if (showTime) timeFormat.format(startMillis) else ""
        form.rowEndTime.value.text = if (showTime) timeFormat.format(endMillis) else ""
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
