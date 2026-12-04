package com.vani.assistant

import android.Manifest
import android.app.DatePickerDialog
import android.app.KeyguardManager
import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
class LocalToolsActivity : ComponentActivity() {
    companion object {
        const val EXTRA_REQUEST = "com.vani.assistant.TOOL_REQUEST"
        private const val EXTRA_MEMORY_DRAFT = "com.vani.assistant.MEMORY_DRAFT"

        fun reviewConversation(activity: android.app.Activity, input: String, reply: String) {
            if (input.isBlank()) return
            val text = if (reply.isBlank()) input else "You: $input\n\nVani: $reply"
            activity.startActivity(Intent(activity, LocalToolsActivity::class.java).putExtra(EXTRA_MEMORY_DRAFT, text))
        }
    }
    internal enum class Page(val label: String, val icon: Int) {
        Notes("Memory", R.drawable.ic_symbol_note_alt),
        Calendar("Calendar", R.drawable.ic_symbol_calendar_month),
        Phone("Phone", R.drawable.ic_symbol_call),
        Maps("Maps", R.drawable.ic_symbol_map),
    }

    internal class Draft : ViewModel() {
        var calendarRequested = false
        var contactRequested = false
        var exportingNoteId: String? = null
        var importingNote = false
        var memoryFilter by mutableStateOf("")
        var page by mutableStateOf(Page.Notes)
        var note by mutableStateOf("")
        var editing by mutableStateOf<String?>(null)
        var title by mutableStateOf("")
        var date by mutableStateOf("")
        var time by mutableStateOf("")
        var number by mutableStateOf("")
        var destination by mutableStateOf("")
    }

    private val draft by lazy { ViewModelProvider(this)[Draft::class.java] }
    private val power get() = (application as VaniApplication).power
    private var powerObserver: AutoCloseable? = null
    private var toolJob: Job? = null
    private var toolVersion = 0L
    private var writingNote = false
    private var calendarRequested: Boolean
        get() = draft.calendarRequested
        set(value) { draft.calendarRequested = value }
    private var contactRequested: Boolean
        get() = draft.contactRequested
        set(value) { draft.contactRequested = value }
    private var page: Page
        get() = draft.page
        set(value) { draft.page = value }
    private var message by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var notes by mutableStateOf<List<SavedMemory>>(emptyList())
    private var note: String
        get() = draft.note
        set(value) { draft.note = value }
    private var editing: String?
        get() = draft.editing
        set(value) { draft.editing = value }
    private var pendingDelete by mutableStateOf<SavedMemory?>(null)
    private var title: String
        get() = draft.title
        set(value) { draft.title = value }
    private var date: String
        get() = draft.date
        set(value) { draft.date = value }
    private var time: String
        get() = draft.time
        set(value) { draft.time = value }
    private var number: String
        get() = draft.number
        set(value) { draft.number = value }
    private var destination: String
        get() = draft.destination
        set(value) { draft.destination = value }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }

    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        val requested = calendarRequested
        calendarRequested = false
        if (!requested || !power.enabled) return@registerForActivityResult
        if (it && page == Page.Calendar) readToday()
        else if (!it) message = "Calendar access was denied."
    }

    private val contactPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val requested = contactRequested
        contactRequested = false
        if (!requested || !power.enabled) return@registerForActivityResult
        val picked = it.data?.data
        if (it.resultCode == RESULT_OK && picked?.scheme == "content" &&
            picked.authority == ContactsContract.AUTHORITY && isUnlocked()) {
            runIo(
                work = {
                    contentResolver.query(picked, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
                        ?.use { row -> if (row.moveToFirst()) row.getString(0) else null }
                },
                success = { value ->
                    number = value.orEmpty()
                    message = if (value == null) "No phone number was returned." else "Review the number before opening the dialer."
                },
            )
        } else if (it.resultCode == RESULT_OK) {
            message = "The picker returned no usable phone number."
        } else {
            message = "No contact selected."
        }
    }

    private val importNote = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val requested = draft.importingNote
        draft.importingNote = false
        if (!requested || uri?.scheme != "content" || !isUnlocked() || note.isNotBlank()) {
            if (requested && isUnlocked()) refreshNotes()
            return@registerForActivityResult
        }
        runIo({
            val selected = inspectAttachment(contentResolver, uri)
            val imported = readAttachment(contentResolver, selected)
            imported to MemoryRepository.create(applicationContext).recent()
        }) { (imported, saved) ->
            notes = saved
            note = imported.text
            message = if (imported.excerpt) "Imported the first 1,800 characters. Review before saving."
                else "Review the imported text before saving it to Memory."
        }
    }

    private val exportNote = registerForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val id = draft.exportingNoteId
        draft.exportingNoteId = null
        if (id == null || uri?.scheme != "content" || !isUnlocked()) {
            if (id != null && isUnlocked()) refreshNotes()
            return@registerForActivityResult
        }
        runIo({
            val saved = MemoryRepository.create(applicationContext).recent()
            val memory = saved.firstOrNull { it.id == id }
                ?: throw java.io.IOException("The memory is unavailable.")
            contentResolver.openOutputStream(uri)?.use { it.write((memory.text + "\n").encodeToByteArray()) }
                ?: throw java.io.IOException("The file could not be opened.")
            saved
        }) { saved ->
            notes = saved
            message = "Markdown file exported."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val conversation = intent.getStringExtra(EXTRA_MEMORY_DRAFT)
        intent.removeExtra(EXTRA_MEMORY_DRAFT)
        if (conversation != null && power.enabled && isUnlocked() && savedInstanceState == null) {
            page = Page.Notes
            note = conversation
        }
        powerObserver = power.observe { enabled ->
            if (!enabled) {
                calendarRequested = false
                contactRequested = false
                draft.exportingNoteId = null
                draft.importingNote = false
                draft.memoryFilter = ""
                stopToolWork()
                clearNoteEditor()
                title = ""
                date = ""
                time = ""
                number = ""
                destination = ""
                page = Page.Notes
            } else if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && page == Page.Notes) refreshNotes()
        }
        enableEdgeToEdge()
        setContent {
            VaniTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().imePadding().fillMaxSize()) {
                        VaniHeader("Tools", "Memory, calendar, contacts and maps", power, onBack = ::finish)
                        if (!power.enabled) {
                            PausedVani(power, Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
                            return@Column
                        }
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Page.entries.forEach { item ->
                                    FilterChip(
                                        selected = page == item,
                                        enabled = !busy,
                                        onClick = {
                                            if (page != item) {
                                                page = item
                                                message = ""
                                                if (page == Page.Notes) refreshNotes()
                                            }
                                        },
                                        label = { Text(item.label) },
                                        leadingIcon = { VaniSymbol(item.icon, 18.dp) },
                                    )
                                }
                            }
                            if (busy) VaniNotice("Working…")
                            VaniNotice(message)
                            when (page) {
                                Page.Notes -> {
                                    VaniSectionTitle(if (editing == null) "Write a note" else "Edit note")
                                    OutlinedTextField(note, { note = it.take(MAX_MEMORY_CHARS) }, readOnly = busy,
                                        label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
                                    Button(onClick = ::saveNote, enabled = !busy && note.isNotBlank()) {
                                        VaniActionLabel(R.drawable.ic_symbol_check, if (editing == null) "Save note" else "Save edit")
                                    }
                                    if (editing != null) TextButton(onClick = ::clearNoteEditor) { Text("Cancel edit") }
                                    TextButton(onClick = ::startMemoryImport, enabled = !busy && note.isBlank()) {
                                        VaniActionLabel(R.drawable.ic_symbol_folder_open, "Import Markdown")
                                    }
                                    VaniSectionTitle("Saved memories")
                                    if (notes.isEmpty() && !busy) {
                                        Text("Save something here or say “Remember…” in chat.")
                                    }
                                    if (notes.isNotEmpty()) {
                                        OutlinedTextField(
                                            draft.memoryFilter, { draft.memoryFilter = it.take(100) },
                                            label = { Text("Search memories") },
                                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    val matches = notes.filter { it.text.contains(draft.memoryFilter.trim(), ignoreCase = true) }
                                    if (matches.isEmpty() && notes.isNotEmpty()) Text("No saved memories match.")
                                    matches.forEach { item ->
                                        HorizontalDivider()
                                        VaniSection {
                                            Text(item.text)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                TextButton(onClick = { editing = item.id; note = item.text }, enabled = !busy) { VaniActionLabel(R.drawable.ic_symbol_edit, "Edit") }
                                                TextButton(onClick = { pendingDelete = item }, enabled = !busy) { VaniActionLabel(R.drawable.ic_symbol_delete, "Delete") }
                                                TextButton(onClick = { startMemoryExport(item.id) }, enabled = !busy) {
                                                    VaniActionLabel(R.drawable.ic_symbol_download, "Export Markdown")
                                                }
                                            }
                                        }
                                    }
                                }
                                Page.Calendar -> {
                                    VaniSection {
                                        VaniSectionTitle("Your schedule")
                                        Button(onClick = ::fetchCalendar, enabled = !busy) { VaniActionLabel(R.drawable.ic_symbol_calendar_month, "Today's events") }
                                    }
                                    VaniSection {
                                        VaniSectionTitle("Draft an event")
                                        OutlinedTextField(title, { title = it.take(200) }, label = { Text("Event title") },
                                            singleLine = true, modifier = Modifier.fillMaxWidth())
                                        OutlinedTextField(
                                            date, { date = it.take(10) }, label = { Text("Date (YYYY-MM-DD)") },
                                            trailingIcon = { TextButton(onClick = ::pickDraftDate) { Text("Pick date") } },
                                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                                        )
                                        OutlinedTextField(
                                            time, { time = it.take(5) }, label = { Text("Time (24-hour HH:MM)") },
                                            trailingIcon = { TextButton(onClick = ::pickDraftTime) { Text("Pick time") } },
                                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                                        )
                                        Button(onClick = ::openCalendarDraft) { VaniActionLabel(R.drawable.ic_symbol_open_in_new, "Review in Calendar") }
                                    }
                                }
                                Page.Phone -> {
                                    VaniSection {
                                        VaniSectionTitle("Prepare a call")
                                        TextButton(onClick = ::pickContact, enabled = !busy) { VaniActionLabel(R.drawable.ic_symbol_call, "Choose contact number") }
                                        OutlinedTextField(
                                            number, { number = it.take(40) }, label = { Text("Phone number") },
                                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Button(onClick = ::openDialer, enabled = !busy) { VaniActionLabel(R.drawable.ic_symbol_call, "Open dialer") }
                                    }
                                }
                                Page.Maps -> {
                                    VaniSection {
                                        VaniSectionTitle("Get directions")
                                        OutlinedTextField(
                                            destination, { destination = it.take(240) }, label = { Text("Destination") },
                                            placeholder = { Text("Place or address") }, singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Button(onClick = ::openDirections) { VaniActionLabel(R.drawable.ic_symbol_map, "Open directions") }
                                    }
                                }
                            }
                        }
                        pendingDelete?.let { item ->
                            AlertDialog(
                                onDismissRequest = { pendingDelete = null },
                                title = { Text("Delete this note?") },
                                text = { TextButton(onClick = { power.setEnabled(false) }) { Text("Pause Vani") } },
                                confirmButton = { TextButton(onClick = { deleteNote(item.id) }) { Text("Delete") } },
                                dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val request = intent.getStringExtra(EXTRA_REQUEST)
        intent.removeExtra(EXTRA_REQUEST)
        if (!power.enabled) return
        when (request) {
            "calendar" -> {
                page = Page.Calendar
                fetchCalendar()
            }
            "contact" -> {
                page = Page.Phone
                pickContact()
            }
            else -> if (page == Page.Notes && !draft.importingNote && draft.exportingNoteId == null) refreshNotes()
        }
    }

    override fun onStop() {
        if (!writingNote) stopToolWork()
        notes = emptyList()
        pendingDelete = null
        super.onStop()
    }

    override fun onDestroy() {
        powerObserver?.close()
        super.onDestroy()
    }

    private fun stopToolWork() {
        toolVersion++
        writingNote = false
        toolJob?.cancel()
        toolJob = null
        busy = false
        notes = emptyList()
        pendingDelete = null
        message = ""
    }

    private fun startMemoryImport() {
        if (!isUnlocked() || draft.importingNote || note.isNotBlank()) return
        draft.importingNote = true
        try {
            importNote.launch(arrayOf("text/markdown", "text/plain"))
        } catch (_: ActivityNotFoundException) {
            draft.importingNote = false
            message = "Android could not open the document picker."
        }
    }

    private fun startMemoryExport(id: String) {
        if (!isUnlocked() || draft.exportingNoteId != null) return
        draft.exportingNoteId = id
        try {
            exportNote.launch("Vani memory.md")
        } catch (_: ActivityNotFoundException) {
            draft.exportingNoteId = null
            message = "Android could not open the document picker."
        }
    }

    private fun clearNoteEditor() {
        note = ""
        editing = null
    }

    private fun refreshNotes() = runIo({ MemoryRepository.create(this).recent() }) { notes = it }

    private fun saveNote() {
        val content = note
        val id = editing
        runIo(write = true, work = {
            val memory = MemoryRepository.create(this)
            val saved = if (id == null) memory.save(content).isNotEmpty() else memory.edit(id, content)
            saved to memory.recent()
        }) { (saved, updated) ->
            if (saved) clearNoteEditor()
            notes = updated
            message = if (saved) "Note saved on this phone." else "This note is no longer available."
        }
    }

    private fun deleteNote(id: String) {
        pendingDelete = null
        runIo(write = true, work = {
            val memory = MemoryRepository.create(this)
            memory.delete(id)
            memory.recent()
        }) {
            if (editing == id) clearNoteEditor()
            notes = it
        }
    }

    private fun fetchCalendar() {
        if (!isUnlocked()) return
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) readToday()
        else if (!calendarRequested) {
            calendarRequested = true
            calendarPermission.launch(Manifest.permission.READ_CALENDAR)
        }
    }

    private fun readToday() = runIo<List<String>>({
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val from = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val columns = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY,
        )
        val formatter = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        CalendarContract.Instances.query(contentResolver, columns, from, until)?.use { rows ->
            buildList<String> {
                while (size < 20 && rows.moveToNext()) {
                    val event = rows.getString(0).orEmpty().ifBlank { "Untitled event" }
                    val start = if (rows.getInt(2) != 0) "All day" else formatter.format(Instant.ofEpochMilli(rows.getLong(1)))
                    add("$start  $event")
                }
            }
        } ?: error("Calendar returned no data.")
    }) { items -> message = items.joinToString("\n").ifEmpty { "No events today." } }

    private fun pickDraftDate() {
        if (!isUnlocked()) return
        val selected = runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now())
        DatePickerDialog(this, { _, year, month, day ->
            if (power.enabled) date = LocalDate.of(year, month + 1, day).toString()
        }, selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
    }

    private fun pickDraftTime() {
        if (!isUnlocked()) return
        val selected = runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.now())
        TimePickerDialog(this, { _, hour, minute ->
            if (power.enabled) time = LocalTime.of(hour, minute).toString()
        }, selected.hour, selected.minute, android.text.format.DateFormat.is24HourFormat(this)).show()
    }

    private fun openCalendarDraft() {
        val draft = LocalToolsPolicy.calendarDraft(title, date, time, ZoneId.systemDefault())
        if (draft == null) {
            message = "Enter a title, valid date, and unambiguous local time."
            return
        }
        launchIntent(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
            putExtra(CalendarContract.Events.TITLE, draft.title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, draft.startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, draft.endMillis)
        })
    }

    private fun pickContact() {
        if (!isUnlocked() || contactRequested) return
        try {
            contactRequested = true
            contactPicker.launch(Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE))
        } catch (_: ActivityNotFoundException) {
            contactRequested = false
            message = "No contacts picker is available."
        }
    }

    private fun openDialer() {
        val phone = LocalToolsPolicy.dialNumber(number)
        if (phone == null) message = "Enter a valid phone number."
        else launchIntent(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)))
    }

    private fun openDirections() {
        val place = LocalToolsPolicy.destination(destination)
        if (place == null) message = "Enter a destination."
        else openApprovedApp(ConnectedApp.Maps, mapsDirectionsUrl(place))?.let { message = it }
    }

    private fun isUnlocked(): Boolean {
        if (!power.enabled) return false
        if (!keyguard.isDeviceLocked) return true
        message = "Unlock the phone to continue."
        return false
    }

    private fun launchIntent(intent: Intent) {
        if (!isUnlocked()) return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            message = "No app is available for this action."
        } catch (_: SecurityException) {
            message = "Android blocked this action."
        }
    }

    private fun <T> runIo(work: suspend () -> T, write: Boolean = false, success: (T) -> Unit) {
        if (busy || !isUnlocked()) return
        busy = true
        writingNote = write
        val version = ++toolVersion
        toolJob = lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { work() }
                if (version == toolVersion && power.enabled &&
                    (write || (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && isUnlocked()))
                ) success(result)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (version == toolVersion && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) message = "This data is unavailable."
            } finally {
                if (version == toolVersion) {
                    busy = false
                    writingNote = false
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) notes = emptyList()
                }
            }
        }
    }
}
