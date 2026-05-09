package com.aurascope

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import com.aurascope.context.ContextEngine
import com.aurascope.databinding.ActivityMainBinding
import com.aurascope.db.AppDatabase
import com.aurascope.db.PermissionEvent
import com.aurascope.service.AuraScopeService
import com.aurascope.shizuku.ShizukuPermissionHelper
import com.aurascope.worker.DonationReminderWorker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── ViewModel ─────────────────────────────────────────────────────────────────

class MainViewModel : ViewModel() {

    private val _shizukuStatus = MutableLiveData(false)
    val shizukuStatus: LiveData<Boolean> = _shizukuStatus

    private val _serviceEnabled = MutableLiveData(false)
    val serviceEnabled: LiveData<Boolean> = _serviceEnabled

    private val _currentContext = MutableLiveData("UNKNOWN")
    val currentContext: LiveData<String> = _currentContext

    private val _recentEvents = MutableLiveData<List<PermissionEvent>>(emptyList())
    val recentEvents: LiveData<List<PermissionEvent>> = _recentEvents

    private lateinit var db: AppDatabase
    private var contextEngine: ContextEngine? = null

    fun init(db: AppDatabase, initialEnabled: Boolean) {
        this.db = db
        _serviceEnabled.value = initialEnabled
        startPolling()
        observeEvents()
    }

    fun setEnabled(enabled: Boolean) {
        _serviceEnabled.value = enabled
    }

    private fun startPolling() = viewModelScope.launch {
        while (isActive) {
            _shizukuStatus.postValue(ShizukuPermissionHelper.hasPermission())
            delay(5_000)
        }
    }

    private fun observeEvents() = viewModelScope.launch(Dispatchers.IO) {
        db.permissionEventDao().observeRecent().collectLatest {
            _recentEvents.postValue(it)
        }
    }
}

// ── Adapter ───────────────────────────────────────────────────────────────────

class EventsAdapter : RecyclerView.Adapter<EventsAdapter.ViewHolder>() {

    private var items: List<PermissionEvent> = emptyList()
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun submit(list: List<PermissionEvent>) {
        items = list
        notifyDataSetChanged()
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val time: TextView = view.findViewById(R.id.tvTime)
        val action: TextView = view.findViewById(R.id.tvAction)
        val pkg: TextView = view.findViewById(R.id.tvPackage)
        val perm: TextView = view.findViewById(R.id.tvPermission)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_event, parent, false)
        return ViewHolder(v)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val e = items[position]
        holder.time.text = formatter.format(Date(e.timestamp))
        holder.action.text = e.action
        holder.action.setTextColor(
            if (e.action == "GRANT") 0xFF4CAF50.toInt() else 0xFFF44336.toInt()
        )
        holder.pkg.text = e.packageName.substringAfterLast(".")
        holder.perm.text = e.permission.substringAfterLast(".")
    }

    override fun getItemCount() = items.size
}

// ── Activity ──────────────────────────────────────────────────────────────────

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private lateinit var eventsAdapter: EventsAdapter

    private val requiredPermissions = buildList {
        add(Manifest.permission.ACTIVITY_RECOGNITION)
        add(Manifest.permission.READ_CALENDAR)
        add(Manifest.permission.ACCESS_WIFI_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val denied = results.filter { !it.value }.keys
        if (denied.isNotEmpty()) {
            showPermissionRationale(denied.toList())
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) {
            updateShizukuCard(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = getSharedPreferences("aurascope", MODE_PRIVATE)
        val db = AppDatabase.getInstance(this)
        viewModel.init(db, prefs.getBoolean("service_enabled", false))

        setupRecyclerView()
        setupObservers()
        setupListeners()

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        requestMissingPermissions()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        super.onDestroy()
    }

    // ── Setup ─────────────────────────────────────────────────────────────────

    private fun setupRecyclerView() {
        eventsAdapter = EventsAdapter()
        binding.rvEvents.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = eventsAdapter
        }
    }

    private fun setupObservers() {
        viewModel.shizukuStatus.observe(this) { hasPermission ->
            updateShizukuCard(hasPermission)
        }

        viewModel.serviceEnabled.observe(this) { enabled ->
            binding.switchService.isChecked = enabled
            binding.tvServiceStatus.text = if (enabled)
                getString(R.string.status_active)
            else getString(R.string.status_inactive)
        }

        viewModel.recentEvents.observe(this) { events ->
            eventsAdapter.submit(events)
            binding.tvNoEvents.visibility = if (events.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun setupListeners() {
        binding.switchService.setOnCheckedChangeListener { _, isChecked ->
            toggleService(isChecked)
        }

        binding.btnShizukuSetup.setOnClickListener {
            if (!ShizukuPermissionHelper.isRunning()) {
                showShizukuSetupDialog()
            } else {
                ShizukuPermissionHelper.requestPermission()
            }
        }

        binding.btnDonate.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DonationReminderWorker.DONATION_URL)))
        }

        binding.cardShizuku.setOnClickListener {
            if (!ShizukuPermissionHelper.hasPermission()) {
                ShizukuPermissionHelper.requestPermission()
            }
        }
    }

    // ── Service toggle ────────────────────────────────────────────────────────

    private fun toggleService(enable: Boolean) {
        val prefs = getSharedPreferences("aurascope", MODE_PRIVATE)
        prefs.edit().putBoolean("service_enabled", enable).apply()
        viewModel.setEnabled(enable)

        if (enable) {
            if (!ShizukuPermissionHelper.hasPermission()) {
                binding.switchService.isChecked = false
                showShizukuRequiredDialog()
                return
            }
            AuraScopeService.start(this)
        } else {
            AuraScopeService.stop(this)
        }
    }

    // ── UI updates ────────────────────────────────────────────────────────────

    private fun updateShizukuCard(hasPermission: Boolean) {
        if (hasPermission) {
            binding.tvShizukuStatus.text = getString(R.string.shizuku_connected)
            binding.tvShizukuStatus.setTextColor(
                ContextCompat.getColor(this, R.color.status_ok)
            )
            binding.btnShizukuSetup.visibility = View.GONE
        } else {
            binding.tvShizukuStatus.text = if (ShizukuPermissionHelper.isRunning())
                getString(R.string.shizuku_needs_permission)
            else getString(R.string.shizuku_not_running)
            binding.tvShizukuStatus.setTextColor(
                ContextCompat.getColor(this, R.color.status_error)
            )
            binding.btnShizukuSetup.visibility = View.VISIBLE
        }
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────

    private fun showShizukuRequiredDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.shizuku_required_title)
            .setMessage(R.string.shizuku_required_message)
            .setPositiveButton(R.string.btn_setup) { _, _ ->
                openShizukuPlayStore()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showShizukuSetupDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.shizuku_setup_title)
            .setMessage(R.string.shizuku_setup_message)
            .setPositiveButton(R.string.btn_install_shizuku) { _, _ ->
                openShizukuPlayStore()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showPermissionRationale(denied: List<String>) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.permissions_required_title)
            .setMessage(R.string.permissions_required_message)
            .setPositiveButton(R.string.btn_grant) { _, _ ->
                permissionLauncher.launch(denied.toTypedArray())
            }
            .setNegativeButton(R.string.btn_later, null)
            .show()
    }

    private fun openShizukuPlayStore() {
        startActivity(Intent(Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api")))
    }

    private fun requestMissingPermissions() {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }
}
